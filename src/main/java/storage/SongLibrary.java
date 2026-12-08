package storage;

import audio.AudioDecoder;
import audio.PcmBuffer;
import game.Beatmap;
import game.BeatmapLoader;
import importer.AutoMapper;
import importer.OsuParser;
import models.ChartData;
import models.SongGroup;
import models.SongRecord;

import java.io.IOException;
import java.text.Collator;
import java.util.*;
import java.util.function.Function;

/**
 * One unified list of songs (built-in manifest + imported folders), search/sort, and turning a
 * chosen difficulty into a playable {@link Beatmap} (port of SongLibrary.js). Blocking calls -
 * run them off the EDT.
 */
public final class SongLibrary {
    public static final String IMPORTED_PREFIX = "imported:";
    static final double DEFAULT_PREVIEW_START_SECONDS = 15.0;
    static final double DEFAULT_PREVIEW_START_RATIO = 0.3;

    /** What to preview for a group: real PCM plus where the preview starts. */
    public record PreviewSource(PcmBuffer pcm, double previewStart) {}

    private final BeatmapLoader builtIn;
    private final ImportedSongStorage imported;
    private final Function<Beatmap, PcmBuffer> synthesizer;
    private final LinkedHashMap<String, PcmBuffer> decodeCache = new LinkedHashMap<>(4, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, PcmBuffer> e) { return size() > 2; }
    };

    /** @param synthesizer renders a built-in chart's soundtrack (AudioManager::prepare) */
    public SongLibrary(BeatmapLoader builtIn, ImportedSongStorage imported, Function<Beatmap, PcmBuffer> synthesizer) {
        this.builtIn = builtIn;
        this.imported = imported;
        this.synthesizer = synthesizer;
    }

    public ImportedSongStorage importedStorage() { return imported; }

    public static boolean isImportedId(String id) { return id != null && id.startsWith(IMPORTED_PREFIX); }

    // ------------------------------------------------------------------ preview start helpers
    static Double resolvePreviewStartSeconds(Double previewStart, Double previewTimeMs) {
        if (previewStart != null && Double.isFinite(previewStart) && previewStart >= 0) return previewStart;
        if (previewTimeMs != null && Double.isFinite(previewTimeMs) && previewTimeMs >= 0) return previewTimeMs / 1000;
        return null;
    }

    static double normalizePreviewStart(Double value, Double duration) {
        if (value != null && Double.isFinite(value) && value >= 0) return value;
        if (duration != null && Double.isFinite(duration) && duration > 0) return Math.min(DEFAULT_PREVIEW_START_SECONDS, duration * DEFAULT_PREVIEW_START_RATIO);
        return DEFAULT_PREVIEW_START_SECONDS;
    }

    // ------------------------------------------------------------------ listing
    public List<SongGroup> getGroups() {
        List<SongGroup> all = new ArrayList<>();
        all.addAll(builtInGroups());
        all.addAll(importedGroups());
        return sortGroupsAlphabetically(all);
    }

    public static List<SongGroup> sortGroupsAlphabetically(List<SongGroup> groups) {
        Collator c = Collator.getInstance();
        c.setStrength(Collator.PRIMARY);
        List<SongGroup> out = new ArrayList<>(groups);
        out.sort((a, b) -> {
            int t = c.compare(nz(a.title), nz(b.title));
            return t != 0 ? t : c.compare(nz(a.artist), nz(b.artist));
        });
        return out;
    }

    public static List<SongGroup> filterGroups(List<SongGroup> groups, String query) {
        String q = query == null ? "" : query.trim().toLowerCase();
        if (q.isEmpty()) return groups;
        List<SongGroup> out = new ArrayList<>();
        for (SongGroup g : groups) {
            if (nz(g.title).toLowerCase().contains(q) || nz(g.artist).toLowerCase().contains(q)
                    || nz(g.creator).toLowerCase().contains(q)) out.add(g);
        }
        return out;
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private List<SongGroup> builtInGroups() {
        Map<String, SongGroup> groups = new LinkedHashMap<>();
        for (BeatmapLoader.Entry e : builtIn.entries()) {
            String key = e.title() + "::" + e.artist();
            SongGroup g = groups.computeIfAbsent(key, k -> {
                SongGroup n = new SongGroup();
                n.id = "builtin:" + k;
                n.title = e.title();
                n.artist = e.artist();
                n.imported = false;
                n.coverResource = "/assets/images/cover-" + e.id() + ".png";
                n.previewStart = normalizePreviewStart(null, e.length());
                return n;
            });
            g.difficulties.add(new SongGroup.Diff(e.id(), e.difficulty(), e.bpm(), e.length()));
        }
        return new ArrayList<>(groups.values());
    }

    private List<SongGroup> importedGroups() {
        List<SongGroup> out = new ArrayList<>();
        for (SongRecord s : imported.getAllSongs()) {
            SongGroup g = new SongGroup();
            g.id = s.id;
            g.title = s.title;
            g.artist = s.artist;
            g.creator = s.creator;
            g.imported = true;
            g.coverPath = imported.coverPath(s);
            double approx = 0;
            for (SongRecord.DifficultyRecord d : s.difficulties) approx = Math.max(approx, d.length);
            g.previewStart = normalizePreviewStart(resolvePreviewStartSeconds(s.previewStart, null), approx);
            for (SongRecord.DifficultyRecord d : s.difficulties) g.difficulties.add(new SongGroup.Diff(d.id, d.version, d.bpm, d.length));
            out.add(g);
        }
        return out;
    }

    // ------------------------------------------------------------------ playable beatmaps
    /**
     * Builds the playable beatmap for a chart id (built-in id or imported "song::slug").
     * Auto-mapped imports are regenerated for the picked play difficulty with a seed of
     * songId:difficulty, so the same song+difficulty always gives the same chart.
     */
    public Beatmap resolvePlayable(String difficultyId, String playDifficultyId) throws IOException {
        if (!isImportedId(difficultyId)) return builtIn.load(difficultyId);

        String songId = difficultyId.split("::", 2)[0];
        SongRecord song = imported.getSong(songId);
        if (song == null) throw new IOException("This imported song is no longer in your library (it may have been removed).");
        SongRecord.DifficultyRecord diff = null;
        for (SongRecord.DifficultyRecord d : song.difficulties) if (d.id.equals(difficultyId)) diff = d;
        if (diff == null) throw new IOException("Chart data for this difficulty is missing.");

        ChartData chart = imported.getChart(song, diff);
        PcmBuffer pcm = decodeAudio(song);

        if (song.autoMapped) {
            String pd = playDifficultyId == null ? game.Difficulty.DEFAULT_ID : playDifficultyId;
            OsuParser.Result regen = AutoMapper.generate(pcm, song.audioFile, 0, pd, songId + ":" + pd);
            if (regen.ok) chart.notes = regen.data.notes;
            else System.err.println("[library] auto-map regeneration failed, using stored chart: " + regen.message);
        }
        chart.id = difficultyId;
        if (chart.title == null) chart.title = song.title;
        if (chart.artist == null) chart.artist = song.artist;
        if (chart.length <= 0) chart.length = diff.length;
        Beatmap bm = new Beatmap(chart);
        bm.imported = true;
        bm.audio = pcm;
        bm.allowsDifficultyModifiers = song.autoMapped;
        return bm;
    }

    private synchronized PcmBuffer decodeAudio(SongRecord song) throws IOException {
        PcmBuffer cached = decodeCache.get(song.id);
        if (cached != null) return cached;
        java.nio.file.Path p = imported.audioPath(song);
        if (!java.nio.file.Files.exists(p)) throw new IOException("The audio file for this song is missing from storage.");
        PcmBuffer pcm = AudioDecoder.decode(p);
        decodeCache.put(song.id, pcm);
        return pcm;
    }

    /** Built-in songs and auto-mapped imports support Easy..Expert; hand-charted imports don't. */
    public boolean allowsDifficultySelect(String id) {
        if (!isImportedId(id)) return true;
        SongRecord s = imported.getSong(id.split("::", 2)[0]);
        return s == null || s.autoMapped;
    }

    public void removeImportedSong(String songId) throws IOException {
        imported.deleteSong(songId);
        synchronized (this) { decodeCache.remove(songId); }
    }

    // ------------------------------------------------------------------ previews / density
    /** Audio for the menu preview, or null (never throws - a missing preview is cosmetic). */
    public PreviewSource getPreviewSource(SongGroup g) {
        try {
            if (g.imported) {
                SongRecord s = imported.getSong(g.id);
                if (s == null) return null;
                return new PreviewSource(decodeAudio(s), normalizePreviewStart(g.previewStart, null));
            }
            if (g.difficulties.isEmpty()) return null;
            Beatmap bm = builtIn.load(g.difficulties.get(0).id());
            Double chartStart = resolvePreviewStartSeconds(bm.previewStart, bm.previewTime);
            return new PreviewSource(synthesizer.apply(bm), chartStart != null ? chartStart : g.previewStart);
        } catch (IOException | RuntimeException e) {
            System.err.println("[library] preview unavailable: " + e.getMessage());
            return null;
        }
    }

    /** Note-count profile (0..1 per bucket) for the song card's strip; null if unavailable. */
    public double[] getNoteDensity(SongGroup g, int buckets) {
        try {
            List<ChartData.RawNote> notes;
            double length;
            if (g.imported) {
                SongRecord s = imported.getSong(g.id);
                if (s == null || s.difficulties.isEmpty()) return null;
                ChartData c = imported.getChart(s, s.difficulties.get(0));
                notes = c.notes;
                length = c.length > 0 ? c.length : s.difficulties.get(0).length;
            } else {
                if (g.difficulties.isEmpty()) return null;
                Beatmap bm = builtIn.load(g.difficulties.get(0).id());
                notes = new ArrayList<>();
                for (game.Note n : bm.notes) notes.add(new ChartData.RawNote(n.time, n.lane + 1, "tap"));
                length = bm.length;
            }
            return bucketize(notes, length, buckets);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static double[] bucketize(List<ChartData.RawNote> notes, double length, int buckets) {
        if (notes == null || notes.isEmpty() || !(length > 0)) return null;
        double[] b = new double[buckets];
        for (ChartData.RawNote n : notes) {
            int idx = Math.min(buckets - 1, Math.max(0, (int) Math.floor(n.time / length * buckets)));
            b[idx]++;
        }
        double max = 1;
        for (double v : b) max = Math.max(max, v);
        for (int i = 0; i < b.length; i++) b[i] /= max;
        return b;
    }
}
