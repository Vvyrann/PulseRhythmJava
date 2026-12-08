package UI;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JToggleButton;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.Border;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSliderUI;

/**
 * Centralized Theme class for Rhythm Pulse.
 * Manages colors, fonts, rounded components, hover effects, and music-inspired backgrounds.
 */
public final class Theme {

    // Core Dark Palette
    public static final Color BG_DARK = new Color(11, 14, 26);
    public static final Color BG_SURFACE = new Color(20, 25, 46);
    public static final Color BG_CARD = new Color(27, 34, 61);
    public static final Color BG_CARD_HOVER = new Color(36, 45, 79);
    public static final Color BORDER_SUBTLE = new Color(46, 57, 99);

    // Neon Accents
    public static final Color NEON_PURPLE = new Color(157, 78, 221);
    public static final Color ELECTRIC_BLUE = new Color(58, 134, 255);
    public static final Color CYAN_ACCENT = new Color(0, 245, 212);
    public static final Color NEON_PINK = new Color(255, 46, 147);

    // Semantic / Status Colors
    public static final Color GRADE_S = new Color(255, 209, 102);
    public static final Color GRADE_A = new Color(0, 245, 212);
    public static final Color GRADE_B = new Color(58, 134, 255);
    public static final Color GRADE_C = new Color(157, 78, 221);
    public static final Color GRADE_D = new Color(239, 71, 111);

    public static final Color STATUS_SUCCESS = new Color(6, 214, 160);
    public static final Color STATUS_WARNING = new Color(255, 209, 102);
    public static final Color STATUS_DANGER = new Color(239, 71, 111);

    // Typography Colors
    public static final Color TEXT_PRIMARY = new Color(244, 247, 255);
    public static final Color TEXT_SECONDARY = new Color(165, 178, 212);
    public static final Color TEXT_MUTED = new Color(108, 121, 160);

    // Typography Scale
    public static final Font FONT_HERO = new Font("SansSerif", Font.BOLD, 54);
    public static final Font FONT_TITLE = new Font("SansSerif", Font.BOLD, 28);
    public static final Font FONT_SUBTITLE = new Font("SansSerif", Font.PLAIN, 16);
    public static final Font FONT_SECTION = new Font("SansSerif", Font.BOLD, 16);
    public static final Font FONT_BODY = new Font("SansSerif", Font.PLAIN, 14);
    public static final Font FONT_BODY_BOLD = new Font("SansSerif", Font.BOLD, 14);
    public static final Font FONT_SMALL = new Font("SansSerif", Font.PLAIN, 12);
    public static final Font FONT_BUTTON = new Font("SansSerif", Font.BOLD, 15);
    public static final Font FONT_GRADE = new Font("SansSerif", Font.BOLD, 84);

    // Layout Constants
    public static final int RADIUS_CARD = 16;
    public static final int RADIUS_BUTTON = 12;

    private Theme() {
    }

    public static JLabel createTitleLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FONT_TITLE);
        label.setForeground(TEXT_PRIMARY);
        return label;
    }

    public static JLabel createSubtitleLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FONT_SUBTITLE);
        label.setForeground(TEXT_SECONDARY);
        return label;
    }

    public static JLabel createSectionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FONT_SECTION);
        label.setForeground(CYAN_ACCENT);
        return label;
    }

    public static JLabel createBodyLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FONT_BODY);
        label.setForeground(TEXT_PRIMARY);
        return label;
    }

    public static JLabel createMutedLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FONT_SMALL);
        label.setForeground(TEXT_MUTED);
        return label;
    }

    public static JTextField createStyledTextField(String text) {
        JTextField field = new JTextField(text);
        field.setFont(FONT_BODY);
        field.setForeground(TEXT_PRIMARY);
        field.setCaretColor(CYAN_ACCENT);
        field.setOpaque(true);
        field.setBackground(BG_SURFACE);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        return field;
    }

    public static JPanel createCardPanel() {
        return createRoundedPanel(BG_CARD, BORDER_SUBTLE, RADIUS_CARD);
    }

    public static JPanel createRoundedPanel(final Color backgroundColor, final Color borderColor, final int radius) {
        JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int w = getWidth();
                int h = getHeight();
                RoundRectangle2D rect = new RoundRectangle2D.Float(1, 1, w - 2, h - 2, radius, radius);

                g2.setColor(backgroundColor);
                g2.fill(rect);

                if (borderColor != null) {
                    g2.setColor(borderColor);
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.draw(rect);
                }
                g2.dispose();
            }
        };
        panel.setOpaque(false);
        return panel;
    }

    public static JButton createPrimaryButton(String text) {
        return new NeonButton(text, ELECTRIC_BLUE, NEON_PURPLE, CYAN_ACCENT, TEXT_PRIMARY);
    }

    public static JButton createSecondaryButton(String text) {
        return new NeonButton(text, BG_CARD, BG_CARD_HOVER, ELECTRIC_BLUE, TEXT_PRIMARY);
    }

    public static JButton createDangerButton(String text) {
        return new NeonButton(text, new Color(58, 22, 42), new Color(92, 28, 56), STATUS_DANGER, TEXT_PRIMARY);
    }

    public static JButton createAccentButton(String text, Color accentColor) {
        return new NeonButton(text, BG_SURFACE, BG_CARD_HOVER, accentColor, TEXT_PRIMARY);
    }

    public static void applyHoverEffect(final JButton button, final Color normalBg, final Color hoverBg) {
        button.setBackground(normalBg);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (button.isEnabled()) {
                    button.setBackground(hoverBg);
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                button.setBackground(normalBg);
            }
        });
    }

    public static class NeonButton extends JButton {
        private final Color baseColor;
        private final Color hoverColor;
        private final Color glowColor;
        private boolean hovered = false;
        private boolean pressed = false;

        public NeonButton(String text, Color baseColor, Color hoverColor, Color glowColor, Color textColor) {
            super(text);
            this.baseColor = baseColor;
            this.hoverColor = hoverColor;
            this.glowColor = glowColor;

            setFont(FONT_BUTTON);
            setForeground(textColor);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(10, 22, 10, 22));

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    if (isEnabled()) {
                        hovered = true;
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    pressed = false;
                    repaint();
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    if (isEnabled()) {
                        pressed = true;
                        repaint();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    pressed = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            int inset = 2;

            Color fillStart = isEnabled() ? (hovered ? hoverColor : baseColor) : new Color(30, 34, 52);
            Color fillEnd = isEnabled()
                    ? (pressed ? baseColor.darker() : (hovered ? glowColor.darker() : baseColor))
                    : new Color(25, 29, 45);

            if (hovered && isEnabled()) {
                g2.setColor(new Color(glowColor.getRed(), glowColor.getGreen(), glowColor.getBlue(), 60));
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, RADIUS_BUTTON + 4, RADIUS_BUTTON + 4));
            }

            GradientPaint gradient = new GradientPaint(0, 0, fillStart, w, h, fillEnd);
            g2.setPaint(gradient);
            g2.fill(new RoundRectangle2D.Float(inset, inset, w - inset * 2, h - inset * 2, RADIUS_BUTTON, RADIUS_BUTTON));

            Color borderCol = isEnabled() ? (hovered ? CYAN_ACCENT : glowColor) : BORDER_SUBTLE;
            g2.setColor(borderCol);
            g2.setStroke(new BasicStroke(hovered && isEnabled() ? 2.0f : 1.4f));
            g2.draw(new RoundRectangle2D.Float(inset, inset, w - inset * 2, h - inset * 2, RADIUS_BUTTON, RADIUS_BUTTON));

            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int textX = (w - fm.stringWidth(getText())) / 2;
            int textY = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(isEnabled() ? getForeground() : TEXT_MUTED);
            g2.drawString(getText(), textX, textY);

            g2.dispose();
        }
    }

    public static JSlider createStyledSlider(int min, int max, int value) {
        JSlider slider = new JSlider(min, max, value);
        slider.setOpaque(false);
        slider.setFocusable(false);
        slider.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        slider.setUI(new BasicSliderUI(slider) {
            @Override
            public void paintTrack(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int trackHeight = 6;
                int y = trackRect.y + (trackRect.height - trackHeight) / 2;
                int x = trackRect.x;
                int w = trackRect.width;

                g2.setColor(BORDER_SUBTLE);
                g2.fillRoundRect(x, y, w, trackHeight, trackHeight, trackHeight);

                int fillWidth = thumbRect.x + thumbRect.width / 2 - x;
                if (fillWidth > 0) {
                    GradientPaint gp = new GradientPaint(x, y, ELECTRIC_BLUE, x + w, y, CYAN_ACCENT);
                    g2.setPaint(gp);
                    g2.fillRoundRect(x, y, Math.min(fillWidth, w), trackHeight, trackHeight, trackHeight);
                }
                g2.dispose();
            }

            @Override
            public void paintThumb(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int size = 16;
                int cx = thumbRect.x + (thumbRect.width - size) / 2;
                int cy = thumbRect.y + (thumbRect.height - size) / 2;

                g2.setColor(new Color(0, 245, 212, 80));
                g2.fillOval(cx - 2, cy - 2, size + 4, size + 4);

                g2.setColor(CYAN_ACCENT);
                g2.fillOval(cx, cy, size, size);

                g2.setColor(TEXT_PRIMARY);
                g2.fillOval(cx + 4, cy + 4, size - 8, size - 8);
                g2.dispose();
            }
        });
        return slider;
    }

    public static JToggleButton createStyledToggle(boolean initialState) {
        JToggleButton toggle = new JToggleButton();
        toggle.setSelected(initialState);
        toggle.setPreferredSize(new Dimension(54, 28));
        toggle.setContentAreaFilled(false);
        toggle.setBorderPainted(false);
        toggle.setFocusPainted(false);
        toggle.setOpaque(false);
        toggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggle.setUI(new javax.swing.plaf.basic.BasicToggleButtonUI() {
            @Override
            public void paint(Graphics g, JComponent c) {
                JToggleButton btn = (JToggleButton) c;
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

                int w = btn.getWidth();
                int h = btn.getHeight();
                boolean on = btn.isSelected();

                g2.setColor(on ? ELECTRIC_BLUE : BG_SURFACE);
                g2.fillRoundRect(1, 1, w - 2, h - 2, h - 2, h - 2);

                g2.setColor(on ? CYAN_ACCENT : BORDER_SUBTLE);
                g2.setStroke(new BasicStroke(1.5f));
                g2.drawRoundRect(1, 1, w - 2, h - 2, h - 2, h - 2);

                int knobSize = h - 8;
                int knobX = on ? w - knobSize - 5 : 5;
                g2.setColor(on ? CYAN_ACCENT : TEXT_SECONDARY);
                g2.fillOval(knobX, 4, knobSize, knobSize);

                g2.dispose();
            }
        });
        return toggle;
    }

    public static JComboBox<String> createStyledComboBox(String[] items) {
        JComboBox<String> comboBox = new JComboBox<String>(items);
        comboBox.setFont(FONT_BODY);
        comboBox.setBackground(BG_SURFACE);
        comboBox.setForeground(TEXT_PRIMARY);
        comboBox.setFocusable(false);
        comboBox.setBorder(BorderFactory.createLineBorder(BORDER_SUBTLE, 1));
        comboBox.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        comboBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                JLabel lbl = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                lbl.setFont(FONT_BODY);
                lbl.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
                if (isSelected) {
                    lbl.setBackground(ELECTRIC_BLUE);
                    lbl.setForeground(TEXT_PRIMARY);
                } else {
                    lbl.setBackground(BG_SURFACE);
                    lbl.setForeground(TEXT_PRIMARY);
                }
                return lbl;
            }
        });
        return comboBox;
    }

    public static void styleScrollPane(JScrollPane scrollPane) {
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        scrollPane.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        scrollPane.getVerticalScrollBar().setUI(new BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                this.thumbColor = BORDER_SUBTLE;
                this.trackColor = BG_DARK;
            }

            @Override
            protected JButton createDecreaseButton(int orientation) {
                return createZeroButton();
            }

            @Override
            protected JButton createIncreaseButton(int orientation) {
                return createZeroButton();
            }

            private JButton createZeroButton() {
                JButton btn = new JButton();
                btn.setPreferredSize(new Dimension(0, 0));
                return btn;
            }

            @Override
            protected void paintThumb(Graphics g, JComponent c, java.awt.Rectangle thumbBounds) {
                if (thumbBounds.isEmpty() || !scrollbar.isEnabled()) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ELECTRIC_BLUE);
                g2.fillRoundRect(thumbBounds.x + 2, thumbBounds.y + 2,
                        thumbBounds.width - 4, thumbBounds.height - 4, 6, 6);
                g2.dispose();
            }
        });
    }

    public static Border createPadding(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    public static void paintRhythmBackground(Graphics g, int width, int height) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        GradientPaint bgGrad = new GradientPaint(0, 0, BG_DARK, width, height, new Color(16, 12, 36));
        g2.setPaint(bgGrad);
        g2.fillRect(0, 0, width, height);

        g2.setColor(new Color(157, 78, 221, 32));
        g2.fillOval(-120, -100, 440, 440);

        g2.setColor(new Color(0, 245, 212, 24));
        g2.fillOval(width - 340, height - 320, 460, 460);

        g2.setColor(new Color(46, 57, 99, 40));
        int step = 48;
        for (int x = 0; x < width; x += step) {
            g2.drawLine(x, 0, x, height);
        }
        for (int y = 0; y < height; y += step) {
            g2.drawLine(0, y, width, y);
        }

        int barCount = 32;
        int barWidth = Math.max(8, width / (barCount * 2));
        int startX = (width - (barCount * barWidth * 2)) / 2;
        for (int i = 0; i < barCount; i++) {
            double wave = Math.sin(i * 0.45) * 0.5 + 0.5;
            int barHeight = 18 + (int) (wave * 54);
            int bx = startX + i * barWidth * 2;
            int by = height - barHeight;

            Color barColor = (i % 2 == 0)
                    ? new Color(58, 134, 255, 35)
                    : new Color(157, 78, 221, 35);
            g2.setColor(barColor);
            g2.fillRoundRect(bx, by, barWidth, barHeight + 6, 6, 6);
        }

        g2.dispose();
    }

    public static Color getGradeColor(String grade) {
        if ("S".equalsIgnoreCase(grade)) {
            return GRADE_S;
        } else if ("A".equalsIgnoreCase(grade)) {
            return GRADE_A;
        } else if ("B".equalsIgnoreCase(grade)) {
            return GRADE_B;
        } else if ("C".equalsIgnoreCase(grade)) {
            return GRADE_C;
        }
        return GRADE_D;
    }

    public static JLabel createCenteredLabel(String text, Font font, Color color) {
        JLabel label = new JLabel(text, SwingConstants.CENTER);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }
}
