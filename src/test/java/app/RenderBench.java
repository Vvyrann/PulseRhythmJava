package app;

import game.*;
import ui.GameRenderer;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/** Manual benchmark: cost of one gameplay frame (offscreen, same Graphics2D path as the panel). */
public final class RenderBench {
    public static void main(String[] a) throws Exception {
        System.setProperty("pulse.data", java.nio.file.Files.createTempDirectory("bench").toString());
        Application[] app = new Application[1];
        SwingUtilities.invokeAndWait(() -> { try { app[0] = new Application(); app[0].start(); } catch (Exception e) { throw new RuntimeException(e); } });
        var g0 = app[0].library.getGroups().stream().filter(x -> x.title.equals(a.length > 0 ? a[0] : "Voltage Requiem")).findFirst().orElseThrow();
        SwingUtilities.invokeAndWait(() -> app[0].play(new Application.PlayRequest(g0, g0.difficulties.get(0), "hard", new Mods(), false)));
        Thread.sleep(5500);
        GameRenderer r = new GameRenderer();
        int W = 1280, H = 760;
        app[0].game.resizeCamera(W, H);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Thread main = Thread.currentThread();
        java.util.Map<String,Integer> hot = new java.util.concurrent.ConcurrentHashMap<>();
        Thread sampler = new Thread(() -> { try { while (true) { Thread.sleep(2);
            StackTraceElement[] st = main.getStackTrace();
            for (StackTraceElement e : st) if (e.getClassName().startsWith("ui.")) { hot.merge(e.getClassName()+"."+e.getMethodName()+":"+e.getLineNumber(), 1, Integer::sum); break; } } } catch (InterruptedException ex) {} });
        sampler.setDaemon(true); sampler.start();
        for (int round = 0; round < 2; round++) {
            long t0 = System.nanoTime(); int n = 0; double worst = 0;
            while (System.nanoTime() - t0 < 1_500_000_000L) {
                var snap = app[0].game.snapshot(); if (snap == null) break;
                long s = System.nanoTime();
                Graphics2D g = img.createGraphics();
                r.render(g, snap, W, H);
                g.dispose();
                worst = Math.max(worst, (System.nanoTime() - s) / 1e6);
                n++;
            }
            System.out.printf("round %d: %.2f ms/frame avg (%.0f fps), worst %.1f ms, notes=%d%n", round, 1500.0 / Math.max(n,1), n / 1.5, worst, app[0].game.snapshot().notes.size());
        }
        hot.entrySet().stream().sorted((x,y)->y.getValue()-x.getValue()).limit(14).forEach(e -> System.out.println(e.getValue()+"  "+e.getKey()));
        app[0].quit();
    }
}
