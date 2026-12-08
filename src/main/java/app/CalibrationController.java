package app;

import audio.AudioManager;
import input.InputManager;
import models.Settings;
import ui.GameRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Automatic audio/visual offset calibration (port of Calibration.js). Metronome ticks are
 * scheduled on the audio output clock; taps are stamped at the key listener and converted
 * to audio time, so neither the tick nor the tap depends on UI frame timing.
 */
public final class CalibrationController {
    public static final double TICK_INTERVAL = 0.5, FIRST_TICK_DELAY = 1.2, SCHEDULE_AHEAD = 1.2, TICK_PULSE = 0.18;
    public static final int REQUIRED_TAPS = 8;
    static final double OUTLIER_BAND_MS = 60, OUTLIER_BAND_FALLBACK_MS = 100, OFFSET_CLAMP_MS = 150;
    static final int MIN_KEPT = 3;

    public record Done(boolean cancelled, int offsetMs) {}

    private final AudioManager audio;
    private final InputManager input;
    private final Settings settings;
    public volatile Consumer<Done> onDone;

    private volatile boolean active;
    private double anchor;
    private int nextTick;
    private final List<Double> taps = new ArrayList<>();

    public CalibrationController(AudioManager audio, InputManager input, Settings settings) {
        this.audio = audio; this.input = input; this.settings = settings;
    }

    public boolean isActive() { return active; }

    public synchronized void start() {
        if (active) return;
        audio.init();
        taps.clear();
        nextTick = 0;
        anchor = audio.now() + FIRST_TICK_DELAY;
        active = true;
        input.beginCalibrationCapture(this::tap);
    }

    public void cancel() {
        synchronized (this) { if (!active) return; teardown(); }
        Consumer<Done> d = onDone;
        if (d != null) d.accept(new Done(true, 0));
    }

    private void teardown() { active = false; input.endCalibrationCapture(); }

    /** Called with the System.nanoTime() stamp taken in the key/mouse listener. */
    private void tap(long nano) {
        Done result = null;
        synchronized (this) {
            if (!active) return;
            double t = audio.nowAtNano(nano);
            if (t < anchor - TICK_INTERVAL / 2) return;
            long idx = Math.round((t - anchor) / TICK_INTERVAL);
            taps.add((t - (anchor + idx * TICK_INTERVAL)) * 1000);
            if (taps.size() >= REQUIRED_TAPS) {
                int off = computeOffsetMs(taps);
                settings.setHitOffsetMs(off);
                teardown();
                result = new Done(false, off);
            }
        }
        Consumer<Done> d = onDone;
        if (result != null && d != null) d.accept(result);
    }

    /** Keeps ticks scheduled ahead and returns the frame to draw. Call every UI frame. */
    public synchronized GameRenderer.CalibrationFrame frame() {
        double now = audio.now();
        if (active) {
            while (anchor + nextTick * TICK_INTERVAL < now + SCHEDULE_AHEAD) {
                audio.scheduleMetronomeTick(anchor + nextTick * TICK_INTERVAL);
                nextTick++;
            }
        }
        double since = now - anchor;
        boolean started = since >= 0;
        double toNext, last;
        if (started) {
            double into = since % TICK_INTERVAL;
            toNext = TICK_INTERVAL - into;
            last = now - into;
        } else {
            toNext = -since;
            last = Double.NEGATIVE_INFINITY;
        }
        double pulse = Math.max(0, 1 - (now - last) / TICK_PULSE);
        return new GameRenderer.CalibrationFrame(now, toNext, TICK_INTERVAL, pulse, started, taps.size(), REQUIRED_TAPS, settings.largeUI);
    }

    /** Median-anchored outlier rejection, then the mean of the survivors, rounded and clamped. */
    public static int computeOffsetMs(List<Double> deltas) {
        if (deltas.isEmpty()) return 0;
        List<Double> sorted = new ArrayList<>(deltas);
        java.util.Collections.sort(sorted);
        int n = sorted.size();
        double median = n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
        List<Double> kept = within(deltas, median, OUTLIER_BAND_MS);
        if (kept.size() < MIN_KEPT) kept = within(deltas, median, OUTLIER_BAND_FALLBACK_MS);
        if (kept.isEmpty()) kept = List.of(median);
        double avg = kept.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return (int) Math.round(Math.max(-OFFSET_CLAMP_MS, Math.min(OFFSET_CLAMP_MS, avg)));
    }

    private static List<Double> within(List<Double> d, double median, double band) {
        List<Double> out = new ArrayList<>();
        for (double v : d) if (Math.abs(v - median) <= band) out.add(v);
        return out;
    }
}
