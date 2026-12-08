package audio;

import game.Beatmap;
import game.Judgement;
import game.Note;
import game.NoteType;
import utils.Biquad;

import java.util.Random;

/**
 * Offline renderers for the procedural audio the original synthesized with Web Audio
 * oscillators: the per-chart backing track (bass pulse + a blip per note) and every SFX.
 * Envelopes copy AudioManager.js's _scheduleTone(): linear attack to peak, then an
 * exponential ramp down to 0.0001 at the tone's end.
 */
public final class Synth {
    private Synth() {}

    public static final double[] LANE_PITCHES = {523.25, 659.25, 783.99, 987.77}; // C5 E5 G5 B5

    public enum Wave { SINE, TRIANGLE, SAW, SQUARE }

    private static double polyBlep(double t, double dt) {
        if (t < dt) {
            t /= dt;
            return t + t - t * t - 1;
        } else if (t > 1 - dt) {
            t = (t - 1) / dt;
            return t * t + t + t + 1;
        }
        return 0;
    }

    private static double osc(Wave w, double p, double inc) {
        switch (w) {
            case SINE: return Math.sin(2 * Math.PI * p);
            case TRIANGLE: return p < 0.25 ? 4 * p : (p < 0.75 ? 2 - 4 * p : 4 * p - 4);
            case SAW: {
                double q = p + 0.5;
                if (q >= 1) q -= 1;
                return 2 * q - 1 - polyBlep(q, inc);
            }
            default: {
                double naive = p < 0.5 ? 1 : -1;
                double q = p + 0.5;
                if (q >= 1) q -= 1;
                return naive + polyBlep(p, inc) - polyBlep(q, inc);
            }
        }
    }

    /** Adds one enveloped oscillator tone into a mono float buffer. */
    public static void tone(float[] out, double startSec, double durSec, double freq, Wave w, double peak, double attack) {
        int start = (int) Math.round(startSec * PcmBuffer.RATE);
        int n = (int) Math.ceil(durSec * PcmBuffer.RATE);
        double inc = freq / PcmBuffer.RATE;
        double ratio = 0.0001 / peak;
        double phase = 0;
        double decayLen = Math.max(durSec - attack, 1e-6);
        for (int i = 0; i < n; i++) {
            int idx = start + i;
            if (idx < 0) { phase = (phase + inc) % 1.0; continue; }
            if (idx >= out.length) break;
            double t = i / (double) PcmBuffer.RATE;
            double env = t < attack ? peak * (t / attack) : peak * Math.pow(ratio, (t - attack) / decayLen);
            out[idx] += (float) (osc(w, phase, inc) * env);
            phase += inc;
            if (phase >= 1) phase -= 1;
        }
    }

    /** _scheduleTone's default attack: min(20 ms, 30% of the tone). */
    public static void tone(float[] out, double startSec, double durSec, double freq, Wave w, double peak) {
        tone(out, startSec, durSec, freq, w, peak, Math.min(0.02, durSec * 0.3));
    }

    // ---------------------------------------------------------------------
    // Backing track for built-in charts
    // ---------------------------------------------------------------------
    /** Bass pulse on every beat plus a blip per chart note (AudioManager.scheduleSong). */
    public static PcmBuffer renderSong(Beatmap bm) {
        double lastEnd = bm.length;
        for (Note n : bm.notes) lastEnd = Math.max(lastEnd, n.endTime() + 0.5);
        float[] mono = new float[(int) Math.ceil((lastEnd + 0.5) * PcmBuffer.RATE)];

        double beat = 60.0 / bm.bpm;
        for (double t = 0; t < bm.length; t += beat) {
            tone(mono, t, beat * 0.4, 110, Wave.TRIANGLE, 0.18);
        }
        for (Note n : bm.notes) {
            double freq = LANE_PITCHES[n.lane % LANE_PITCHES.length];
            boolean golden = n.type == NoteType.GOLDEN;
            tone(mono, n.time, 0.12, freq, golden ? Wave.SAW : Wave.SINE, golden ? 0.22 : 0.14);
            if (n.isHold() || n.duration > 0) {
                tone(mono, n.time, n.duration > 0 ? n.duration : 0.3, freq * 0.5, Wave.SINE, 0.08);
            }
        }
        return PcmBuffer.fromMono(mono);
    }

    // ---------------------------------------------------------------------
    // SFX
    // ---------------------------------------------------------------------
    /** Keyclap hit: band-passed noise snap + sine pitch-drop thump (AudioManager.playHitSound). */
    public static PcmBuffer hit(double velocity) {
        double v = Math.min(Math.max(velocity, 0), 1);
        int n = (int) (0.12 * PcmBuffer.RATE);
        float[] out = new float[n];

        Random rnd = new Random(1234);
        Biquad bp = Biquad.bandpass(PcmBuffer.RATE, 2200, 0.9);
        double snapPeak = 0.5 * v, snapDecay = 0.035;
        int snapN = (int) ((snapDecay + 0.02) * PcmBuffer.RATE);
        for (int i = 0; i < snapN && i < n; i++) {
            double t = i / (double) PcmBuffer.RATE;
            double env = t < snapDecay ? snapPeak * Math.pow(0.0001 / Math.max(snapPeak, 1e-9), t / snapDecay) : 0.0001;
            out[i] += (float) (bp.process(rnd.nextDouble() * 2 - 1) * env);
        }

        double bodyPeak = 0.55 * v, bodyDecay = 0.09;
        double phase = 0;
        int bodyN = (int) ((bodyDecay + 0.02) * PcmBuffer.RATE);
        for (int i = 0; i < bodyN && i < n; i++) {
            double t = i / (double) PcmBuffer.RATE;
            double f = t < 0.02 ? 800 * Math.pow(150.0 / 800.0, t / 0.02) : 150;
            double env = t < bodyDecay ? bodyPeak * Math.pow(0.0001 / Math.max(bodyPeak, 1e-9), t / bodyDecay) : 0.0001;
            out[i] += (float) (Math.sin(2 * Math.PI * phase) * env);
            phase += f / PcmBuffer.RATE;
        }
        return PcmBuffer.fromMono(out);
    }

    public static PcmBuffer hit(Judgement j) { return hit(j.velocity()); }

    public static PcmBuffer miss() {
        float[] out = new float[(int) (0.25 * PcmBuffer.RATE)];
        tone(out, 0, 0.16, 140, Wave.SAW, 0.16);
        return PcmBuffer.fromMono(out);
    }

    public static PcmBuffer menu() {
        float[] out = new float[(int) (0.12 * PcmBuffer.RATE)];
        tone(out, 0, 0.05, 720, Wave.SQUARE, 0.1);
        return PcmBuffer.fromMono(out);
    }

    public static PcmBuffer comboMilestone() {
        float[] out = new float[(int) (0.4 * PcmBuffer.RATE)];
        double[] f = {880, 1108.7, 1318.5};
        for (int i = 0; i < f.length; i++) tone(out, i * 0.05, 0.09, f[i], Wave.TRIANGLE, 0.18);
        return PcmBuffer.fromMono(out);
    }

    public static PcmBuffer comboMilestoneBig() {
        float[] out = new float[(int) (1.0 * PcmBuffer.RATE)];
        double[] arp = {523.25, 659.25, 783.99, 1046.5, 1318.5};
        for (int i = 0; i < arp.length; i++) tone(out, i * 0.06, 0.14, arp[i], Wave.TRIANGLE, 0.2);
        double chordStart = arp.length * 0.06;
        for (double f : new double[]{1046.5, 1318.5, 1568}) tone(out, chordStart, 0.35, f, Wave.SINE, 0.12);
        return PcmBuffer.fromMono(out);
    }

    public static PcmBuffer countdown(boolean go) {
        double dur = go ? 0.18 : 0.12;
        float[] out = new float[(int) ((dur + 0.05) * PcmBuffer.RATE)];
        tone(out, 0, dur, go ? 880 : 440, Wave.SINE, 0.3, 0.01);
        return PcmBuffer.fromMono(out);
    }

    /** Calibration metronome tick (square 1350 Hz, 2 ms attack, 55 ms decay). */
    public static PcmBuffer metronome() {
        float[] out = new float[(int) (0.1 * PcmBuffer.RATE)];
        tone(out, 0, 0.055, 1350, Wave.SQUARE, 0.28, 0.002);
        return PcmBuffer.fromMono(out);
    }
}
