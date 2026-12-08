package ui.screens;

import app.Application;
import game.Achievements;
import models.PlayerStats;
import ui.Theme;
import ui.Widgets;

import javax.swing.*;
import java.awt.*;
import java.text.NumberFormat;
import java.util.Set;

/** Lifetime stats rail + achievements gallery. */
public final class StatsScreen extends JPanel implements Screen {
    private final Application app;
    private final JPanel rail = new JPanel(), gallery = new JPanel();

    public StatsScreen(Application app) {
        this.app = app;
        setOpaque(false);
        setLayout(new BorderLayout(24, 0));
        setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

        JPanel left = new JPanel(new BorderLayout(0, 14));
        left.setOpaque(false);
        Widgets.NeonButton back = new Widgets.NeonButton("← Back", false).onClick(() -> app.show(Application.TITLE));
        JPanel top = Widgets.row(0, back);
        left.add(top, BorderLayout.NORTH);
        rail.setOpaque(false);
        rail.setLayout(new BoxLayout(rail, BoxLayout.Y_AXIS));
        left.add(rail, BorderLayout.CENTER);
        left.setPreferredSize(new Dimension(280, 0));
        add(left, BorderLayout.WEST);

        JPanel main = new JPanel(new BorderLayout(0, 12));
        main.setOpaque(false);
        main.add(Widgets.label("ACHIEVEMENTS", 20, Theme.TEXT1, true), BorderLayout.NORTH);
        gallery.setOpaque(false);
        gallery.setLayout(new GridLayout(0, 2, 12, 12));
        JPanel wrap = new JPanel(new BorderLayout()); wrap.setOpaque(false);
        wrap.add(gallery, BorderLayout.NORTH);
        main.add(Widgets.scroll(wrap), BorderLayout.CENTER);
        add(main, BorderLayout.CENTER);
    }

    @Override public void onShow() {
        PlayerStats.Stats s = app.storage.data().stats;
        NumberFormat nf = NumberFormat.getIntegerInstance();
        rail.removeAll();
        rail.add(Widgets.label("STATS", 20, Theme.TEXT1, true));
        rail.add(Box.createVerticalStrut(12));
        rail.add(stat(nf.format(s.notesHit), "Notes Hit"));
        rail.add(stat(nf.format(s.perfectCount), "Perfects"));
        rail.add(stat(nf.format(s.highestCombo), "Highest Combo"));
        rail.add(stat(String.valueOf(s.songsCleared), "Songs Cleared"));
        rail.add(stat(Math.round(s.playTimeSeconds / 60) + "m", "Play Time"));

        Set<String> unlocked = Set.copyOf(app.storage.getUnlockedAchievements());
        gallery.removeAll();
        for (Achievements.Achievement a : Achievements.ALL) gallery.add(card(a, unlocked.contains(a.id())));
        int n = (int) Achievements.ALL.stream().filter(a -> unlocked.contains(a.id())).count();
        revalidate(); repaint();
        ((JLabel) ((JPanel) ((BorderLayout) getLayout()).getLayoutComponent(BorderLayout.CENTER)).getComponent(0))
                .setText("ACHIEVEMENTS   " + n + " / " + Achievements.ALL.size());
    }

    private static JComponent stat(String value, String label) {
        Widgets.Glass g = new Widgets.Glass(new BorderLayout(), 14);
        g.tint(Theme.SURFACE2, Theme.BORDER1);
        g.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        g.add(Widgets.label(value, 26, Theme.CYAN, true), BorderLayout.CENTER);
        g.add(Widgets.label(label.toUpperCase(), 12, Theme.TEXT3, false), BorderLayout.SOUTH);
        g.setMaximumSize(new Dimension(Integer.MAX_VALUE, 76));
        g.setAlignmentX(LEFT_ALIGNMENT);
        JPanel w = new JPanel(new BorderLayout()); w.setOpaque(false);
        w.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        w.add(g);
        w.setMaximumSize(new Dimension(Integer.MAX_VALUE, 86));
        return w;
    }

    private static JComponent card(Achievements.Achievement a, boolean unlocked) {
        Widgets.Glass g = new Widgets.Glass(new BorderLayout(14, 0), 14);
        g.tint(unlocked ? Theme.alpha(Theme.GOLD, 0.08) : Theme.SURFACE1, unlocked ? Theme.alpha(Theme.GOLD, 0.6) : Theme.BORDER1);
        g.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        JComponent icon = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(44, 44); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
                int cx = getWidth() / 2, cy = getHeight() / 2;
                if (unlocked) {
                    java.awt.geom.Ellipse2D e = new java.awt.geom.Ellipse2D.Double(cx - 18, cy - 18, 36, 36);
                    Theme.glow(g, e, Theme.alpha(Theme.GOLD, 0.7), 6, false);
                    g.setColor(Theme.alpha(Theme.GOLD, 0.25)); g.fill(e);
                    g.setColor(Theme.GOLD); g.setStroke(new BasicStroke(2f)); g.draw(e);
                    java.awt.geom.Path2D.Double star = new java.awt.geom.Path2D.Double();
                    for (int i = 0; i < 10; i++) {
                        double r = i % 2 == 0 ? 10 : 4.2, ang = -Math.PI / 2 + i * Math.PI / 5;
                        double px = cx + Math.cos(ang) * r, py = cy + Math.sin(ang) * r;
                        if (i == 0) star.moveTo(px, py); else star.lineTo(px, py);
                    }
                    star.closePath(); g.fill(star);
                } else {
                    g.setColor(Theme.TEXT4); g.setStroke(new BasicStroke(2.2f));
                    g.draw(new java.awt.geom.Arc2D.Double(cx - 8, cy - 15, 16, 20, 0, 180, java.awt.geom.Arc2D.OPEN));
                    g.fill(Theme.round(cx - 12, cy - 4, 24, 18, 5));
                }
                g.dispose();
            }
        };
        g.add(icon, BorderLayout.WEST);
        JPanel body = new JPanel(); body.setOpaque(false); body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(Widgets.label(unlocked ? a.title() : "???", 17, unlocked ? Theme.TEXT1 : Theme.TEXT3, false));
        JLabel d = new JLabel("<html><body style='width:230px'>" + escape(a.description()) + "</body></html>");
        d.setFont(Theme.bodyPlain(14)); d.setForeground(unlocked ? Theme.TEXT2 : Theme.TEXT3);
        body.add(d);
        g.add(body, BorderLayout.CENTER);
        return g;
    }

    private static String escape(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
}
