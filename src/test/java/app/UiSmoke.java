package app;

import models.SongGroup;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/** Manual smoke harness (not a JUnit test): drives the real Application under Xvfb and saves screenshots. */
public final class UiSmoke {
    static Application app;
    static String dir = System.getProperty("shots", "/tmp/claude-0/shots");

    static void shot(String name) throws Exception {
        Thread.sleep(600);
        SwingUtilities.invokeAndWait(() -> {
            Container c = app.frame().getContentPane();
            BufferedImage img = new BufferedImage(c.getWidth(), c.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            c.paintAll(g);
            g.dispose();
            try { ImageIO.write(img, "png", new File(dir, name + ".png")); } catch (Exception e) { throw new RuntimeException(e); }
        });
        System.out.println("shot " + name);
    }

    static void ui(Runnable r) throws Exception { SwingUtilities.invokeAndWait(r); }

    public static void main(String[] a) throws Exception {
        System.setProperty("pulse.data", System.getProperty("pulse.data", "/tmp/claude-0/smokedata"));
        SwingUtilities.invokeAndWait(() -> { try { app = new Application(); app.start(); } catch (Exception e) { throw new RuntimeException(e); } });
        shot("01-title");
        ui(() -> app.show(Application.SONGS)); shot("02-songs");
        SongGroup g = app.library.getGroups().get(0);
        ui(() -> app.openDifficulty(g, g.difficulties.get(0))); shot("03-difficulty");
        ui(() -> app.openSettings(() -> app.show(Application.TITLE))); shot("04-settings-audio");
        ui(() -> app.show(Application.STATS)); shot("05-stats");
        ui(() -> app.startCalibration()); shot("06-calibration");
        ui(() -> app.calibration.cancel());
        ui(() -> app.play(new Application.PlayRequest(g, g.difficulties.get(0), "normal", new game.Mods(), false)));
        Thread.sleep(5200);
        shot("07-gameplay");
        System.out.println("state=" + app.game.state() + " audio=" + app.audio.status() + " hw=" + app.audio.hardwareClock());
        ui(() -> app.game.togglePause());
        shot("08-pause");
        app.quit();
    }
}
