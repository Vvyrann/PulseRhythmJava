package ui;

import audio.AudioEngine;
import audio.AudioManager;
import game.*;
import org.junit.Test;
import storage.StorageManager;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;

import static org.junit.Assert.*;

/** Renders real game frames headlessly; set -Dpulse.shots=DIR to keep the PNGs for eyeballing. */
public class GameRendererTest {
    @Test public void rendersMidSongFrameWithNotesHudAndParticles() throws Exception {
        System.setProperty("java.awt.headless", "true");
        StorageManager storage = new StorageManager(Files.createTempDirectory("pulse-r"));
        AudioEngine engine = AudioEngine.offline();
        AudioManager audio = new AudioManager(storage.settings(), engine);
        Game game = new Game(storage.settings(), storage, audio);
        long[] nano = {1_000_000_000L};
        game.setClock(() -> nano[0]);
        Beatmap bm = new BeatmapLoader().load("circuit-overdrive");
        game.loadBeatmap(bm);
        Mods m = new Mods(); m.noFail = true;
        game.setMods(m);
        GameRenderer r = new GameRenderer();
        r.resize(1280, 720);
        game.resizeCamera(1280, 720);
        game.start("normal");
        // play perfectly up to ~12s so there's combo, particles and a held note on screen
        java.util.List<Note> notes = bm.notes;
        int idx = 0;
        boolean heldShot = false;
        while (audio.songTimeAtNano(nano[0]) < 12.0) {
            engine.advance(1 / 120.0);
            nano[0] += 8_333_333L;
            engine.syncVirtualClock(nano[0]);
            double now = audio.songTimeAtNano(nano[0]);
            while (idx < notes.size() && notes.get(idx).time <= now) {
                Note n = notes.get(idx++);
                game.submitLane(n.lane, true, nano[0]);
                if (!n.isHold()) game.submitLane(n.lane, false, nano[0] + 1_000_000);
                else holdRelease.add(n);
            }
            holdRelease.removeIf(n -> {
                if (n.endTime() <= now) { game.submitLane(n.lane, false, nano[0]); return true; }
                return false;
            });
            game.tick(nano[0]);
        }
        RenderSnapshot snap = game.snapshot();
        assertNotNull(snap);
        BufferedImage img = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        r.render(g, snap, 1280, 720);
        g.dispose();

        // not a blank/flat image
        java.util.Set<Integer> colors = new java.util.HashSet<>();
        for (int y = 0; y < 720; y += 7) for (int x = 0; x < 1280; x += 7) colors.add(img.getRGB(x, y));
        assertTrue("distinct colours: " + colors.size(), colors.size() > 200);
        String dir = System.getProperty("pulse.shots");
        if (dir != null) { new File(dir).mkdirs(); ImageIO.write(img, "png", new File(dir, "gameplay.png")); }
    }
    private final java.util.List<Note> holdRelease = new java.util.ArrayList<>();
}
