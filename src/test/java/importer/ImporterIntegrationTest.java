package importer;

import audio.PcmBuffer;
import game.Beatmap;
import game.BeatmapLoader;
import models.SongGroup;
import models.SongRecord;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import storage.ImportedSongStorage;
import storage.SongLibrary;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class ImporterIntegrationTest {
    private Path tmp, data, src;
    private ImportedSongStorage storage;
    private SongLibrary library;
    private boolean overwriteAnswer;
    private final List<String> prompts = new ArrayList<>();
    private BeatmapImporter importer;

    @Before public void setUp() throws Exception {
        tmp = Files.createTempDirectory("pulse-imp");
        data = tmp.resolve("data");
        src = Files.createDirectory(tmp.resolve("mapset"));
        storage = new ImportedSongStorage(data);
        library = new SongLibrary(new BeatmapLoader(), storage, bm -> new PcmBuffer(new short[2 * 44100]));
        importer = new BeatmapImporter(storage, msg -> { prompts.add(msg); return overwriteAnswer; });
    }

    static void writeWav(Path out, PcmBuffer pcm) throws Exception {
        byte[] b = new byte[pcm.data.length * 2];
        for (int i = 0; i < pcm.data.length; i++) { b[2 * i] = (byte) pcm.data[i]; b[2 * i + 1] = (byte) (pcm.data[i] >> 8); }
        AudioFormat f = new AudioFormat(44100, 16, 2, true, false);
        try (AudioInputStream ais = new AudioInputStream(new ByteArrayInputStream(b), f, pcm.frames())) {
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, out.toFile());
        }
    }

    static String osu(String version, String title) {
        return "osu file format v14\n[General]\nAudioFilename: song.wav\nPreviewTime: 4000\nMode: 3\n[Metadata]\nTitle:" + title
            + "\nArtist:Test Artist\nCreator:Tester\nVersion:" + version + "\n[Difficulty]\nCircleSize:4\n[Events]\n0,0,\"bg.png\",0,0\n"
            + "[TimingPoints]\n0,500,4,2,0,60,1,0\n[HitObjects]\n64,192,1000,1,0,0:0:0:0:\n192,192,1500,1,0,0:0:0:0:\n320,192,2000,128,0,2600:0:0:0:0:\n448,192,3000,1,0,0:0:0:0:\n";
    }

    private void makeMapset(String title) throws Exception {
        Files.writeString(src.resolve("hard.osu"), osu("Hard", title));
        Files.writeString(src.resolve("easy.osu"), osu("Easy", title));
        writeWav(src.resolve("song.wav"), AutoMapperTest.kickTrack(6, 0.5));
        Files.write(src.resolve("bg.png"), new byte[]{(byte) 0x89, 'P', 'N', 'G'});
    }

    private static String hashDir(Path d) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        try (var s = Files.list(d)) {
            for (Path p : (Iterable<Path>) s.sorted()::iterator) { md.update(p.getFileName().toString().getBytes()); md.update(Files.readAllBytes(p)); }
        }
        return java.util.HexFormat.of().formatHex(md.digest());
    }

    @After public void tearDown() { }

    @Test public void importsMapsetWithoutTouchingOriginalsAndPlaysIt() throws Exception {
        makeMapset("My Song");
        String before = hashDir(src);
        BeatmapImporter.ImportResult r = importer.importFromFolder(src);
        assertTrue(r.message, r.ok);
        assertEquals(before, hashDir(src));                                  // originals untouched
        assertEquals("imported:test-artist_my-song", r.song.id);
        assertEquals(2, r.song.difficulties.size());
        assertFalse(r.song.autoMapped);
        assertEquals(Double.valueOf(4.0), r.song.previewStart);
        assertNotNull(r.song.coverFile);

        List<SongGroup> groups = library.getGroups();
        SongGroup g = groups.stream().filter(x -> x.imported).findFirst().orElseThrow();
        assertEquals("My Song", g.title);
        assertNotNull(g.coverPath);
        assertEquals(2, g.difficulties.size());
        assertFalse(library.allowsDifficultySelect(g.difficulties.get(0).id()));

        Beatmap bm = library.resolvePlayable(g.difficulties.get(0).id(), "hard");
        assertTrue(bm.imported);
        assertNotNull(bm.audio);
        assertFalse("hand-charted imports never take modifiers", bm.allowsDifficultyModifiers);
        assertEquals(4, bm.noteCount());
        assertTrue(bm.length >= 6);
    }

    @Test public void duplicateImportPromptsAndHonoursAnswer() throws Exception {
        makeMapset("Dupe");
        assertTrue(importer.importFromFolder(src).ok);
        overwriteAnswer = false;
        BeatmapImporter.ImportResult declined = importer.importFromFolder(src);
        assertTrue(declined.cancelled && declined.duplicate);
        assertEquals(1, prompts.size());
        assertTrue(prompts.get(0).contains("already in your library"));
        assertEquals(1, storage.getAllSongs().size());

        overwriteAnswer = true;
        BeatmapImporter.ImportResult accepted = importer.importFromFolder(src);
        assertTrue(accepted.message, accepted.ok);
        assertEquals(1, storage.getAllSongs().size());
    }

    @Test public void missingAudioAndWrongModeAreFriendlyErrors() throws Exception {
        Files.writeString(src.resolve("a.osu"), osu("Hard", "NoAudio"));
        BeatmapImporter.ImportResult r = importer.importFromFolder(src);
        assertFalse(r.ok);
        assertTrue(r.message, r.message.startsWith("Missing audio"));
        assertEquals(0, storage.getAllSongs().size());

        Path other = Files.createDirectory(tmp.resolve("std"));
        Files.writeString(other.resolve("a.osu"), osu("x", "t").replace("Mode: 3", "Mode: 0"));
        BeatmapImporter.ImportResult r2 = importer.importFromFolder(other);
        assertFalse(r2.ok);
        assertTrue(r2.message.contains("osu!mania"));
    }

    @Test public void emptyFolderAndCorruptAudio() throws Exception {
        assertEquals("That folder appears to be empty.", importer.importFromFolder(src).message);
        Files.writeString(src.resolve("a.osu"), osu("Hard", "Corrupt"));
        Files.writeString(src.resolve("song.wav"), "this is not audio");
        BeatmapImporter.ImportResult r = importer.importFromFolder(src);
        assertFalse(r.ok);
        assertTrue(r.message, r.message.contains("Couldn't read the audio"));
        assertEquals("failed import leaves nothing behind", 0, storage.getAllSongs().size());
    }

    @Test public void importSongAutoMapsAndRegeneratesPerDifficultyDeterministically() throws Exception {
        Path wav = tmp.resolve("Cool_Track.wav");
        writeWav(wav, AutoMapperTest.kickTrack(20, 0.4));
        BeatmapImporter.ImportResult r = importer.importFromAudioFile(wav);
        assertTrue(r.message, r.ok);
        assertTrue(r.song.autoMapped);
        assertEquals("Cool Track", r.song.title);
        String chartId = r.song.difficulties.get(0).id;
        assertTrue(library.allowsDifficultySelect(chartId));

        Beatmap a = library.resolvePlayable(chartId, "hard");
        Beatmap b = library.resolvePlayable(chartId, "hard");
        assertTrue(a.allowsDifficultyModifiers);
        assertEquals(a.noteCount(), b.noteCount());
        for (int i = 0; i < a.noteCount(); i++) {
            assertEquals(a.notes.get(i).time, b.notes.get(i).time, 0);
            assertEquals(a.notes.get(i).lane, b.notes.get(i).lane);
        }
        Beatmap easy = library.resolvePlayable(chartId, "easy");
        assertTrue(easy.noteCount() > 0);
    }

    @Test public void nonAudioFileRejectedForImportSong() throws Exception {
        Path txt = tmp.resolve("notes.txt");
        Files.writeString(txt, "hi");
        assertFalse(importer.importFromAudioFile(txt).ok);
    }

    @Test public void corruptSongJsonIsSkippedWithWarningAndRemovalWorks() throws Exception {
        makeMapset("Good");
        assertTrue(importer.importFromFolder(src).ok);
        Path bad = Files.createDirectories(data.resolve("songs").resolve("broken-1234abcd"));
        Files.writeString(bad.resolve("song.json"), "{ not json");
        assertEquals(1, storage.getAllSongs().size());
        assertFalse(storage.takeWarnings().isEmpty());

        library.removeImportedSong("imported:test-artist_good");
        assertEquals(0, storage.getAllSongs().size());
    }

    @Test public void builtInSongsListedWithCoversAndSearchWorks() throws Exception {
        List<SongGroup> groups = library.getGroups();
        assertEquals(3, groups.size());
        assertEquals("Circuit Overdrive", groups.get(0).title);                  // alphabetical
        assertNotNull(getClass().getResource(groups.get(0).coverResource));
        assertEquals(1, SongLibrary.filterGroups(groups, "NEON").size());
        assertEquals(1, SongLibrary.filterGroups(groups, "null vector").size()); // artist
        assertEquals(3, SongLibrary.filterGroups(groups, "  ").size());
        double[] density = library.getNoteDensity(groups.get(0), 32);
        assertNotNull(density);
        assertEquals(32, density.length);
    }
}
