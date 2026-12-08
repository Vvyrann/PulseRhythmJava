package ui;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.Set;

/** Palette + fonts shared by the Swing screens and the Graphics2D renderer (values from style.css). */
public final class Theme {
    private Theme() {}

    public static final Color CYAN = new Color(0x4CF3FF), PINK = new Color(0xFF5FD1), PURPLE = new Color(0xB26BFF),
            GREEN = new Color(0x5CFFA6), GOLD = new Color(0xFFD75E), ORANGE = new Color(0xFF9F5F),
            DANGER = new Color(0xFF4C6D), DANGER2 = new Color(0xFF5F6D);
    public static final Color BG_VOID = new Color(0x05030C), BG_DEEP = new Color(0x0A0716), BG_DEEP2 = new Color(0x1A0F2E);
    public static final Color TEXT1 = new Color(0xF2F0FB);
    public static final Color TEXT2 = new Color(242, 240, 251, 158);
    public static final Color TEXT3 = new Color(242, 240, 251, 107);
    public static final Color TEXT4 = new Color(242, 240, 251, 71);
    public static final Color SURFACE1 = new Color(255, 255, 255, 8), SURFACE2 = new Color(255, 255, 255, 15),
            SURFACE3 = new Color(255, 255, 255, 26);
    public static final Color BORDER1 = new Color(255, 255, 255, 20), BORDER2 = new Color(255, 255, 255, 36),
            BORDER3 = new Color(255, 255, 255, 61);
    public static final Color PANEL = new Color(18, 11, 36, 225);

    private static final Set<String> INSTALLED = Set.copyOf(java.util.Arrays.asList(
            GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));

    /** Orbitron if installed (the original's display face), else the platform sans in bold. */
    public static Font display(float size) { return pick("Orbitron", Font.BOLD, size); }

    /** Rajdhani if installed (the original's body face), else the platform sans. */
    public static Font body(float size) { return pick("Rajdhani", Font.BOLD, size).deriveFont(size); }

    public static Font bodyPlain(float size) { return pick("Rajdhani", Font.PLAIN, size).deriveFont(size); }

    private static Font pick(String family, int style, float size) {
        String f = INSTALLED.contains(family) ? family : Font.SANS_SERIF;
        return new Font(f, style, Math.round(size)).deriveFont(size);
    }

    public static Color alpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.max(0, Math.min(255, Math.round(a * 255))));
    }

    private static final java.util.Map<String, Color> HEX_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    /** Parses "#rrggbb"; results are cached because the renderer asks for the same few colours every frame. */
    public static Color hex(String hex) {
        return HEX_CACHE.computeIfAbsent(hex, k -> {
            String h = k.startsWith("#") ? k.substring(1) : k;
            return new Color(Integer.parseInt(h, 16));
        });
    }

    public static Color shade(Color c, double amt) {
        int d = (int) Math.round(255 * amt);
        return new Color(clamp(c.getRed() + d), clamp(c.getGreen() + d), clamp(c.getBlue() + d), c.getAlpha());
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    public static RoundRectangle2D round(double x, double y, double w, double h, double r) {
        double rr = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        return new RoundRectangle2D.Double(x, y, Math.max(0, w), Math.max(0, h), rr * 2, rr * 2);
    }

    public static void aa(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /** Soft glow: concentric translucent strokes standing in for canvas shadowBlur. */
    public static void glow(Graphics2D g, Shape s, Color c, double radius, boolean fillToo) {
        if (radius <= 0 || c.getAlpha() == 0) return;
        Stroke old = g.getStroke();
        Color oldC = g.getColor();
        int layers = 4;
        for (int i = layers; i >= 1; i--) {
            double w = radius * 2 * i / layers;
            int a = (int) (c.getAlpha() * 0.16 / Math.sqrt(layers - i + 1) + 1);
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.min(255, a)));
            g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
            if (fillToo) g.fill(s);
        }
        g.setStroke(old);
        g.setColor(oldC);
    }

    /** Draws text with an optional glow; (x,y) is the baseline origin. */
    public static void glowText(Graphics2D g, String text, float x, float y, Color fill, Color glowColor, double glowRadius) {
        Font f = g.getFont();
        Shape outline = f.createGlyphVector(g.getFontRenderContext(), text).getOutline(x, y);
        if (glowColor != null) glow(g, outline, glowColor, glowRadius, false);
        g.setColor(fill);
        g.fill(outline);
    }
}
