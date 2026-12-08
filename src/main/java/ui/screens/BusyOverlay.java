package ui.screens;

import ui.Theme;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;

/** Modal "working…" veil with a spinner (import progress, song loading). Blocks clicks beneath it. */
public final class BusyOverlay extends JComponent {
    private String message = "";
    private final Timer timer = new Timer(33, e -> repaint());

    public BusyOverlay() {
        setOpaque(false); setVisible(false);
        MouseAdapter swallow = new MouseAdapter() {};
        addMouseListener(swallow); addMouseMotionListener(swallow);
    }

    public void open(String msg) { message = msg; setVisible(true); timer.start(); repaint(); }
    public void close() { timer.stop(); setVisible(false); }
    public void setMessage(String m) { message = m; repaint(); }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        Theme.aa(g);
        g.setColor(new Color(5, 3, 12, 190)); g.fillRect(0, 0, getWidth(), getHeight());
        int cx = getWidth() / 2, cy = getHeight() / 2 - 10;
        double t = System.nanoTime() / 1e9;
        for (int i = 0; i < 12; i++) {
            double a = i / 12.0 * Math.PI * 2, f = ((t * 1.4 - i / 12.0) % 1 + 1) % 1;
            g.setColor(Theme.alpha(Theme.CYAN, 0.15 + 0.85 * (1 - f)));
            g.fill(new java.awt.geom.Ellipse2D.Double(cx + Math.cos(a) * 28 - 4, cy + Math.sin(a) * 28 - 4, 8, 8));
        }
        g.setFont(Theme.body(18)); g.setColor(Theme.TEXT1);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(message, cx - fm.stringWidth(message) / 2, cy + 70);
        g.dispose();
    }
}
