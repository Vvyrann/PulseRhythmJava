package importer;

import audio.AudioDecoder;
import audio.PcmBuffer;
import models.ChartData;
import models.SongRecord;
import storage.ImportedSongStorage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * "Import Beatmap" (osu!mania 4K folder) and "Import Song" (raw audio, auto-mapped) workflows -
 * port of BeatmapImporter.js. Original files are only read; converted copies go to
 * {@link ImportedSongStorage}. Blocking: call from a worker thread. Never throws for bad input -
 * every failure comes back as {@link ImportResult#message}.
 */
public final class BeatmapImporter {
    private static final List<String> AUDIO_EXT = List.of(".mp3", ".ogg", ".wav");
    private static final List<String> IMAGE_EXT = List.of(".jpg", ".jpeg", ".png", ".webp");

    public static final class ImportResult {
        public boolean ok, cancelled, duplicate;
        public SongRecord song;
        public SongRecord existingSong;
        public List<String> warnings = new ArrayList<>();
        public String message;

        static ImportResult fail(String m) { ImportResult r = new ImportResult(); r.message = m; return r; }
    }

    private final ImportedSongStorage storage;
    private final Predicate<String> confirmOverwrite;

    /** @param confirmOverwrite asked (on the calling thread) whether to replace an existing duplicate; null = always decline. */
    public BeatmapImporter(ImportedSongStorage storage, Predicate<String> confirmOverwrite) {
        this.storage = storage;
        this.confirmOverwrite = confirmOverwrite != null ? confirmOverwrite : m -> false;
    }

    public static boolean isRawAudioFile(String name) {
        String l = name == null ? "" : name.toLowerCase();
        return AUDIO_EXT.stream().anyMatch(l::endsWith);
    }

    // ------------------------------------------------------------------ folder import
    public ImportResult importFromFolder(Path folder) {
        List<Path> entries;
        try (Stream<Path> s = Files.list(folder)) {
            entries = s.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException | RuntimeException e) {
            return ImportResult.fail("Couldn't read that folder: " + e.getMessage());
        }
        if (entries.isEmpty()) return ImportResult.fail("That folder appears to be empty.");

        List<Path> osu = entries.stream().filter(p -> p.getFileName().toString().toLowerCase().endsWith(".osu")).toList();
        if (osu.isEmpty()) {
            Optional<Path> audioOnly = entries.stream().filter(p -> isRawAudioFile(p.getFileName().toString())).findFirst();
            if (audioOnly.isPresent()) return importFromAudioFile(audioOnly.get());
            return ImportResult.fail("No .osu beatmap files were found in that folder.");
        }

        List<String> warnings = new ArrayList<>();
        List<OsuParser.Parsed> parsed = new ArrayList<>();
        String firstUnsupported = null;
        for (Path p : osu) {
            String name = p.getFileName().toString();
            String text;
            try { text = Files.readString(p, StandardCharsets.UTF_8); }
            catch (IOException | RuntimeException e) { warnings.add("Couldn't read \"" + name + "\": " + e.getMessage()); continue; }
            OsuParser.Result r;
            try { r = OsuParser.parse(text); }
            catch (RuntimeException e) { warnings.add("\"" + name + "\" is corrupted or invalid: " + e.getMessage()); continue; }
            if (!r.ok) {
                warnings.add("\"" + name + "\": " + r.message);
                if (firstUnsupported == null) firstUnsupported = r.message;
                continue;
            }
            parsed.add(r.data);
        }
        if (parsed.isEmpty()) {
            return ImportResult.fail(firstUnsupported != null ? firstUnsupported : "None of the .osu files in that folder could be imported.");
        }

        String audioName = parsed.stream().map(d -> d.audioFilename).filter(s -> s != null && !s.isEmpty()).findFirst().orElse(null);
        Path audio = findFile(entries, audioName, AUDIO_EXT);
        if (audio == null) {
            return ImportResult.fail(audioName != null
                    ? "Missing audio: couldn't find \"" + audioName + "\" in the selected folder."
                    : "Missing audio: no audio file (.mp3/.ogg/.wav) was referenced or found in the selected folder.");
        }
        String bgName = parsed.stream().map(d -> d.background).filter(Objects::nonNull).findFirst().orElse(null);
        Path image = findFile(entries, bgName, IMAGE_EXT);
        if (bgName != null && image == null) warnings.add("Missing background image: couldn't find \"" + bgName + "\".");

        PcmBuffer pcm;
        try { pcm = AudioDecoder.decode(audio); }
        catch (IOException e) { return ImportResult.fail("Couldn't read the audio file \"" + audio.getFileName() + "\": " + e.getMessage()); }
        double duration = pcm.duration();

        OsuParser.Parsed first = parsed.get(0);
        String candidateId = generateSongId(first.artist, first.title, null);
        Resolution res = resolveDuplicate(candidateId, first.artist, first.title);
        if (!res.proceed) return res.result;
        String songId = res.songId;

        SongRecord rec = new SongRecord();
        rec.id = songId;
        rec.title = first.title;
        rec.artist = first.artist;
        rec.creator = first.creator;
        rec.source = first.source;
        rec.tags = first.tags;
        rec.importedAt = System.currentTimeMillis();
        rec.previewStart = previewStartFromOsuTime(first.previewTimeMs);
        rec.audioFile = "audio" + extension(audio);
        rec.audioMimeType = guessMime(audio.getFileName().toString());
        rec.coverFile = image != null ? "cover" + extension(image) : null;
        rec.autoMapped = false;

        Map<String, ChartData> charts = new LinkedHashMap<>();
        Set<String> usedSlugs = new HashSet<>();
        for (OsuParser.Parsed d : parsed) {
            String slug = slug(d.version);
            String unique = slug;
            for (int n = 2; !usedSlugs.add(unique); n++) unique = slug + "-" + n;
            double length = Math.max(duration, d.lastNoteEndTime + 1);
            String versionId = songId + "::" + unique;

            SongRecord.DifficultyRecord dr = new SongRecord.DifficultyRecord();
            dr.id = versionId;
            dr.version = d.version;
            dr.bpm = d.bpm;
            dr.length = length;
            dr.noteCount = d.noteCount();
            dr.chartFile = "chart-" + unique + ".json";
            rec.difficulties.add(dr);

            ChartData cd = new ChartData();
            cd.id = versionId;
            cd.title = rec.title;
            cd.artist = rec.artist;
            cd.difficulty = d.version;
            cd.bpm = d.bpm;
            cd.offset = 0;
            cd.length = length;
            cd.notes = d.notes;
            charts.put(dr.chartFile, cd);
        }

        try { storage.putSong(rec, audio, image, charts); }
        catch (IOException | RuntimeException e) { return ImportResult.fail("Failed to save imported beatmap: " + e.getMessage()); }

        ImportResult ok = new ImportResult();
        ok.ok = true;
        ok.song = rec;
        ok.warnings = warnings;
        return ok;
    }

    // ------------------------------------------------------------------ raw audio (auto-map)
    public ImportResult importFromAudioFile(Path file) {
        String name = file == null ? "" : file.getFileName().toString();
        if (file == null || !isRawAudioFile(name)) return ImportResult.fail("Auto-mapping needs a raw .mp3, .wav, or .ogg file.");

        PcmBuffer pcm;
        try { pcm = AudioDecoder.decode(file); }
        catch (IOException e) { return ImportResult.fail("Couldn't read this audio file: " + e.getMessage()); }

        long size = 0;
        try { size = Files.size(file); } catch (IOException ignored) { }
        // placeholder chart at Normal; the real per-difficulty chart is regenerated at play time
        OsuParser.Result r = AutoMapper.generate(pcm, name, size, "normal", null);
        if (!r.ok) return ImportResult.fail(r.message);
        OsuParser.Parsed d = r.data;

        String candidateId = generateSongId(d.artist, d.title, null);
        Resolution res = resolveDuplicate(candidateId, d.artist, d.title);
        if (!res.proceed) return res.result;
        String songId = res.songId;

        double length = Math.max(pcm.duration(), d.lastNoteEndTime + 1);
        String slug = slug(d.version);
        String versionId = songId + "::" + slug;

        SongRecord rec = new SongRecord();
        rec.id = songId;
        rec.title = d.title;
        rec.artist = d.artist;
        rec.creator = d.creator;
        rec.source = d.source;
        rec.tags = d.tags;
        rec.importedAt = System.currentTimeMillis();
        rec.autoMapped = true;
        rec.audioFile = "audio" + extension(file);
        rec.audioMimeType = guessMime(name);
        SongRecord.DifficultyRecord dr = new SongRecord.DifficultyRecord();
        dr.id = versionId;
        dr.version = d.version;
        dr.bpm = d.bpm;
        dr.length = length;
        dr.noteCount = d.noteCount();
        dr.chartFile = "chart-" + slug + ".json";
        rec.difficulties.add(dr);

        ChartData cd = new ChartData();
        cd.id = versionId;
        cd.title = rec.title;
        cd.artist = rec.artist;
        cd.difficulty = d.version;
        cd.bpm = d.bpm;
        cd.length = length;
        cd.notes = d.notes;

        try { storage.putSong(rec, file, null, Map.of(dr.chartFile, cd)); }
        catch (IOException | RuntimeException e) { return ImportResult.fail("Failed to save auto-mapped beatmap: " + e.getMessage()); }

        ImportResult ok = new ImportResult();
        ok.ok = true;
        ok.song = rec;
        return ok;
    }

    // ------------------------------------------------------------------ helpers
    private record Resolution(boolean proceed, String songId, ImportResult result) {}

    private Resolution resolveDuplicate(String id, String artist, String title) {
        SongRecord existing = storage.findDuplicate(id, artist, title);
        if (existing == null) return new Resolution(true, id, null);
        boolean overwrite = confirmOverwrite.test("\"" + title + "\" by " + artist
                + " is already in your library. Overwrite the existing copy with this import?");
        if (!overwrite) {
            ImportResult r = new ImportResult();
            r.cancelled = true;
            r.duplicate = true;
            r.existingSong = existing;
            return new Resolution(false, null, r);
        }
        // keep the existing id so best scores/favorites carry over; putSong swaps the folder atomically
        return new Resolution(true, existing.id, null);
    }

    static Path findFile(List<Path> entries, String filename, List<String> exts) {
        if (filename != null && !filename.isBlank()) {
            String target = filename.trim().toLowerCase();
            for (Path p : entries) if (p.getFileName().toString().toLowerCase().equals(target)) return p;
        }
        for (Path p : entries) {
            String n = p.getFileName().toString().toLowerCase();
            if (exts.stream().anyMatch(n::endsWith)) return p;
        }
        return null;
    }

    private static String extension(Path p) {
        String n = p.getFileName().toString();
        int i = n.lastIndexOf('.');
        return i >= 0 ? n.substring(i).toLowerCase() : "";
    }

    static String guessMime(String filename) {
        String ext = filename.contains(".") ? filename.substring(filename.lastIndexOf('.') + 1).toLowerCase() : "";
        return switch (ext) { case "mp3" -> "audio/mpeg"; case "ogg" -> "audio/ogg"; case "wav" -> "audio/wav"; default -> "application/octet-stream"; };
    }

    static Double previewStartFromOsuTime(Integer ms) { return ms != null && ms >= 0 ? ms / 1000.0 : null; }

    static String slug(String s) {
        String r = String.valueOf(s).toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return r.isEmpty() ? "difficulty" : r;
    }

    /** Deterministic readable id, e.g. imported:yoasobi_gunjou. Prefix "imported:" marks imported songs. */
    public static String generateSongId(String artist, String title, String version) {
        List<String> parts = new ArrayList<>();
        for (String s : new String[]{artist, title, version}) if (s != null && !s.trim().isEmpty()) parts.add(slug(s));
        if (parts.isEmpty()) return "imported:" + UUID.randomUUID();
        return "imported:" + String.join("_", parts);
    }
}
