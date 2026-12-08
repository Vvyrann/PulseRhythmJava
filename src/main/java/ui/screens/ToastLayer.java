package ui.screens;

import ui.Theme;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/** Transient notifications stacked in the top-right corner. Never intercepts the mouse. */
public final class ToastLayer extends JComponent {
    public enum Kind { INFO, SUCCESS, ERROR, ACHIEVEMENT }

    private static final class Toast {
        final String title, text; final Kind kind; final long born = System.nanoTime(); final double life;
        Toast(String title, String text, Kind kind, double life) { this.title = title; this.text = text; this.kind = kind; this.life = life; }
    }

    private final List<Toast> toasts = new ArrayList<>();
    private final Timer timer = new Timer(33, e -> tick());

    public ToastLayer() { setOpaque(false); }

    @Override public boolean contains(int x, int y) { return false; }

    public void add(String title, String text, Kind kind) {
        double life = kind == Kind.ERROR ? 7 : kind == Kind.ACHIEVEMENT ? 5.5 : 4;
        toasts.add(new Toast(title, text, kind, life));
        while (toasts.size() > 5) toasts.remove(0);
        if (!timer.isRunning()) timer.start();
        repaint();
    }

    private void tick() {
        long now = System.nanoTime();
        toasts.removeIf(t -> (now - t.born) / 1e9 > t.life);
        if (toasts.isEmpty()) timer.stop();
        repaint();
    }

    @Override protected void paintComponent(Graphics g0) {
        if (toasts.isEmpty()) return;
        Graphics2D g = (Graphics2D) g0.create();
        Theme.aa(g);
        int w = Math.min(380, getWidth() - 32), x = getWidth() - w - 16, y = 16;
        long now = System.nanoTime();
        for (Toast t : toasts) {
            double age = (now - t.born) / 1e9;
            double a = Math.min(1, Math.min(age / 0.2, (t.life - age) / 0.4));
            if (a <= 0) continue;
            Color accent = switch (t.kind) { case ERROR -> Theme.DANGER; case SUCCESS -> Theme.GREEN; case ACHIEVEMENT -> Theme.GOLD; default -> Theme.CYAN; };
            g.setFont(Theme.bodyPlain(14));
            java.util.List<String> lines = wrap(t.text, g.getFontMetrics(), w - 32);
            int h = 18 + (t.title == null ? 0 : 22) + lines.size() * 18 + 10;
            int slide = (int) ((1 - Math.min(1, age / 0.2)) * 40);
            Shape s = Theme.round(x + slide, y, w, h, 12);
            g.setComposite(AlphaComposite.SrcOver.derive((float) a));
            g.setColor(new Color(14, 9, 28, 238)); g.fill(s);
            g.setColor(Theme.alpha(accent, 0.85)); g.setStroke(new BasicStroke(1.5f)); g.draw(s);
            g.fillRoundRect(x + slide + 1, y + 8, 3, h - 16, 3, 3);
            int ty = y + 12;
            if (t.title != null) {
                g.setFont(Theme.body(15)); g.setColor(accent);
                ty += g.getFontMetrics().getAscent();
                g.drawString(t.title, x + slide + 16, ty); ty += 8;
            }
            g.setFont(Theme.bodyPlain(14)); g.setColor(Theme.TEXT1);
            FontMetrics fm = g.getFontMetrics();
            for (String ln : lines) { ty += fm.getAscent() + (ln == lines.get(0) && t.title == null ? 0 : 0); g.drawString(ln, x + slide + 16, ty); ty += 4; }
            y += h + 8;
        }
        g.dispose();
    }

    static List<String> wrap(String text, FontMetrics fm, int width) {
        List<String> out = new ArrayList<>();
        for (String para : String.valueOf(text).split("\n")) {
            StringBuilder cur = new StringBuilder();
            for (String word : para.split(" ")) {
                String trial = cur.length() == 0 ? word : cur + " " + word;
                if (fm.stringWidth(trial) > width && cur.length() > 0) { out.add(cur.toString()); cur = new StringBuilder(word); }
                else cur = new StringBuilder(trial);
            }
            out.add(cur.toString());
        }
        return out;
    }
}
