package importer;

import models.ChartData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure text -> data parser for the osu! ".osu" format (port of OsuParser.js). Knows nothing about
 * files, Swing or storage. Output notes use PULSE's native units (seconds, 1-indexed lanes).
 * Only osu!mania (Mode: 3), 4-key charts are supported; anything else comes back as a structured,
 * friendly failure instead of an exception.
 */
public final class OsuParser {
    private OsuParser() {}

    static final double PLAYFIELD_WIDTH = 512;
    static final int SUPPORTED_KEY_COUNT = 4;

    public record TimingPoint(double time, int meter, boolean uninherited, Double bpm, double svMultiplier) {}

    public static final class Parsed {
        public String audioFilename = "";
        public Integer previewTimeMs;
        public int mode;
        public String title, artist, creator, version, source;
        public List<String> tags = new ArrayList<>();
        public int keyCount;
        public double bpm;
        public List<TimingPoint> timingPoints = new ArrayList<>();
        public String background;
        public List<ChartData.RawNote> notes = new ArrayList<>();
        public double lastNoteEndTime; // seconds
        public int noteCount() { return notes.size(); }
    }

    public static final class Result {
        public final boolean ok;
        public final Parsed data;
        public final String reason;
        public final String message;
        public final Integer keyCount;

        private Result(boolean ok, Parsed data, String reason, String message, Integer keyCount) {
            this.ok = ok; this.data = data; this.reason = reason; this.message = message; this.keyCount = keyCount;
        }
        static Result ok(Parsed p) { return new Result(true, p, null, null, null); }
        static Result fail(String reason, String message) { return new Result(false, null, reason, message, null); }
        static Result fail(String reason, String message, Integer keyCount) { return new Result(false, null, reason, message, keyCount); }
    }

    public static Result parse(String text) {
        if (text == null || text.isBlank()) return Result.fail("invalid-format", "The .osu file is empty or unreadable.");
        if (text.startsWith("﻿")) text = text.substring(1); // BOM

        Map<String, String> sections = splitSections(text);
        Map<String, String> general = keyValues(sections.get("General"));
        Map<String, String> metadata = keyValues(sections.get("Metadata"));
        Map<String, String> difficulty = keyValues(sections.get("Difficulty"));

        Integer modeParsed = general.containsKey("Mode") ? parseIntLenient(general.get("Mode")) : Integer.valueOf(0);
        int mode = modeParsed == null ? -1 : modeParsed;
        if (mode != 3) {
            return Result.fail("unsupported-mode", "This beatmap is not an osu!mania chart (only osu!mania is currently supported).");
        }

        Double cs = parseFloatLenient(difficulty.get("CircleSize"));
        if (cs == null) return Result.fail("invalid-format", "Could not determine the key count (CircleSize) for this beatmap.");
        int keyCount = (int) Math.floor(cs + 0.5);
        if (keyCount != SUPPORTED_KEY_COUNT) {
            return Result.fail("unsupported-key-count", "Only 4-key osu!mania beatmaps are currently supported.", keyCount);
        }

        List<TimingPoint> timing = parseTimingPoints(sections.getOrDefault("TimingPoints", ""));
        Double primaryBpm = null;
        for (TimingPoint p : timing) {
            if (p.uninherited() && p.bpm() != null) { primaryBpm = Math.round(p.bpm() * 100) / 100.0; break; }
        }

        List<ChartData.RawNote> notes = parseHitObjects(sections.getOrDefault("HitObjects", ""), keyCount);
        if (notes.isEmpty()) return Result.fail("no-hit-objects", "This difficulty has no notes to import.");

        double lastEnd = 0;
        for (ChartData.RawNote n : notes) lastEnd = Math.max(lastEnd, n.time + (n.duration == null ? 0 : n.duration));

        Parsed d = new Parsed();
        d.audioFilename = general.getOrDefault("AudioFilename", "").trim();
        d.previewTimeMs = general.containsKey("PreviewTime") ? parseIntLenient(general.get("PreviewTime")) : null;
        d.mode = mode;
        d.title = firstNonEmpty(metadata.get("Title"), metadata.get("TitleUnicode"), "Untitled");
        d.artist = firstNonEmpty(metadata.get("Artist"), metadata.get("ArtistUnicode"), "Unknown Artist");
        d.creator = metadata.getOrDefault("Creator", "").trim();
        d.version = firstNonEmpty(metadata.get("Version"), null, "Normal");
        d.source = metadata.getOrDefault("Source", "").trim();
        String tags = metadata.getOrDefault("Tags", "").trim();
        if (!tags.isEmpty()) for (String t : tags.split("\\s+")) if (!t.isEmpty()) d.tags.add(t);
        d.keyCount = keyCount;
        d.bpm = primaryBpm != null ? primaryBpm : 120;
        d.timingPoints = timing;
        d.background = parseBackgroundFilename(sections.getOrDefault("Events", ""));
        d.notes = notes;
        d.lastNoteEndTime = lastEnd;
        return Result.ok(d);
    }

    private static String firstNonEmpty(String a, String b, String fallback) {
        if (a != null && !a.isEmpty()) return a.trim();
        if (b != null && !b.isEmpty()) return b.trim();
        return fallback;
    }

    // ------------------------------------------------------------------ sections
    private static final Pattern HEADER = Pattern.compile("^\\[([A-Za-z0-9]+)]$");

    static Map<String, String> splitSections(String text) {
        Map<String, StringBuilder> acc = new LinkedHashMap<>();
        StringBuilder cur = null;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("//")) continue;
            Matcher m = HEADER.matcher(line);
            if (m.matches()) {
                cur = acc.computeIfAbsent(m.group(1), k -> new StringBuilder());
                continue;
            }
            if (cur != null) cur.append(raw).append('\n'); // lines before the first header are ignored
        }
        Map<String, String> sections = new LinkedHashMap<>();
        acc.forEach((k, v) -> sections.put(k, v.toString()));
        return sections;
    }

    static Map<String, String> keyValues(String section) {
        Map<String, String> out = new LinkedHashMap<>();
        if (section == null) return out;
        for (String line : section.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            int idx = t.indexOf(':');
            if (idx == -1) continue;
            out.put(t.substring(0, idx).trim(), t.substring(idx + 1).trim());
        }
        return out;
    }

    static List<TimingPoint> parseTimingPoints(String section) {
        List<TimingPoint> points = new ArrayList<>();
        for (String line : section.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] parts = t.split(",", -1);
            if (parts.length < 2) continue;
            Double time = parseFloatLenient(parts[0]);
            Double beatLength = parseFloatLenient(parts[1]);
            if (time == null || beatLength == null) continue;
            Integer meter = parts.length > 2 ? parseIntLenient(parts[2]) : Integer.valueOf(4);
            boolean uninherited = parts.length > 6 ? parts[6].trim().equals("1") : beatLength > 0;
            points.add(new TimingPoint(time, meter == null ? 4 : meter, uninherited,
                    uninherited && beatLength > 0 ? 60000 / beatLength : null,
                    !uninherited && beatLength < 0 ? -100 / beatLength : 1));
        }
        points.sort(Comparator.comparingDouble(TimingPoint::time));
        return points;
    }

    static List<ChartData.RawNote> parseHitObjects(String section, int keyCount) {
        double laneWidth = PLAYFIELD_WIDTH / keyCount;
        List<ChartData.RawNote> notes = new ArrayList<>();
        for (String line : section.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            String[] parts = t.split(",", -1);
            if (parts.length < 4) continue;
            Double x = parseFloatLenient(parts[0]);
            Integer time = parseIntLenient(parts[2]);
            Integer type = parseIntLenient(parts[3]);
            if (x == null || time == null || type == null) continue;

            int lane0 = Math.min(keyCount - 1, Math.max(0, (int) Math.floor(x / laneWidth)));
            boolean isHold = (type & 128) != 0;
            boolean isTap = (type & 1) != 0;
            if (!isHold && !isTap) continue; // slider/spinner in a mania map

            if (isHold) {
                String lastField = parts.length > 5 ? parts[5] : "";
                Integer endTime = parseIntLenient(lastField.split(":", -1)[0]);
                int duration = endTime != null ? Math.max(0, endTime - time) : 0;
                ChartData.RawNote n = new ChartData.RawNote(time / 1000.0, lane0 + 1, "hold");
                n.duration = duration / 1000.0;
                notes.add(n);
            } else {
                notes.add(new ChartData.RawNote(time / 1000.0, lane0 + 1, "tap"));
            }
        }
        notes.sort(Comparator.comparingDouble(n -> n.time));
        return notes;
    }

    private static final Pattern BG = Pattern.compile("^0,0,\"?([^\",]+)\"?");

    static String parseBackgroundFilename(String section) {
        for (String line : section.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("//")) continue;
            Matcher m = BG.matcher(t);
            if (m.find()) return m.group(1).trim();
        }
        return null;
    }

    // ------------------------------------------------------------------ JS-style lenient numbers
    private static final Pattern INT = Pattern.compile("^\\s*([+-]?\\d+)");
    private static final Pattern FLOAT = Pattern.compile("^\\s*([+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?)");

    /** parseInt(): leading integer, ignoring trailing junk; null for NaN. */
    static Integer parseIntLenient(String s) {
        if (s == null) return null;
        Matcher m = INT.matcher(s);
        if (!m.find()) return null;
        try { return Integer.parseInt(m.group(1).replace("+", "")); } catch (NumberFormatException e) { return null; }
    }

    /** parseFloat(): leading number, ignoring trailing junk; null for NaN/Infinity. */
    static Double parseFloatLenient(String s) {
        if (s == null) return null;
        Matcher m = FLOAT.matcher(s);
        if (!m.find()) return null;
        try {
            double v = Double.parseDouble(m.group(1));
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException e) { return null; }
    }
}
