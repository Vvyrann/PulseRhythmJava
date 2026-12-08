package app;

import game.*;
import models.ChartData;
import ui.GameRenderer;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Manual benchmark: frame-time distribution (not just the average) on a synthetic chart that keeps
 * many holds, slides and golden notes on screen at once. Offscreen, same Graphics2D path as the panel.
 */
public final class DenseBench {
    public static Beatmap dense() {
        ChartData c = new ChartData();
        c.id = "dense-stress"; c.title = "Dense stress"; c.artist = "bench"; c.difficulty = "Hard"; c.bpm = 180; c.length = 40;
        for (double t = 3; t < 36; t += 1.2) {           // lanes 1-2: back-to-back holds, always several on screen
            for (int lane = 1; lane <= 2; lane++) {
                ChartData.RawNote h = new ChartData.RawNote(t + lane * 0.05, lane, "hold"); h.duration = 1.0; c.notes.add(h);
            }
        }
        String[] types = {"tap", "slide", "golden", "slide"};
        int i = 0;
        for (double t = 3; t < 36; t += 0.1, i++) {      // lanes 3-4: a note every 0.1 s
            ChartData.RawNote n = new ChartData.RawNote(t, 3 + (i % 2), types[i % 4]);
            if (n.type.equals("slide")) n.direction = (i % 8 < 4) ? "right" : "left";
            c.notes.add(n);
        }
        return new Beatmap(c);
    }

    public static void main(String[] a) throws Exception {
        System.setProperty("pulse.data", java.nio.file.Files.createTempDirectory("dense").toString());
        Application[] app = new Application[1];
        SwingUtilities.invokeAndWait(() -> { try { app[0] = new Application(); app[0].start(); } catch (Exception e) { throw new RuntimeException(e); } });
        double speed = a.length > 0 ? Double.parseDouble(a[0]) : 1.0;
        app[0].settings.setNoteSpeed(speed);
        Beatmap bm = dense();
        Mods m = new Mods(); m.setNoFail(true);
        app[0].audio.prepare(bm);
        app[0].game.loadBeatmap(bm); app[0].game.setMods(m); app[0].game.start("hard");
        int W = 1920, H = 1080;
        app[0].game.resizeCamera(W, H);
        GameRenderer r = new GameRenderer();
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Thread.sleep(6000);
        Thread main = Thread.currentThread();
        java.util.Map<String,Integer> hot = new java.util.concurrent.ConcurrentHashMap<>();
        Thread sampler = new Thread(() -> { try { while (true) { Thread.sleep(2);
            StackTraceElement[] st = main.getStackTrace();
            String top = null;
            for (int k = 0; k < st.length; k++) if (st[k].getClassName().startsWith("ui.")) { top = st[k].getClassName().substring(3)+"."+st[k].getMethodName()+":"+st[k].getLineNumber(); if (st[k].getMethodName().equals("glow") && k+1<st.length) top += " <- "+st[k+1].getMethodName()+":"+st[k+1].getLineNumber(); break; }
            if (top != null) hot.merge(top, 1, Integer::sum); } } catch (InterruptedException ex) {} });
        sampler.setDaemon(true); if (System.getProperty("prof") != null) sampler.start();
        double[] ft = new double[2000]; int n = 0; int maxNotes = 0;
        long end = System.nanoTime() + 14_000_000_000L, next = System.nanoTime();
        long frameNs = 1_000_000_000L / 144;
        while (System.nanoTime() < end && n < ft.length) {
            var snap = app[0].game.snapshot();
            if (snap == null) break;
            long s = System.nanoTime();
            Graphics2D g = img.createGraphics();
            r.render(g, snap, W, H);
            g.dispose();
            ft[n++] = (System.nanoTime() - s) / 1e6;
            maxNotes = Math.max(maxNotes, snap.notes.size());
            next += frameNs;
            long sl = next - System.nanoTime();
            if (sl > 0) Thread.sleep(sl / 1_000_000, (int) (sl % 1_000_000)); else next = System.nanoTime();
        }
        double[] sorted = Arrays.copyOf(ft, n); Arrays.sort(sorted);
        double avg = Arrays.stream(sorted).average().orElse(0);
        int over16 = 0; for (double d : sorted) if (d > 16.6) over16++;
        System.out.printf("%dx%d speed %.1fx  frames=%d  maxNotesInSnapshot=%d%n", W, H, speed, n, maxNotes);
        System.out.printf("frame time ms: avg %.2f  p50 %.2f  p95 %.2f  p99 %.2f  max %.2f   frames>16.6ms: %d (%.1f%%)%n",
                avg, sorted[n / 2], sorted[(int) (n * 0.95)], sorted[(int) (n * 0.99)], sorted[n - 1], over16, 100.0 * over16 / n);
        if (System.getProperty("prof") != null) hot.entrySet().stream().sorted((x,y)->y.getValue()-x.getValue()).limit(14).forEach(e -> System.out.println(e.getValue()+"  "+e.getKey()));
        StringBuilder worst = new StringBuilder(); for (int i = 0; i < n; i++) if (ft[i] > 40) worst.append(String.format("#%d=%.0fms ", i, ft[i])); System.out.println("frames >40ms: " + worst);
        app[0].quit();
    }
}
