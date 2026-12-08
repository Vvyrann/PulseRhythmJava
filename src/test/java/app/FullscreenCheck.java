package app;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;

/** Manual harness (not JUnit): fullscreen startup, F11 round trips, and gameplay continuity. Run under Xvfb. NOT a Windows test. */
public final class FullscreenCheck {
    static Application app;
    static int fails;
    static void check(String what, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) fails++; }
    static void ui(Runnable r) throws Exception { SwingUtilities.invokeAndWait(r); }

    static void f11() throws Exception {
        ui(() -> {
            Component target = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            if (target == null) target = app.frame();
            long t = System.currentTimeMillis();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().dispatchEvent(new KeyEvent(target, KeyEvent.KEY_PRESSED, t, 0, KeyEvent.VK_F11, KeyEvent.CHAR_UNDEFINED));
            KeyboardFocusManager.getCurrentKeyboardFocusManager().dispatchEvent(new KeyEvent(target, KeyEvent.KEY_RELEASED, t + 10, 0, KeyEvent.VK_F11, KeyEvent.CHAR_UNDEFINED));
        });
        Thread.sleep(1500);
    }

    public static void main(String[] a) throws Exception {
        System.setProperty("pulse.data", "/tmp/claude-0/fsdata");
        GraphicsDevice dev = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        Rectangle scr = dev.getDefaultConfiguration().getBounds();
        System.out.println("screen " + scr + " fullScreenSupported=" + dev.isFullScreenSupported());
        ui(() -> { try { app = new Application(); app.start(); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(1500);
        check("starts fullscreen", app.isFullscreen());
        check("frame undecorated", app.frame().isUndecorated());
        check("device full-screen window is the frame", dev.getFullScreenWindow() == app.frame());
        check("frame covers screen " + app.frame().getBounds(), app.frame().getBounds().equals(scr));

        f11();
        Rectangle w = app.frame().getBounds();
        check("F11 leaves fullscreen", !app.isFullscreen() && !app.frame().isUndecorated() && dev.getFullScreenWindow() == null);
        check("windowed bounds sane " + w, w.width >= 1000 && w.height >= 640 && w.width < scr.width + 1);

        // move/resize, then round trip must restore exactly that
        ui(() -> app.frame().setBounds(130, 90, 1111, 701));
        Thread.sleep(500);
        Rectangle before = app.frame().getBounds();
        f11(); check("F11 enters fullscreen again", app.isFullscreen() && app.frame().getBounds().equals(scr));
        f11();
        Rectangle after = app.frame().getBounds();
        check("windowed size/position restored " + before + " -> " + after, before.getSize().equals(after.getSize()) && before.getLocation().equals(after.getLocation()));

        // gameplay continuity across switches
        models.SongGroup g = app.library.getGroups().get(0);
        ui(() -> app.play(new Application.PlayRequest(g, g.difficulties.get(0), "normal", new game.Mods(), false)));
        Thread.sleep(5500);
        double t0 = app.game.snapshot() == null ? -1 : app.game.snapshot().songTime;
        f11(); Thread.sleep(500);
        double t1 = app.game.snapshot().songTime;
        f11(); Thread.sleep(500);
        double t2 = app.game.snapshot().songTime;
        System.out.printf("songTime %.2f -> %.2f -> %.2f state=%s%n", t0, t1, t2, app.game.state());
        check("song keeps playing across F11 (not auto-paused)", t1 > t0 && t2 > t1 && app.game.state() == game.Game.State.PLAYING);
        check("gameplay panel sized to window", app.frame().getContentPane().getWidth() == app.frame().getWidth() - app.frame().getInsets().left - app.frame().getInsets().right);
        ui(() -> app.setFullscreen(true));
        Thread.sleep(1200);
        check("settings API enters fullscreen", app.isFullscreen());
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        app.quit();
    }
}
