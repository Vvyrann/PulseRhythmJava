package storage;

import com.google.gson.JsonParseException;
import models.ChartData;
import models.SongRecord;
import utils.JsonUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Imported songs on disk (replaces the original's IndexedDB): one folder per song under
 * {dataDir}/songs/, holding song.json, a copy of the audio, an optional cover and one chart JSON
 * per difficulty. Originals are only ever read. A song is written to a temp folder and swapped in,
 * so a failed import never leaves a half-written or lost song.
 */
public final class ImportedSongStorage {
    private final Path root;
    private final List<String> warnings = new ArrayList<>();

    public ImportedSongStorage(Path dataDir) {
        this.root = dataDir.resolve("songs");
    }

    public Path root() { return root; }

    /** Problems met while scanning (unreadable song folders) - taken once by the UI. */
    public synchronized List<String> takeWarnings() {
        List<String> copy = new ArrayList<>(warnings);
        warnings.clear();
        return copy;
    }

    public Path dirFor(String songId) {
        String safe = songId.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.length() > 80) safe = safe.substring(0, 80);
        return root.resolve(safe + "-" + shortHash(songId));
    }

    private static String shortHash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    /**
     * Writes a song. audioSource/coverSource are COPIED (never moved/altered); charts maps each
     * difficulty's chartFile name to its data.
     */
    public synchronized void putSong(SongRecord rec, Path audioSource, Path coverSource, Map<String, ChartData> charts) throws IOException {
        Files.createDirectories(root);
        Path finalDir = dirFor(rec.id);
        Path tmp = Files.createTempDirectory(root, ".import-");
        try {
            Files.copy(audioSource, tmp.resolve(rec.audioFile), StandardCopyOption.REPLACE_EXISTING);
            if (coverSource != null && rec.coverFile != null) Files.copy(coverSource, tmp.resolve(rec.coverFile), StandardCopyOption.REPLACE_EXISTING);
            for (Map.Entry<String, ChartData> e : charts.entrySet()) JsonUtils.write(tmp.resolve(e.getKey()), e.getValue(), false);
            JsonUtils.write(tmp.resolve("song.json"), rec);

            Path old = null;
            if (Files.exists(finalDir)) {
                old = root.resolve(".old-" + System.nanoTime());
                Files.move(finalDir, old);
            }
            try {
                Files.move(tmp, finalDir);
            } catch (IOException e) {
                if (old != null) Files.move(old, finalDir); // restore
                throw e;
            }
            if (old != null) deleteRecursively(old);
        } finally {
            if (Files.exists(tmp)) deleteRecursively(tmp);
        }
    }

    public synchronized List<SongRecord> getAllSongs() {
        List<SongRecord> out = new ArrayList<>();
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> dirs = Files.list(root)) {
            for (Path d : (Iterable<Path>) dirs.filter(Files::isDirectory).sorted()::iterator) {
                if (d.getFileName().toString().startsWith(".")) continue;
                Path json = d.resolve("song.json");
                if (!Files.exists(json)) continue;
                try {
                    SongRecord r = JsonUtils.read(json, SongRecord.class).sanitize();
                    if (r.id == null || r.title == null) throw new JsonParseException("missing id/title");
                    out.add(r);
                } catch (IOException | JsonParseException e) {
                    warnings.add("Skipped an unreadable imported song (" + d.getFileName() + "): " + e.getMessage());
                }
            }
        } catch (IOException e) {
            warnings.add("Couldn't read the imported songs folder: " + e.getMessage());
        }
        return out;
    }

    public synchronized SongRecord getSong(String songId) {
        Path json = dirFor(songId).resolve("song.json");
        if (!Files.exists(json)) return null;
        try { return JsonUtils.read(json, SongRecord.class).sanitize(); }
        catch (IOException | JsonParseException e) { return null; }
    }

    public Path audioPath(SongRecord s) { return dirFor(s.id).resolve(s.audioFile); }

    public Path coverPath(SongRecord s) {
        if (s.coverFile == null) return null;
        Path p = dirFor(s.id).resolve(s.coverFile);
        return Files.exists(p) ? p : null;
    }

    public ChartData getChart(SongRecord s, SongRecord.DifficultyRecord d) throws IOException {
        try { return JsonUtils.read(dirFor(s.id).resolve(d.chartFile), ChartData.class); }
        catch (JsonParseException e) { throw new IOException("Chart data is corrupted: " + e.getMessage(), e); }
    }

    public synchronized void deleteSong(String songId) throws IOException {
        Path d = dirFor(songId);
        if (Files.exists(d)) deleteRecursively(d);
    }

    /** Existing song that a new import would duplicate: same id, or same normalized artist+title. */
    public SongRecord findDuplicate(String id, String artist, String title) {
        List<SongRecord> songs = getAllSongs();
        if (id != null) for (SongRecord s : songs) if (id.equals(s.id)) return s;
        String wa = norm(artist), wt = norm(title);
        if (wa.isEmpty() && wt.isEmpty()) return null;
        for (SongRecord s : songs) if (norm(s.artist).equals(wa) && norm(s.title).equals(wt)) return s;
        return null;
    }

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase().replaceAll("\\s+", " "); }

    private static void deleteRecursively(Path p) throws IOException {
        try (Stream<Path> w = Files.walk(p)) {
            for (Path x : (Iterable<Path>) w.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(x);
        }
    }
}
