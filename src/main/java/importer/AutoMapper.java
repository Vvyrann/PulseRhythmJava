package importer;

import audio.PcmBuffer;
import game.Difficulty;
import models.ChartData;
import utils.Biquad;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Procedural auto-mapping (port of AutoMapper.js): turns decoded audio into a playable 4K chart.
 * Same pipeline - a low-pass "drum" chain and a 300-3000 Hz "vocal" chain (Web Audio-accurate
 * biquads) feed coarse amplitude envelopes, which are peak-picked against adaptive thresholds,
 * merged into chord events and assigned to free lanes. Output matches {@link OsuParser.Parsed}
 * so imported charts of both kinds flow through the same code. Deterministic per seed.
 */
public final class AutoMapper {
    private AutoMapper() {}

    private static final int KEY_COUNT = 4;
    static final double ANALYSIS_SAMPLE_RATE = 11025;
    static final int HOP_SIZE = 64;

    static final double DRUM_LOWPASS_FREQUENCY = 150, DRUM_LOWPASS_Q = 0.8, DRUM_SENSITIVITY = 1.35,
            DRUM_NOISE_FLOOR = 0.02, DRUM_ADAPTIVE_WINDOW_MS = 1200, DRUM_MIN_INTERVAL_MS = 110;
    static final double VOCAL_BAND_LOW_HZ = 300, VOCAL_BAND_HIGH_HZ = 3000, VOCAL_FILTER_Q = 0.707,
            VOCAL_SENSITIVITY = 1.5, VOCAL_NOISE_FLOOR = 0.015, VOCAL_ADAPTIVE_WINDOW_MS = 1500, VOCAL_MIN_INTERVAL_MS = 160;
    static final double SUSTAIN_RATIO = 0.35, MIN_HOLD_SUSTAIN_MS = 130, MAX_HOLD_DURATION_MS = 2000, HOLD_TAIL_TRIM_MS = 20;
    static final double COINCIDENCE_WINDOW_MS = 45, DRUM_CHORD_STRENGTH_RATIO = 1.8;
    static final int MAX_SIMULTANEOUS_NOTES = 2;
    static final int MIN_VIABLE_BEATS = 8;
    static final double MAX_AUDIO_SECONDS = 15 * 60;

    // ------------------------------------------------------------------ deterministic RNG (xmur3 + mulberry32)
    /** Same seed => same sequence, matching the JS implementation bit-for-bit. */
    public interface Rng { double next(); }

    static Rng createSeededRng(String seed) {
        // xmur3
        int h = 1779033703 ^ seed.length();
        for (int i = 0; i < seed.length(); i++) {
            h = (h ^ seed.charAt(i)) * 0xCC9E2D51; // Math.imul(h ^ c, 3432918353)
            h = Integer.rotateLeft(h, 13);
        }
        h = (h ^ (h >>> 16)) * 0x85EBCA6B;          // 2246822507
        h = (h ^ (h >>> 13)) * 0xC2B2AE35;          // 3266489909
        h ^= h >>> 16;
        final int[] a = {h};                          // mulberry32 state (seed >>> 0 is the same bit pattern)
        return () -> {
            a[0] += 0x6D2B79F5;
            int t = (a[0] ^ (a[0] >>> 15)) * (1 | a[0]);
            t = (t + (t ^ (t >>> 7)) * (61 | t)) ^ t;
            return (((long) (t ^ (t >>> 14))) & 0xFFFFFFFFL) / 4294967296.0;
        };
    }

    // ------------------------------------------------------------------ data
    static final class Peak {
        int timeMs; double strength; double sustainMs; String source;
        Peak(int timeMs, double strength, double sustainMs, String source) {
            this.timeMs = timeMs; this.strength = strength; this.sustainMs = sustainMs; this.source = source;
        }
        Peak copy() { return new Peak(timeMs, strength, sustainMs, source); }
    }

    static final class Event {
        int timeMs; List<Peak> candidates = new ArrayList<>();
        Event(int timeMs, Peak first) { this.timeMs = timeMs; candidates.add(first); }
    }

    // ------------------------------------------------------------------ entry point
    /**
     * @param pcm        decoded track
     * @param fileName   original file name (title + default seed)
     * @param fileSize   original size in bytes (default seed only)
     * @param difficultyId easy | normal | hard | expert - controls note density only
     * @param seed       determinism seed, ideally songId:difficultyId; null falls back to a file-based seed
     */
    public static OsuParser.Result generate(PcmBuffer pcm, String fileName, long fileSize, String difficultyId, String seed) {
        if (pcm == null || pcm.frames() == 0) return OsuParser.Result.fail("invalid-file", "That doesn't look like a readable audio file.");
        Difficulty profile = Difficulty.get(difficultyId);
        Difficulty.Density density = profile.density;
        Rng rng = createSeededRng(seed != null ? seed : difficultyId + ":" + (fileName == null ? "" : fileName) + ":" + fileSize);

        if (pcm.duration() > MAX_AUDIO_SECONDS) {
            return OsuParser.Result.fail("too-long", "That track is too long to auto-map (15 minute limit).");
        }

        float[] drumEnv, vocalEnv;
        double hopSeconds = HOP_SIZE / ANALYSIS_SAMPLE_RATE;
        try {
            float[] mono = resample(pcm.toMono(), PcmBuffer.RATE, ANALYSIS_SAMPLE_RATE);
            drumEnv = envelopeFrom(filterDrum(mono));
            vocalEnv = envelopeFrom(filterVocal(mono));
        } catch (RuntimeException | OutOfMemoryError e) {
            return OsuParser.Result.fail("analysis-failed", "Auto-mapping failed while analyzing the track: " + e.getMessage());
        }

        List<Peak> drumPeaks = pickPeaks(drumEnv, hopSeconds, DRUM_SENSITIVITY * density.sensitivityMultiplier,
                DRUM_NOISE_FLOOR, DRUM_ADAPTIVE_WINDOW_MS, DRUM_MIN_INTERVAL_MS * density.minIntervalMultiplier, "drum");
        List<Peak> vocalPeaks = density.vocalEnabled
                ? pickPeaks(vocalEnv, hopSeconds, VOCAL_SENSITIVITY * density.sensitivityMultiplier,
                        VOCAL_NOISE_FLOOR, VOCAL_ADAPTIVE_WINDOW_MS, VOCAL_MIN_INTERVAL_MS * density.minIntervalMultiplier, "vocal")
                : new ArrayList<>();

        String noRhythm = "Couldn't find a clear beat in this track to auto-map (it may be too quiet or ambient).";
        if (drumPeaks.size() + vocalPeaks.size() < MIN_VIABLE_BEATS) return OsuParser.Result.fail("no-rhythm-detected", noRhythm);

        double coincidenceMs = COINCIDENCE_WINDOW_MS * (density.coincidenceWindowMultiplier != 0 ? density.coincidenceWindowMultiplier : 1);
        List<Event> events = mergePeaksIntoEvents(drumPeaks, vocalPeaks, coincidenceMs);
        applyDrumChordChance(events, rng, density.chordChance);
        List<ChartData.RawNote> notes = assignLanes(events, rng);
        if (notes.size() < MIN_VIABLE_BEATS) return OsuParser.Result.fail("no-rhythm-detected", noRhythm);

        OsuParser.Parsed d = new OsuParser.Parsed();
        d.audioFilename = fileName == null ? "" : fileName;
        d.previewTimeMs = null;
        d.mode = 3;
        d.title = titleFromFilename(fileName);
        d.artist = "Unknown Artist";
        d.creator = "AutoMapper";
        d.version = "Auto-Generated (" + profile.label + ")";
        d.source = "";
        d.tags.add("auto-generated");
        d.keyCount = KEY_COUNT;
        d.bpm = estimateBpm(events);
        d.notes = notes;
        double last = 0;
        for (ChartData.RawNote n : notes) last = Math.max(last, n.time + (n.duration == null ? 0 : n.duration));
        d.lastNoteEndTime = last;
        return OsuParser.Result.ok(d);
    }

    // ------------------------------------------------------------------ DSP
    /** Anti-aliased downsample (triangle kernel) - stands in for Web Audio's context resampling. */
    static float[] resample(float[] in, double fromRate, double toRate) {
        if (fromRate == toRate) return in;
        double ratio = fromRate / toRate;
        int outLen = Math.max(1, (int) Math.ceil(in.length / ratio));
        float[] out = new float[outLen];
        double half = ratio; // kernel spans +/- one output sample
        for (int n = 0; n < outLen; n++) {
            double centre = n * ratio;
            int lo = Math.max(0, (int) Math.ceil(centre - half));
            int hi = Math.min(in.length - 1, (int) Math.floor(centre + half));
            double sum = 0, wsum = 0;
            for (int i = lo; i <= hi; i++) {
                double w = 1 - Math.abs(i - centre) / half;
                if (w <= 0) continue;
                sum += in[i] * w;
                wsum += w;
            }
            out[n] = wsum > 0 ? (float) (sum / wsum) : 0f;
        }
        return out;
    }

    static float[] filterDrum(float[] mono) {
        Biquad lp = Biquad.lowpass(ANALYSIS_SAMPLE_RATE, DRUM_LOWPASS_FREQUENCY, DRUM_LOWPASS_Q);
        float[] out = new float[mono.length];
        for (int i = 0; i < mono.length; i++) out[i] = (float) lp.process(mono[i]);
        return out;
    }

    static float[] filterVocal(float[] mono) {
        Biquad hp = Biquad.highpass(ANALYSIS_SAMPLE_RATE, VOCAL_BAND_LOW_HZ, VOCAL_FILTER_Q);
        Biquad lp = Biquad.lowpass(ANALYSIS_SAMPLE_RATE, VOCAL_BAND_HIGH_HZ, VOCAL_FILTER_Q);
        float[] out = new float[mono.length];
        for (int i = 0; i < mono.length; i++) out[i] = (float) lp.process(hp.process(mono[i]));
        return out;
    }

    /** One envelope value per HOP_SIZE samples: max-abs in the window (keeps sharp transients). */
    static float[] envelopeFrom(float[] ch) {
        int frames = (int) Math.ceil(ch.length / (double) HOP_SIZE);
        float[] env = new float[frames];
        for (int f = 0; f < frames; f++) {
            int start = f * HOP_SIZE, end = Math.min(ch.length, start + HOP_SIZE);
            float peak = 0;
            for (int i = start; i < end; i++) { float a = Math.abs(ch[i]); if (a > peak) peak = a; }
            env[f] = peak;
        }
        return env;
    }

    // ------------------------------------------------------------------ peak picking
    static List<Peak> pickPeaks(float[] env, double hopSeconds, double sensitivity, double noiseFloor,
                                double adaptiveWindowMs, double minIntervalMs, String source) {
        int windowFrames = Math.max(1, jsRound((adaptiveWindowMs / 1000) / hopSeconds));
        int minGapFrames = Math.max(1, jsRound((minIntervalMs / 1000) / hopSeconds));

        double rollingSum = 0;
        float[] contributions = new float[env.length];
        List<Peak> peaks = new ArrayList<>();
        double lastPeakFrame = Double.NEGATIVE_INFINITY;
        double suppressUntilFrame = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < env.length; i++) {
            float contribution = i < suppressUntilFrame ? 0f : env[i];
            contributions[i] = contribution;
            rollingSum += contribution;
            if (i >= windowFrames) rollingSum -= contributions[i - windowFrames];
            int windowSize = Math.min(i + 1, windowFrames);
            double localAverage = rollingSum / windowSize;
            double threshold = Math.max(noiseFloor, localAverage * sensitivity);

            if (env[i] < threshold) continue;
            if (i - lastPeakFrame < minGapFrames) continue;

            float prev = i > 0 ? env[i - 1] : 0f;
            float next = i + 1 < env.length ? env[i + 1] : 0f;
            if (env[i] < prev || env[i] < next) continue; // only a genuine local max

            double sustainMs = measureSustain(env, i, hopSeconds, threshold);
            peaks.add(new Peak(jsRound(i * hopSeconds * 1000), threshold > 0 ? env[i] / threshold : 1, sustainMs, source));

            int sustainFrames = jsRound((sustainMs / 1000) / hopSeconds);
            lastPeakFrame = i + sustainFrames;
            suppressUntilFrame = lastPeakFrame;
        }
        return peaks;
    }

    static double measureSustain(float[] env, int peakFrame, double hopSeconds, double threshold) {
        double peakValue = env[peakFrame];
        double sustainLevel = Math.max(threshold, peakValue * SUSTAIN_RATIO);
        int maxFrames = jsRound((MAX_HOLD_DURATION_MS / 1000) / hopSeconds);
        int frame = peakFrame;
        while (frame + 1 < env.length && frame - peakFrame < maxFrames && env[frame + 1] >= sustainLevel) frame++;
        return (frame - peakFrame) * hopSeconds * 1000;
    }

    // ------------------------------------------------------------------ events / lanes
    static List<Event> mergePeaksIntoEvents(List<Peak> drum, List<Peak> vocal, double coincidenceMs) {
        List<Peak> all = new ArrayList<>(drum);
        all.addAll(vocal);
        all.sort(Comparator.comparingInt(p -> p.timeMs));
        List<Event> events = new ArrayList<>();
        for (Peak p : all) {
            Event cur = events.isEmpty() ? null : events.get(events.size() - 1);
            if (cur != null && p.timeMs - cur.timeMs <= coincidenceMs) cur.candidates.add(p);
            else events.add(new Event(p.timeMs, p));
        }
        for (Event e : events) {
            if (e.candidates.size() <= MAX_SIMULTANEOUS_NOTES) continue;
            e.candidates = new ArrayList<>(rankCandidates(e.candidates).subList(0, MAX_SIMULTANEOUS_NOTES));
        }
        return events;
    }

    static List<Peak> rankCandidates(List<Peak> candidates) {
        List<Peak> sorted = new ArrayList<>(candidates);
        sorted.sort((a, b) -> {
            if (!a.source.equals(b.source)) return a.source.equals("drum") ? -1 : 1;
            return Double.compare(b.strength, a.strength);
        });
        return sorted;
    }

    static void applyDrumChordChance(List<Event> events, Rng rng, double chordChance) {
        if (chordChance == 0) return;
        for (Event e : events) {
            Peak solo = e.candidates.size() == 1 ? e.candidates.get(0) : null;
            if (solo != null && solo.source.equals("drum") && solo.strength >= DRUM_CHORD_STRENGTH_RATIO
                    && rng.next() < chordChance) {
                e.candidates.add(solo.copy());
            }
        }
    }

    static List<ChartData.RawNote> assignLanes(List<Event> events, Rng rng) {
        List<ChartData.RawNote> notes = new ArrayList<>();
        double[] busyUntil = new double[4];
        java.util.Arrays.fill(busyUntil, Double.NEGATIVE_INFINITY);
        List<Integer> previous = new ArrayList<>();

        for (Event event : events) {
            List<Integer> available = new ArrayList<>();
            for (int l = 0; l < 4; l++) if (busyUntil[l] <= event.timeMs) available.add(l);
            if (available.isEmpty()) continue; // every lane mid-hold: skip rather than overlap

            List<Peak> candidates = event.candidates;
            if (candidates.size() > available.size()) {
                candidates = new ArrayList<>(rankCandidates(candidates).subList(0, available.size()));
            }
            List<Integer> lanes = pickLanes(candidates.size(), previous, available, rng);

            for (int idx = 0; idx < lanes.size(); idx++) {
                int lane0 = lanes.get(idx);
                Peak c = candidates.get(idx);
                boolean isHold = c.sustainMs >= MIN_HOLD_SUSTAIN_MS;
                ChartData.RawNote note = new ChartData.RawNote(c.timeMs / 1000.0, lane0 + 1, isHold ? "hold" : "tap");
                if (isHold) {
                    double durationMs = Math.max(MIN_HOLD_SUSTAIN_MS, c.sustainMs - HOLD_TAIL_TRIM_MS);
                    note.duration = durationMs / 1000;
                    busyUntil[lane0] = c.timeMs + durationMs;
                } else {
                    busyUntil[lane0] = c.timeMs;
                }
                notes.add(note);
            }
            previous = lanes;
        }
        notes.sort(Comparator.comparingDouble(n -> n.time));
        return notes;
    }

    static List<Integer> pickLanes(int count, List<Integer> previous, List<Integer> pool, Rng rng) {
        List<Integer> preferred = new ArrayList<>();
        for (int l : pool) if (!previous.contains(l)) preferred.add(l);
        List<Integer> available = new ArrayList<>(preferred.size() >= count ? preferred : pool);
        List<Integer> chosen = new ArrayList<>();
        while (chosen.size() < count && !available.isEmpty()) {
            int idx = (int) Math.floor(rng.next() * available.size());
            chosen.add(available.remove(idx));
        }
        return chosen;
    }

    static double estimateBpm(List<Event> events) {
        if (events.size() < 2) return 120;
        List<Integer> intervals = new ArrayList<>();
        for (int i = 1; i < events.size(); i++) intervals.add(events.get(i).timeMs - events.get(i - 1).timeMs);
        intervals.sort(Integer::compare);
        int median = intervals.get(intervals.size() / 2);
        if (median == 0) return 120;
        double bpm = 60000.0 / median;
        while (bpm < 80) bpm *= 2;
        while (bpm > 180) bpm /= 2;
        return Math.round(bpm * 100) / 100.0;
    }

    static String titleFromFilename(String name) {
        if (name == null || name.isEmpty()) return "Auto-Generated Track";
        String noExt = name.replaceAll("\\.[^./\\\\]+$", "");
        String cleaned = noExt.replaceAll("[_-]+", " ").trim();
        return cleaned.isEmpty() ? "Auto-Generated Track" : cleaned;
    }

    private static int jsRound(double v) { return (int) Math.floor(v + 0.5); }
}
