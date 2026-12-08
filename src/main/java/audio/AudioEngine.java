package audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Software mixer + the game's master clock.
 *
 * A dedicated thread renders small chunks (256 frames ~ 5.8 ms) of 44.1 kHz stereo and
 * writes them to a SourceDataLine, so the line's own *played-frame counter* is driven by the
 * sound hardware. Everything that needs "what time is it" (note positions, judgements, the
 * countdown, calibration) reads that counter - never Thread.sleep, Swing timers or frame counts.
 *
 * Because line.getLongFramePosition() advances in coarse steps, the clock between updates is
 * interpolated with System.nanoTime(): the mixer thread tracks
 *     offset = playedFrames/rate - nanoTime
 * as an upper envelope (a sample can only be late, never early, so the max is the best
 * estimate) and readers compute  outSeconds(nano) = nano/1e9 + offset.
 * Key presses are stamped with nanoTime and converted through the same mapping, so a late
 * frame or event never skews a judgement.
 *
 * When no output device exists the engine still runs on a wall-clock-paced virtual device
 * (hardwareClock() == false) so the game stays playable silently; tests can also drive the
 * engine offline via {@link #offline()}.
 */
public class AudioEngine {
    public static final int RATE = PcmBuffer.RATE;
    static final int CHUNK = 256;

    public enum Bus { MUSIC, SFX, MASTER }

    /** A playing source: a PCM buffer read at a (possibly non-1) rate with a fade-able gain. */
    public static final class Track {
        final PcmBuffer pcm;
        final Bus bus;
        double pos;                 // source frames
        double rate = 1.0;
        float gain = 1f, target = 1f, step = 0f;  // per-frame gain ramp
        boolean loop;
        long startFrame = Long.MIN_VALUE; // absolute output frame to begin at (MIN = immediately)
        volatile boolean finished;
        boolean naturalEnd;
        Runnable onEnded;
        boolean stopAtSilence;

        Track(PcmBuffer pcm, Bus bus) {
            this.pcm = pcm;
            this.bus = bus;
        }

        public double positionSeconds() { return pos / RATE; }
    }

    private final List<Track> tracks = new ArrayList<>();          // mixer thread only
    private final ConcurrentLinkedQueue<Runnable> commands = new ConcurrentLinkedQueue<>();
    private final float[] mix = new float[CHUNK * 2];
    private final short[] chunkOut = new short[CHUNK * 2];
    private final byte[] bytes = new byte[CHUNK * 4];

    private volatile float masterVol = 0.8f, musicVol = 0.8f, sfxVol = 0.9f;
    private volatile long nextFrame;       // absolute index of the next frame to render
    private volatile double offsetSec;     // outSeconds = nano/1e9 + offsetSec
    private volatile boolean hardware;
    private volatile boolean started;
    private volatile String status = "audio not started";

    private SourceDataLine line;
    private Thread thread;
    private volatile boolean running;
    private final boolean wantHardware;

    protected AudioEngine(boolean wantHardware) { this.wantHardware = wantHardware; }

    public static AudioEngine create() { return new AudioEngine(true); }

    /** Thread-less engine driven manually by {@link #advance(double)}; output time == frames rendered. */
    public static AudioEngine offline() {
        AudioEngine e = new Offline();
        e.started = true;
        e.status = "offline";
        return e;
    }

    /** Virtual-clock engine: output time is frames rendered, extrapolated by wall time since the last sync. */
    private static final class Offline extends AudioEngine {
        private volatile long markNano = Long.MIN_VALUE;
        private volatile long markFrame;
        Offline() { super(false); }
        @Override public double outSecondsAtNano(long nano) {
            if (markNano == Long.MIN_VALUE) return frameNow() / (double) RATE;
            return markFrame / (double) RATE + (nano - markNano) / 1e9;
        }
        @Override public void syncVirtualClock(long nano) { markFrame = frameNow(); markNano = nano; }
    }

    /** Offline engine only: declares "the frames rendered so far correspond to this nanoTime" (tests). */
    public void syncVirtualClock(long nano) { }

    // ------------------------------------------------------------------ lifecycle
    public synchronized void start() {
        if (started) return;
        started = true;
        running = true;
        long t0 = System.nanoTime();
        if (wantHardware) {
            try {
                AudioFormat fmt = new AudioFormat(RATE, 16, 2, true, false);
                DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
                int bufFrames = Integer.getInteger("pulse.audio.bufferFrames", 2048);
                line = (SourceDataLine) AudioSystem.getLine(info);
                line.open(fmt, bufFrames * 4);
                line.start();
                hardware = true;
                status = "audio device: " + line.getLineInfo();
            } catch (Exception | Error e) {
                line = null;
                hardware = false;
                status = "no audio output device available - running silent (" + e.getMessage() + ")";
            }
        } else {
            status = "virtual audio clock";
        }
        offsetSec = -(t0 / 1e9);
        thread = new Thread(this::mixerLoop, "pulse-audio-mixer");
        thread.setDaemon(true);
        thread.setPriority(Thread.MAX_PRIORITY);
        thread.start();
    }

    public synchronized void shutdown() {
        running = false;
        if (thread != null) {
            LockSupport.unpark(thread);
            try { thread.join(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        if (line != null) {
            try { line.stop(); line.close(); } catch (Exception ignored) { }
        }
    }

    public boolean hardwareClock() { return hardware; }

    public String status() { return status; }

    public boolean isStarted() { return started; }

    public long frameNow() { return nextFrame; }

    public void setVolumes(double master, double music, double sfx) {
        masterVol = (float) master;
        musicVol = (float) music;
        sfxVol = (float) sfx;
    }

    // ------------------------------------------------------------------ clock
    /** Seconds of output timeline (frames played / 44100) at the given System.nanoTime(). */
    public double outSecondsAtNano(long nano) { return nano / 1e9 + offsetSec; }

    // ------------------------------------------------------------------ commands
    /** Runs a command on the mixer thread at the next chunk boundary (or inline when offline). */
    public void post(Runnable r) {
        if (thread == null) { r.run(); return; }
        commands.add(r);
    }

    public void postAndWait(Runnable r) {
        if (thread == null || Thread.currentThread() == thread) { r.run(); return; }
        CountDownLatch latch = new CountDownLatch(1);
        commands.add(() -> { try { r.run(); } finally { latch.countDown(); } });
        LockSupport.unpark(thread);
        try { latch.await(750, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    // ------------------------------------------------------------------ track control (call via post*)
    /** Creates a track (not yet added). */
    public Track newTrack(PcmBuffer pcm, Bus bus) { return new Track(pcm, bus); }

    /** Adds a track now; mixer-thread only (use inside post/postAndWait). */
    public void addTrack(Track t) { tracks.add(t); }

    public void removeTrack(Track t) {
        t.finished = true;
        tracks.remove(t);
    }

    public void fadeTo(Track t, float targetGain, double seconds, boolean stopWhenSilent) {
        t.target = targetGain;
        t.step = seconds <= 0 ? 1f : (float) ((targetGain - t.gain) / (seconds * RATE));
        if (seconds <= 0) t.gain = targetGain;
        t.stopAtSilence = stopWhenSilent;
    }

    /** One-shot SFX. Safe from any thread. */
    public void playOneShot(PcmBuffer pcm, Bus bus, long startFrameAbs) {
        Track t = new Track(pcm, bus);
        t.startFrame = startFrameAbs;
        post(() -> tracks.add(t));
    }

    // ------------------------------------------------------------------ mixing
    private void mixerLoop() {
        long t0 = System.nanoTime();
        long frames = 0;
        long lastFp = -1;
        boolean haveFp = false;
        while (running) {
            renderChunk(chunkOut, CHUNK);
            if (line != null) {
                for (int i = 0; i < CHUNK * 2; i++) {
                    short s = chunkOut[i];
                    bytes[2 * i] = (byte) s;
                    bytes[2 * i + 1] = (byte) (s >> 8);
                }
                line.write(bytes, 0, bytes.length);
                long fp = line.getLongFramePosition();
                long now = System.nanoTime();
                if (fp > 0 && fp != lastFp) {
                    lastFp = fp;
                    double est = fp / (double) RATE - now / 1e9;
                    if (!haveFp) { offsetSec = est; haveFp = true; }
                    else offsetSec = Math.max(est, offsetSec - 2e-6);
                }
            } else {
                // virtual device: pace to the wall clock; "played" == wall time since start
                frames += CHUNK;
                long due = t0 + (long) (frames * 1e9 / RATE) - 8_000_000L; // render ~8 ms ahead
                long wait;
                while ((wait = due - System.nanoTime()) > 0 && running) LockSupport.parkNanos(Math.min(wait, 2_000_000L));
                offsetSec = -(t0 / 1e9);
            }
        }
    }

    /** Mixes `frames` frames into `out` (interleaved stereo shorts) and advances the timeline. */
    public void renderChunk(short[] out, int frames) {
        Runnable cmd;
        while ((cmd = commands.poll()) != null) cmd.run();

        int n = frames * 2;
        for (int i = 0; i < n; i++) mix[i] = 0f;
        long chunkStart = nextFrame;
        float master = masterVol;

        for (int ti = tracks.size() - 1; ti >= 0; ti--) {
            Track t = tracks.get(ti);
            if (t.finished) { tracks.remove(ti); continue; }
            float bus = master * (t.bus == Bus.MUSIC ? musicVol : t.bus == Bus.SFX ? sfxVol : 1f);
            mixTrack(t, chunkStart, frames, bus);
            if (t.finished) {
                tracks.remove(ti);
                if (t.onEnded != null && t.naturalEnd) t.onEnded.run();
            }
        }

        for (int i = 0; i < n; i++) {
            float v = mix[i];
            if (v > 1f) v = 1f; else if (v < -1f) v = -1f;
            out[i] = (short) (v * 32767f);
        }
        nextFrame = chunkStart + frames;
    }

    private void mixTrack(Track t, long chunkStart, int frames, float busGain) {
        int begin = 0;
        if (t.startFrame != Long.MIN_VALUE && t.startFrame > chunkStart) {
            long d = t.startFrame - chunkStart;
            if (d >= frames) return;
            begin = (int) d;
        }
        short[] d = t.pcm.data;
        int len = t.pcm.frames();
        for (int i = begin; i < frames; i++) {
            if (t.pos >= len - 1) {
                if (t.loop && len > 1) t.pos -= (len - 1);
                else { t.finished = true; t.naturalEnd = true; return; }
            }
            if (t.pos < 0) { t.pos += t.rate; continue; }
            int p0 = (int) t.pos;
            float f = (float) (t.pos - p0);
            int i0 = p0 * 2, i1 = i0 + 2;
            float l = (d[i0] + (d[i1] - d[i0]) * f) * (1f / 32768f);
            float r = (d[i0 + 1] + (d[i1 + 1] - d[i0 + 1]) * f) * (1f / 32768f);
            if (t.gain != t.target) {
                t.gain += t.step;
                if ((t.step > 0 && t.gain >= t.target) || (t.step < 0 && t.gain <= t.target) || t.step == 0) t.gain = t.target;
                if (t.stopAtSilence && t.gain <= 0.0001f && t.target <= 0.0001f) { t.finished = true; return; }
            }
            float g = t.gain * busGain;
            mix[2 * i] += l * g;
            mix[2 * i + 1] += r * g;
            t.pos += t.rate;
        }
    }

    // ------------------------------------------------------------------ offline helpers (tests / tools)
    /** Renders `seconds` of audio, discarding the PCM, and returns the rendered chunk data if requested. */
    public void advance(double seconds) {
        int total = (int) Math.round(seconds * RATE);
        while (total > 0) {
            int c = Math.min(CHUNK, total);
            renderChunk(chunkOut, c);
            total -= c;
        }
    }

    /** Renders `seconds` and returns the interleaved stereo samples produced. */
    public short[] capture(double seconds) {
        int total = (int) Math.round(seconds * RATE);
        short[] all = new short[total * 2];
        int done = 0;
        while (done < total) {
            int c = Math.min(CHUNK, total - done);
            renderChunk(chunkOut, c);
            System.arraycopy(chunkOut, 0, all, done * 2, c * 2);
            done += c;
        }
        return all;
    }
}
