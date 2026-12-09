package game;

import models.Song;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;

/** Builds BPM-aligned charts. Built-in songs each have a rhythm chart matching their generated drum groove. */
public final class BeatmapGenerator {
    private static final ConcurrentHashMap<Path, AudioBeatAnalyzer> AUDIO_ANALYSIS = new ConcurrentHashMap<>();

    private BeatmapGenerator() {
    }

    public static Beatmap generate(Song song, String difficulty, long durationMs) {
        if (song == null) throw new IllegalArgumentException("Song must not be null");

        String level = difficulty == null ? "medium" : difficulty.toLowerCase(Locale.ROOT);
        if (song.getAudioPath() != null) {
            try {
                Path audioPath = Path.of(song.getAudioPath()).toAbsolutePath().normalize();
                if (Files.isRegularFile(audioPath)) {
                    AudioBeatAnalyzer audio = analysisFor(audioPath);
                    return generateFromAudio(song, level, durationMs, audio);
                }
            } catch (Exception ignored) {
                // Keep the BPM-based chart available if an audio decoder cannot analyze this file.
            }
        }

        RhythmChart chart = chartFor(song.getTitle());
        double beatMs = 60_000.0 / song.getBpm();
        int[] steps = chart.stepsFor(level);
        List<Note> notes = new ArrayList<>();
        long firstBarMs = Math.round(beatMs * 4); // Give BPM-only fallback charts a one-bar count-in.
        int id = 0;

        for (int bar = 0; firstBarMs + bar * beatMs * 4 < durationMs; bar++) {
            for (int step : steps) {
                long noteTime = Math.round(firstBarMs + bar * beatMs * 4 + step * beatMs / 4.0);
                if (noteTime >= durationMs) continue;
                int lane = chart.lanes[(bar * 3 + id) % chart.lanes.length];
                boolean hold = bar % 4 == 0 && step == chart.holdStep;
                NoteType type = hold ? NoteType.HOLD : NoteType.TAP;
                long holdDuration = hold ? Math.round(beatMs * chart.holdBeats) : 0;
                notes.add(new Note(id++, lane, type, noteTime, holdDuration));
            }
        }

        return new Beatmap(song.getTitle(), song.getAudioPath() == null ? "demo-audio.wav" : song.getAudioPath(),
                Difficulty.get(level), 4, song.getBpm(), notes);
    }

    public static long getAnalyzedDurationMs(Song song) {
        if (song == null || song.getAudioPath() == null) return -1;
        try {
            Path audioPath = Path.of(song.getAudioPath()).toAbsolutePath().normalize();
            if (!Files.isRegularFile(audioPath)) return -1;
            return analysisFor(audioPath).getDurationMs();
        } catch (Exception ignored) {
            return -1;
        }
    }

    private static AudioBeatAnalyzer analysisFor(Path path) throws Exception {
        AudioBeatAnalyzer cached = AUDIO_ANALYSIS.get(path);
        if (cached != null) return cached;
        AudioBeatAnalyzer analyzed = AudioBeatAnalyzer.analyze(path);
        AudioBeatAnalyzer previous = AUDIO_ANALYSIS.putIfAbsent(path, analyzed);
        return previous == null ? analyzed : previous;
    }

    private static Beatmap generateFromAudio(Song song, String level, long durationMs,
                                              AudioBeatAnalyzer audio) {
        double beatMs = audio.getBeatPeriodMs();
        double sixteenthMs = beatMs / 4.0;
        long chartStartMs = audio.getFirstBeatOffsetMs() + Math.round(beatMs * 4);
        int slotCount = Math.max(0, (int) Math.ceil((durationMs - chartStartMs) / sixteenthMs));
        double[] strengths = new double[slotCount];
        List<Double> strengthValues = new ArrayList<>(slotCount);
        for (int slot = 0; slot < slotCount; slot++) {
            long time = Math.round(chartStartMs + slot * sixteenthMs);
            strengths[slot] = audio.getOnsetStrength(time);
            if (strengths[slot] > 0) strengthValues.add(strengths[slot]);
        }
        strengthValues.sort(Comparator.naturalOrder());
        double mediumThreshold = quantile(strengthValues, 0.70);
        double easyThreshold = quantile(strengthValues, 0.35);
        double hardThreshold = quantile(strengthValues, 0.40);
        double fillThreshold = quantile(strengthValues, 0.88);
        double extremeThreshold = quantile(strengthValues, 0.58);

        List<Note> notes = new ArrayList<>();
        int id = 0;
        int lane = 0;
        for (int slot = 0; slot < slotCount; slot++) {
            boolean quarter = slot % 4 == 0;
            boolean eighth = slot % 2 == 0;
            double strength = strengths[slot];
            boolean selected;
            if ("easy".equals(level)) {
                selected = quarter && strength >= easyThreshold;
            } else if ("medium".equals(level)) {
                selected = quarter || (eighth && strength >= mediumThreshold);
            } else if ("hard".equals(level)) {
                selected = quarter || (eighth && strength >= hardThreshold)
                        || (!eighth && strength >= fillThreshold);
            } else {
                selected = quarter || (eighth && strength >= hardThreshold)
                        || (!eighth && strength >= extremeThreshold);
            }

            boolean hold = quarter && slot % 64 == 0 && slot > 0;
            if (!selected && !hold) continue;
            lane = (lane + 1 + (int) Math.round(strength * 1000)) % 4;
            long noteTime = Math.round(chartStartMs + slot * sixteenthMs);
            long holdDuration = hold ? Math.round(beatMs * 2) : 0;
            notes.add(new Note(id++, lane, hold ? NoteType.HOLD : NoteType.TAP, noteTime, holdDuration));
        }

        return new Beatmap(song.getTitle(), song.getAudioPath(), Difficulty.get(level), 4,
                audio.getBpm(), notes);
    }

    private static double quantile(List<Double> sortedValues, double q) {
        if (sortedValues.isEmpty()) return 0;
        int index = (int) Math.floor(q * (sortedValues.size() - 1));
        return sortedValues.get(index);
    }

    private static RhythmChart chartFor(String title) {
        String name = title == null ? "" : title.toLowerCase(Locale.ROOT);
        if (name.contains("neon overdrive") || name.contains("jingle bells")) {
            return new RhythmChart(new int[]{0, 4, 6, 8, 12, 14}, new int[]{2, 10},
                    new int[]{1, 3, 5, 7, 9, 11, 13, 15}, new int[]{0, 1, 2, 3, 2, 1},
                    0, 2.0);
        }
        if (name.contains("midnight synthwave") || name.contains("set fire to the rain")) {
            return new RhythmChart(new int[]{0, 4, 8, 12}, new int[]{6, 14},
                    new int[]{1, 3, 5, 7, 9, 11, 13, 15}, new int[]{0, 2, 1, 3, 0, 1},
                    0, 4.0);
        }
        if (name.contains("cybernetic horizon") || name.contains("i wanna be yours")) {
            return new RhythmChart(new int[]{0, 3, 4, 6, 8, 11, 12, 14},
                    new int[]{1, 5, 7, 9, 13, 15}, new int[]{2, 10},
                    new int[]{2, 0, 3, 1, 3, 2, 1}, 8, 2.0);
        }
        if (name.contains("pulse of eternity") || name.contains("photograph")) {
            return new RhythmChart(new int[]{0, 2, 4, 6, 8, 10, 12, 14},
                    new int[]{1, 7, 9, 15}, new int[]{3, 5, 11, 13},
                    new int[]{1, 3, 0, 2, 1, 0, 3}, 4, 2.0);
        }
        // Imported songs use their BPM with a steady quarter/eighth-note groove.
        return new RhythmChart(new int[]{0, 4, 6, 8, 12, 14}, new int[]{2, 10},
                new int[]{1, 3, 5, 7, 9, 11, 13, 15}, new int[]{0, 1, 2, 3}, 0, 2.0);
    }

    private static final class RhythmChart {
        private final int[] core;
        private final int[] hardFills;
        private final int[] extremeFills;
        private final int[] lanes;
        private final int holdStep;
        private final double holdBeats;

        private RhythmChart(int[] core, int[] hardFills, int[] extremeFills, int[] lanes,
                            int holdStep, double holdBeats) {
            this.core = core;
            this.hardFills = hardFills;
            this.extremeFills = extremeFills;
            this.lanes = lanes;
            this.holdStep = holdStep;
            this.holdBeats = holdBeats;
        }

        private int[] stepsFor(String level) {
            if ("easy".equals(level)) return new int[]{0, 4, 8, 12};
            if ("hard".equals(level)) return combine(core, hardFills);
            if ("extreme".equals(level)) return combine(combine(core, hardFills), extremeFills);
            return core;
        }

        private static int[] combine(int[] first, int[] second) {
            boolean[] selected = new boolean[16];
            for (int step : first) selected[step] = true;
            for (int step : second) selected[step] = true;
            int count = 0;
            for (boolean value : selected) if (value) count++;
            int[] result = new int[count];
            int index = 0;
            for (int step = 0; step < selected.length; step++) {
                if (selected[step]) result[index++] = step;
            }
            return result;
        }
    }
}
