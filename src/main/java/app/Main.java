package app;

import javax.swing.*;
import java.awt.GraphicsEnvironment;

/** Entry point. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("PULSE // Rhythm needs a display (no graphical environment was found).");
            System.exit(2);
        }
        for (String a : args) if (a.equals("--windowed") || a.equals("-w")) System.setProperty("pulse.windowed", "true");
        System.setProperty("sun.java2d.opengl", System.getProperty("sun.java2d.opengl", "false"));
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> { System.err.println("[uncaught in " + t.getName() + "] " + e); e.printStackTrace(); });
        SwingUtilities.invokeLater(() -> {
            try {
                new Application().start();
            } catch (Throwable t) {
                t.printStackTrace();
                JOptionPane.showMessageDialog(null, "PULSE // Rhythm could not start:\n" + t, "Startup error", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
