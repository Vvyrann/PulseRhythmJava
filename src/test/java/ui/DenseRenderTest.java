package ui;

import audio.AudioEngine;
import audio.AudioManager;
import game.*;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import storage.StorageManager;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** Rendering optimizations (sprites, culling, cached hold geometry) on a chart that keeps many holds/slides on screen. */
public class DenseRenderTest {
    private StorageManager storage;
    private RenderSnapshot base;
    private static final int W = 1280, H = 720;

    @Before public void setUp() throws Exception {
        System.setProperty("java.awt.headless", "true");
        storage = new StorageManager(Files.createTempDirectory("pulse-dense"));
        AudioEngine engine = AudioEngine.offline();
        AudioManager audio = new AudioManager(storage.settings(), engine);
        Game game = new Game(storage.settings(), storage, audio);
        long[] nano = {1_000_000_000L};
        game.setClock(() -> nano[0]);
        Beatmap bm = app.DenseBench.dense();
        game.loadBeatmap(bm);
        Mods m = new Mods(); m.noFail = true;
        game.setMods(m);
        game.resizeCamera(W, H);
        game.start("hard");
        while (audio.songTimeAtNano(nano[0]) < 12.0) {
            engine.advance(1 / 120.0);
            nano[0] += 8_333_333L;
            engine.syncVirtualClock(nano[0]);
            game.tick(nano[0]);
        }
        base = game.snapshot();
        assertNotNull(base);
    }

    @After public void tearDown() { storage.shutdown(); }

    private static RenderSnapshot withNotes(RenderSnapshot s, List<RenderSnapshot.NoteView> notes) {
        return new RenderSnapshot(s.songTime, s.reactionTime, s.laneColors, s.pressGlow, s.pressed, s.laneLabels, notes,
                s.particles, s.texts, s.judgementPulse, s.comboFlash, s.milestone, s.hiddenActive, s.reducedMotion, s.colorblind, s.hud);
    }

    private static BufferedImage draw(GameRenderer r, RenderSnapshot s) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        r.render(g, s, W, H);
        g.dispose();
        return img;
    }

    private static boolean same(BufferedImage a, BufferedImage b) {
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) if (a.getRGB(x, y) != b.getRGB(x, y)) return false;
        return true;
    }

    @Test public void denseSceneHasManyHoldsAndSlidesOnScreen() {
        long holds = base.notes.stream().filter(RenderSnapshot.NoteView::isHold).count();
        long slides = base.notes.stream().filter(n -> n.type() == NoteType.SLIDE).count();
        assertTrue("holds=" + holds, holds >= 3);
        assertTrue("slides=" + slides, slides >= 5);
    }

    @Test public void offscreenNotesAreCulledAndDoNotAffectThePicture() {
        GameRenderer r = new GameRenderer();   // one instance: each renderer seeds its own random nebula
        BufferedImage clean = draw(r, base);
        List<RenderSnapshot.NoteView> extra = new ArrayList<>(base.notes);
        double t = base.songTime, rt = base.reactionTime;
        // far in the future (not yet visible), far in the past, and a hold that ended long ago
        for (int lane = 0; lane < 4; lane++) {
            extra.add(new RenderSnapshot.NoteView(lane, NoteType.TAP, t + rt * 4, t + rt * 4, 0, null, -1, false, false, false, false, false, null, 0));
            extra.add(new RenderSnapshot.NoteView(lane, NoteType.SLIDE, t - rt, t - rt, 0, "right", -1, false, false, false, false, false, null, 0));
            extra.add(new RenderSnapshot.NoteView(lane, NoteType.HOLD, t - rt * 3, t - rt * 2, rt, null, -1, false, false, false, false, false, null, 0));
        }
        assertTrue("culling must make these invisible", same(clean, draw(r, withNotes(base, extra))));
    }

    @Test public void cachedSpritesProduceTheSamePictureAsTheFirstRender() {
        GameRenderer r = new GameRenderer();
        BufferedImage first = draw(r, base);      // builds sprites lazily
        BufferedImage second = draw(r, base);     // pure cache hits
        assertTrue(same(first, second));
    }

    @Test public void drawOrderIsFarToNearRegardlessOfSnapshotOrder() {
        GameRenderer r = new GameRenderer();
        List<RenderSnapshot.NoteView> rev = new ArrayList<>(base.notes);
        java.util.Collections.reverse(rev);
        assertTrue(same(draw(r, base), draw(r, withNotes(base, rev))));
    }

    /** A hold body is a trapezoid because lane edges are linear in y; that is why four corners replace the 30-point path. */
    @Test public void laneEdgesAreLinearInScreenY() {
        Camera cam = new Camera();
        cam.resize(W, H);
        for (int lane = 0; lane < 4; lane++) {
            Camera.Edges a = cam.laneEdges(lane, 0), b = cam.laneEdges(lane, 1);
            for (double d = 0; d <= 1.05; d += 0.05) {
                Camera.Edges e = cam.laneEdges(lane, d);
                double t = (e.y - a.y) / (b.y - a.y);
                assertEquals(a.left + t * (b.left - a.left), e.left, 1e-6);
                assertEquals(a.right + t * (b.right - a.right), e.right, 1e-6);
            }
        }
    }

    @Test public void frameTimesStayConsistentOnTheDenseScene() {
        GameRenderer r = new GameRenderer();
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 60; i++) draw(r, base);                                 // JIT + cache warm-up
        double[] ms = new double[240];
        for (int i = 0; i < ms.length; i++) {
            RenderSnapshot s = withNotes(base, base.notes);
            long t0 = System.nanoTime();
            Graphics2D g = img.createGraphics();
            r.render(g, s, W, H);
            g.dispose();
            ms[i] = (System.nanoTime() - t0) / 1e6;
        }
        Arrays.sort(ms);
        System.out.printf("dense 720p render ms: p50 %.2f p95 %.2f p99 %.2f max %.2f%n", ms[120], ms[228], ms[237], ms[239]);
        // generous bounds (shared CI machines, software rasteriser): a regression to per-frame glow/gradient work blows through these
        assertTrue("p95 " + ms[228], ms[228] < 40);
        assertTrue("p99 " + ms[237], ms[237] < 80);
    }
}
