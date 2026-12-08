package game;

import audio.AudioEngine;
import audio.AudioManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import models.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import storage.StorageManager;

import java.io.InputStreamReader;
import java.nio.file.Files;

import static org.junit.Assert.*;

/**
 * Note scroll speed must match the original web build. The reference numbers in
 * parity/camera-reference.json were produced by running the ORIGINAL Camera.js and the
 * BASE_REACTION_TIME / noteSpeed formula from Game.js under Node.
 */
public class ScrollSpeedParityTest {
    private StorageManager storage;
    private AudioEngine engine;
    private AudioManager audio;
    private Game game;
    private long nano = 1_000_000_000L;

    @Before public void setUp() throws Exception {
        storage = new StorageManager(Files.createTempDirectory("pulse-scroll"));
        engine = AudioEngine.offline();
        audio = new AudioManager(storage.settings(), engine);
        game = new Game(storage.settings(), storage, audio);
        game.setClock(() -> nano);
    }

    @After public void tearDown() { storage.shutdown(); }

    @Test public void reactionTimeAndProjectionMatchTheJavaScriptOriginal() {
        JsonArray ref = JsonParser.parseReader(new InputStreamReader(getClass().getResourceAsStream("/parity/camera-reference.json"))).getAsJsonArray();
        assertTrue(ref.size() > 50);
        Settings settings = storage.settings();
        Camera cam = new Camera();
        for (JsonElement el : ref) {
            JsonObject r = el.getAsJsonObject();
            settings.setNoteSpeed(r.get("speed").getAsDouble());
            assertEquals("reactionTime @" + r.get("speed"), r.get("reaction").getAsDouble(), game.reactionTime(), 1e-12);
            cam.resize(r.get("w").getAsInt(), r.get("h").getAsInt());
            double depth = r.get("delta").getAsDouble() / game.reactionTime();
            assertEquals(r.get("depth").getAsDouble(), depth, 1e-12);
            Camera.Projection p = cam.project(2, depth);
            assertEquals("y @speed " + r.get("speed") + " delta " + r.get("delta"), r.get("y").getAsDouble(), p.y, 1e-6);
            assertEquals("x", r.get("x").getAsDouble(), p.x, 1e-6);
            assertEquals("scale", r.get("scale").getAsDouble(), p.scale, 1e-9);
        }
    }

    @Test public void settingsRangeMatchesTheOriginalSlider() {
        // original index.html: <input type="range" min="0.6" max="10" step="0.05" id="setting-note-speed">
        assertEquals(0.6, Settings.MIN_NOTE_SPEED, 0);
        assertEquals(10, Settings.MAX_NOTE_SPEED, 0);
        assertEquals(0.05, Settings.NOTE_SPEED_STEP, 0);
        storage.settings().setNoteSpeed(10);
        assertEquals(10, storage.settings().noteSpeed, 0);
        assertEquals(0.3, game.reactionTime(), 1e-12);   // 3.0 s / 10x: the original's fastest highway
        storage.settings().setNoteSpeed(99);
        assertEquals(10, storage.settings().noteSpeed, 0);
    }

    /** Note position is a pure function of the audio clock: the frame cadence must not matter. */
    @Test public void notePositionDependsOnElapsedTimeNotFrameCount() throws Exception {
        storage.settings().setNoteSpeed(2.0);
        Beatmap bm = new BeatmapLoader().load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        // 6 simulated seconds at a steady 120 fps ...
        for (int i = 0; i < 720; i++) step(1 / 120.0);
        double steadySong = game.snapshot().songTime;
        double steadyClock = audio.songTimeAtNano(nano);
        // ... then 1.5 s of wildly uneven frames (stalls of 250 ms and bursts of 2 ms)
        double[] pattern = {0.25, 0.002, 0.002, 0.25, 0.002, 0.25, 0.002, 0.002, 0.002, 0.25};
        double elapsed = 0;
        for (double dt : pattern) { step(dt); elapsed += dt; }
        double unevenSong = game.snapshot().songTime;
        double unevenClock = audio.songTimeAtNano(nano);
        assertEquals("snapshot tracks the audio clock (steady)", steadyClock, steadySong, 0.010);
        assertEquals("snapshot tracks the audio clock (uneven)", unevenClock, unevenSong, 0.010);
        assertEquals("song time advanced by elapsed wall time, not by frames", elapsed, unevenSong - steadySong, 0.012);
        // depth of a given note is then identical to what a smooth run would show at that clock time
        double reaction = game.reactionTime();
        for (RenderSnapshot.NoteView n : game.snapshot().notes) {
            double depth = (n.time() - unevenSong) / reaction;
            double expected = (n.time() - unevenClock) / reaction;
            assertEquals(expected, depth, 0.010 / reaction);
        }
    }

    private void step(double dt) {
        engine.advance(dt);
        nano += (long) (dt * 1e9);
        engine.syncVirtualClock(nano);
        game.tick(nano);
    }
}
