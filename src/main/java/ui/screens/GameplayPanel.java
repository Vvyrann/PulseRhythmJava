package ui.screens;

import app.Application;
import game.RenderSnapshot;
import ui.GameRenderer;
import ui.Theme;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

/** The gameplay surface: paints the game's immutable snapshot with Graphics2D. Owns no game state. */
public final class GameplayPanel extends JPanel implements Screen {
    private final Application app;
    private final GameRenderer renderer = new GameRenderer();
    private volatile String countdown;
    private volatile long countdownNano;
    private volatile boolean countdownGo;
    private volatile boolean showFps = Boolean.getBoolean("pulse.fps");
    private final long[] paintStamps = new long[120];     // ring of recent paint timestamps (EDT only)
    private int paintIdx;
    private double lastPaintMs, worstPaintMs;

    public GameplayPanel(Application app) {
        this.app = app;
        setOpaque(true);
        setBackground(Theme.BG_VOID);
        setDoubleBuffered(true);
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { app.game.resizeCamera(getWidth(), getHeight()); }
        });
        app.input.attachMouse(this, x -> app.game.camera.laneAtScreenX(x));
    }

    public void toggleFps() { showFps = !showFps; }

    public GameRenderer renderer() { return renderer; }

    public void showCountdown(String label, boolean go) { countdown = label; countdownGo = go; countdownNano = System.nanoTime(); }
    public void clearCountdown() { countdown = null; }

    @Override public void onShow() {
        app.game.resizeCamera(getWidth(), getHeight());
        requestFocusInWindow();
    }

    @Override protected void paintComponent(Graphics g0) {
        long t0 = System.nanoTime();
        Graphics2D g = (Graphics2D) g0.create();
        RenderSnapshot snap = app.game.snapshot();
        if (snap != null) renderer.render(g, snap, getWidth(), getHeight());
        else renderer.drawBackground(g, 0, getWidth(), getHeight());
        paintCountdown(g);
        long t1 = System.nanoTime();
        lastPaintMs = (t1 - t0) / 1e6;
        paintStamps[paintIdx++ % paintStamps.length] = t1;
        if (showFps) paintFps(g, t1);
        g.dispose();
        Toolkit.getDefaultToolkit().sync();
    }

    /** F3 overlay: real on-screen frame rate (EDT paints per second over the last ~120 frames) and paint cost. */
    private void paintFps(Graphics2D g, long now) {
        int n = Math.min(paintIdx, paintStamps.length);
        double fps = 0;
        if (n > 2) {
            long oldest = paintStamps[(paintIdx - n) % paintStamps.length];
            fps = (n - 1) * 1e9 / Math.max(1, now - oldest);
        }
        worstPaintMs = Math.max(lastPaintMs, worstPaintMs * 0.98);
        String text = String.format("%.0f fps   paint %.1f ms   worst %.1f ms", fps, lastPaintMs, worstPaintMs);
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 13));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(getWidth() / 2 - 150, 4, 300, 22, 8, 8);
        g.setColor(fps >= 55 ? Theme.GREEN : fps >= 30 ? Theme.ORANGE : Theme.DANGER);
        g.drawString(text, getWidth() / 2 - 142, 20);
    }

    private void paintCountdown(Graphics2D g) {
        String text = countdown;
        if (text == null) return;
        double age = (System.nanoTime() - countdownNano) / 1e9;
        if (age > 1.0) return;
        Theme.aa(g);
        double a = Math.max(0, 1 - age / 1.0), scale = countdownGo ? 1 + age * 0.35 : 1.25 - age * 0.25;
        float size = (float) (Math.min(getHeight() * 0.22, 180) * scale * (app.settings.reducedMotion ? 1 : 1));
        g.setFont(Theme.display(size));
        FontMetrics fm = g.getFontMetrics();
        Color c = countdownGo ? Theme.GREEN : Theme.CYAN;
        g.setComposite(AlphaComposite.SrcOver.derive((float) a));
        Theme.glowText(g, text, (getWidth() - fm.stringWidth(text)) / 2f, getHeight() * 0.42f + fm.getAscent() / 2f, Theme.TEXT1,
                Theme.alpha(c, 0.7), 14);
    }
}
