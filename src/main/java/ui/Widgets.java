package ui;

import javax.swing.*;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;
import java.awt.event.*;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/** The small custom Swing widget kit that gives ordinary Swing components the PULSE look. */
public final class Widgets {
    private Widgets() {}

    /** Translucent rounded panel (the "glass card" of the original CSS). */
    public static class Glass extends JPanel {
        private final int arc;
        private Color fill = Theme.PANEL, border = Theme.BORDER2;
        public Glass(LayoutManager lm, int arc) { super(lm); this.arc = arc; setOpaque(false); }
        public Glass tint(Color fill, Color border) { this.fill = fill; this.border = border; repaint(); return this; }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.aa(g);
            Shape s = Theme.round(0.5, 0.5, getWidth() - 1, getHeight() - 1, arc);
            g.setColor(fill); g.fill(s);
            g.setColor(border); g.setStroke(new BasicStroke(1f)); g.draw(s);
            g.dispose();
        }
    }

    public static JLabel label(String text, float size, Color color, boolean display) {
        JLabel l = new JLabel(text);
        l.setFont(display ? Theme.display(size) : Theme.body(size));
        l.setForeground(color);
        return l;
    }

    /** Neon push button. `primary` buttons glow cyan/purple, others are glassy. */
    public static class NeonButton extends JComponent {
        private String text;
        private final boolean primary;
        private boolean hover, down;
        private Color accent = Theme.CYAN;
        private float fontSize = 16;
        private final java.util.List<Runnable> actions = new java.util.ArrayList<>();

        public NeonButton(String text, boolean primary) {
            this.text = text; this.primary = primary;
            setOpaque(false); setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; down = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { if (isEnabled()) { down = true; repaint(); } }
                @Override public void mouseReleased(MouseEvent e) {
                    boolean fire = down && hover && isEnabled();
                    down = false; repaint();
                    if (fire) fire();
                }
            });
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE) { fire(); e.consume(); }
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }
        public NeonButton accent(Color c) { accent = c; return this; }
        public NeonButton size(float s) { fontSize = s; revalidate(); return this; }
        public NeonButton onClick(Runnable r) { actions.add(r); return this; }
        public void setText(String t) { text = t; revalidate(); repaint(); }
        public String getText() { return text; }
        private void fire() { for (Runnable r : new java.util.ArrayList<>(actions)) r.run(); }

        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.body(fontSize));
            return new Dimension(fm.stringWidth(text.toUpperCase()) + (int) (fontSize * 2.6), (int) (fontSize * 2.5));
        }
        @Override public Dimension getMinimumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.aa(g);
            int w = getWidth(), h = getHeight();
            Shape s = Theme.round(1, 1, w - 2, h - 2, h / 2.0);
            float a = !isEnabled() ? 0.35f : 1f;
            if (primary) {
                Color c2 = accent == Theme.CYAN ? Theme.PURPLE : Theme.shade(accent, -0.2);
                if (hover && isEnabled()) Theme.glow(g, s, Theme.alpha(accent, 0.7), 9, false);
                g.setPaint(new GradientPaint(0, 0, Theme.alpha(accent, (down ? 0.75 : 0.95) * a), w, h, Theme.alpha(c2, (down ? 0.75 : 0.95) * a)));
                g.fill(s);
                g.setColor(new Color(10, 7, 22, (int) (255 * a)));
            } else {
                g.setColor(hover && isEnabled() ? Theme.SURFACE3 : Theme.SURFACE2);
                g.fill(s);
                g.setColor(hover && isEnabled() ? Theme.alpha(accent, 0.8) : Theme.BORDER2);
                g.setStroke(new BasicStroke(1.2f)); g.draw(s);
                g.setColor(Theme.alpha(Theme.TEXT1, a));
            }
            if (isFocusOwner()) { g.setColor(Theme.alpha(accent, 0.9)); g.setStroke(new BasicStroke(2f)); g.draw(Theme.round(3, 3, w - 6, h - 6, h / 2.0)); }
            g.setFont(Theme.body(fontSize));
            if (primary) g.setColor(new Color(10, 7, 22, (int) (255 * a)));
            else g.setColor(Theme.alpha(Theme.TEXT1, a));
            FontMetrics fm = g.getFontMetrics();
            String t = text.toUpperCase();
            g.drawString(t, (w - fm.stringWidth(t)) / 2f, (h - fm.getHeight()) / 2f + fm.getAscent());
            g.dispose();
        }
    }

    /** A selectable pill (filters, mods, difficulty chips). */
    public static class Pill extends JComponent {
        private String text;
        private boolean selected, hover, locked;
        private Color accent = Theme.CYAN;
        private float fontSize = 13;
        private Runnable onClick;
        public Pill(String text) {
            this.text = text; setOpaque(false); setFocusable(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { if (isEnabled() && onClick != null) onClick.run(); }
            });
        }
        public Pill accent(Color c) { accent = c; return this; }
        public Pill size(float s) { fontSize = s; return this; }
        public Pill onClick(Runnable r) { onClick = r; return this; }
        public void setSelected(boolean b) { selected = b; repaint(); }
        public boolean isSelected() { return selected; }
        public void setLocked(boolean b) { locked = b; repaint(); }
        public void setText(String t) { text = t; revalidate(); repaint(); }
        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.body(fontSize));
            return new Dimension(fm.stringWidth(text) + (int) (fontSize * 1.9), (int) (fontSize * 2.1));
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.aa(g);
            int w = getWidth(), h = getHeight();
            Shape s = Theme.round(1, 1, w - 2, h - 2, h / 2.0);
            if (selected) { g.setColor(Theme.alpha(accent, 0.2)); g.fill(s); g.setColor(accent); }
            else { g.setColor(hover ? Theme.SURFACE3 : Theme.SURFACE1); g.fill(s); g.setColor(hover ? Theme.BORDER3 : Theme.BORDER2); }
            g.setStroke(new BasicStroke(1.2f)); g.draw(s);
            g.setFont(Theme.body(fontSize));
            g.setColor(locked ? Theme.TEXT4 : selected ? Theme.TEXT1 : Theme.TEXT2);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, (w - fm.stringWidth(text)) / 2f, (h - fm.getHeight()) / 2f + fm.getAscent());
            g.dispose();
        }
    }

    /** Horizontal slider with a glowing fill and a live value readout supplied by the caller. */
    public static class NeonSlider extends JComponent {
        private final double min, max, step;
        private double value;
        private final DoubleConsumer onChange;
        private boolean dragging;
        public NeonSlider(double min, double max, double step, double value, DoubleConsumer onChange) {
            this.min = min; this.max = max; this.step = step; this.value = value; this.onChange = onChange;
            setOpaque(false); setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { dragging = true; requestFocusInWindow(); set(e.getX()); }
                @Override public void mouseDragged(MouseEvent e) { if (dragging) set(e.getX()); }
                @Override public void mouseReleased(MouseEvent e) { dragging = false; repaint(); }
            };
            addMouseListener(m); addMouseMotionListener(m);
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    int d = e.getKeyCode() == KeyEvent.VK_RIGHT ? 1 : e.getKeyCode() == KeyEvent.VK_LEFT ? -1 : 0;
                    if (d != 0) { setValue(NeonSlider.this.value + d * NeonSlider.this.step, true); e.consume(); }
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }
        private void set(int x) {
            double t = Math.max(0, Math.min(1, (x - 8) / (double) Math.max(1, getWidth() - 16)));
            setValue(min + t * (max - min), true);
        }
        public void setValue(double v, boolean fire) {
            v = Math.round(v / step) * step;
            v = Math.max(min, Math.min(max, v));
            if (v == value && fire) return;
            value = v; repaint();
            if (fire && onChange != null) onChange.accept(v);
        }
        public double getValue() { return value; }
        @Override public Dimension getPreferredSize() { return new Dimension(220, 28); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.aa(g);
            int w = getWidth(), h = getHeight(), cy = h / 2, tr = 5;
            double t = (value - min) / (max - min);
            int x = 8 + (int) (t * (w - 16));
            g.setColor(Theme.SURFACE3); g.fill(Theme.round(8, cy - 3, w - 16, 6, 6));
            Shape fill = Theme.round(8, cy - 3, Math.max(6, x - 8), 6, 6);
            g.setPaint(new GradientPaint(8, 0, Theme.CYAN, w, 0, Theme.PURPLE)); g.fill(fill);
            java.awt.geom.Ellipse2D thumb = new java.awt.geom.Ellipse2D.Double(x - 8, cy - 8, 16, 16);
            Theme.glow(g, thumb, Theme.alpha(Theme.CYAN, 0.8), isFocusOwner() || dragging ? 9 : 5, false);
            g.setColor(Color.WHITE); g.fill(thumb);
            g.dispose();
        }
    }

    /** On/off switch with a text label to its right. */
    public static class Toggle extends JComponent {
        private boolean on, hover;
        private final String text;
        private final java.util.function.Consumer<Boolean> onChange;
        public Toggle(String text, boolean on, java.util.function.Consumer<Boolean> onChange) {
            this.text = text; this.on = on; this.onChange = onChange;
            setOpaque(false); setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { flip(); }
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_SPACE || e.getKeyCode() == KeyEvent.VK_ENTER) { flip(); e.consume(); }
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }
        private void flip() { on = !on; repaint(); if (onChange != null) onChange.accept(on); }
        public boolean isOn() { return on; }
        public void setOn(boolean b) { on = b; repaint(); }
        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.body(15));
            return new Dimension(56 + fm.stringWidth(text), 28);
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.aa(g);
            int h = getHeight(), cy = h / 2;
            Shape track = Theme.round(1, cy - 10, 40, 20, 20);
            g.setColor(on ? Theme.alpha(Theme.CYAN, 0.35) : Theme.SURFACE3); g.fill(track);
            g.setColor(isFocusOwner() ? Theme.CYAN : on ? Theme.CYAN : Theme.BORDER3); g.setStroke(new BasicStroke(1.2f)); g.draw(track);
            g.setColor(on ? Theme.CYAN : hover ? Theme.TEXT1 : Theme.TEXT3);
            g.fill(new java.awt.geom.Ellipse2D.Double(on ? 23 : 5, cy - 7, 14, 14));
            g.setFont(Theme.body(15)); g.setColor(Theme.TEXT1);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, 52, cy - fm.getHeight() / 2f + fm.getAscent());
            g.dispose();
        }
    }

    /** Rounded dark text field with a placeholder shown while empty. */
    public static class Field extends JTextField {
        private final String placeholder;
        public Field(String placeholder) {
            this.placeholder = placeholder;
            setOpaque(false); setForeground(Theme.TEXT1); setCaretColor(Theme.CYAN);
            setSelectionColor(Theme.alpha(Theme.CYAN, 0.35));
            setFont(Theme.body(16));
            setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 16));
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.aa(g);
            Shape s = Theme.round(0.5, 0.5, getWidth() - 1, getHeight() - 1, getHeight());
            g.setColor(Theme.SURFACE2); g.fill(s);
            g.setColor(isFocusOwner() ? Theme.CYAN : Theme.BORDER2); g.setStroke(new BasicStroke(1.2f)); g.draw(s);
            g.dispose();
            super.paintComponent(g0);
            if (getText().isEmpty()) {
                Graphics2D h = (Graphics2D) g0.create();
                Theme.aa(h);
                h.setFont(getFont()); h.setColor(Theme.TEXT3);
                FontMetrics fm = h.getFontMetrics();
                h.drawString(placeholder, getInsets().left, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                h.dispose();
            }
        }
    }

    public static JScrollPane scroll(Component c) {
        JScrollPane sp = new JScrollPane(c, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setOpaque(false); sp.getViewport().setOpaque(false); sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
        sp.getVerticalScrollBar().setOpaque(false);
        sp.getVerticalScrollBar().setUI(new BasicScrollBarUI() {
            @Override protected void configureScrollBarColors() { thumbColor = Theme.BORDER3; trackColor = new Color(0, 0, 0, 0); }
            @Override protected JButton createDecreaseButton(int o) { return zero(); }
            @Override protected JButton createIncreaseButton(int o) { return zero(); }
            private JButton zero() { JButton b = new JButton(); b.setPreferredSize(new Dimension(0, 0)); return b; }
            @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
                Graphics2D g2 = (Graphics2D) g.create(); Theme.aa(g2);
                g2.setColor(Theme.BORDER3); g2.fill(Theme.round(r.x + 1, r.y + 1, r.width - 2, r.height - 2, 6)); g2.dispose();
            }
            @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {}
        });
        return sp;
    }

    /** Fixed-aspect helper for building rows. */
    public static JPanel row(int hgap, Component... cs) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, hgap, 0));
        p.setOpaque(false);
        for (Component c : cs) p.add(c);
        return p;
    }

    public static String slidersFmt(double v, DoubleFunction<String> f) { return f.apply(v); }
}
