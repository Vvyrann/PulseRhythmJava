package ui.screens;

import game.Judgement;
import game.ScoreManager;
import models.PlayerStats;
import ui.Theme;
import ui.Widgets;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/** End-of-song results: grade, score, accuracy, combo, judgement counts, FC/AP, leaderboard. */
public final class ResultsOverlay extends JPanel {
    public interface Actions { void retry(); void watchReplay(); void songSelect(); void mainMenu(); }

    private final Actions actions;
    private final Widgets.NeonButton replayBtn;
    private final Widgets.Glass card = new Widgets.Glass(new BorderLayout(), 22);
    private final JPanel body = new JPanel();

    public ResultsOverlay(Actions a) {
        super(new GridBagLayout());
        this.actions = a;
        setOpaque(false); setVisible(false);
        MouseAdapter swallow = new MouseAdapter() {};
        addMouseListener(swallow); addMouseMotionListener(swallow);

        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(24, 36, 24, 36));
        card.add(body, BorderLayout.CENTER);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        btns.setOpaque(false);
        btns.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        replayBtn = new Widgets.NeonButton("Watch Replay", false).accent(Theme.PURPLE).onClick(actions::watchReplay);
        btns.add(new Widgets.NeonButton("Retry", true).onClick(actions::retry));
        btns.add(replayBtn);
        btns.add(new Widgets.NeonButton("Song Select", false).onClick(actions::songSelect));
        btns.add(new Widgets.NeonButton("Main Menu", false).onClick(actions::mainMenu));
        card.add(btns, BorderLayout.SOUTH);
        add(card);
    }

    @Override protected void paintComponent(Graphics g) {
        g.setColor(new Color(5, 3, 12, 205)); g.fillRect(0, 0, getWidth(), getHeight());
    }

    public static Color gradeColor(String grade) {
        return switch (grade) {
            case "SS" -> Theme.GOLD; case "S" -> Theme.CYAN; case "A" -> Theme.GREEN; case "B" -> Theme.PURPLE;
            case "C" -> Theme.ORANGE; case "F" -> Theme.DANGER; default -> Theme.PINK;
        };
    }

    public void present(String title, String artist, String difficulty, String modsText, ScoreManager.Result r,
                        boolean newBest, boolean practice, List<PlayerStats.Run> leaderboard, boolean canReplay, boolean replaying) {
        body.removeAll();
        NumberFormat nf = NumberFormat.getIntegerInstance();

        JLabel t = Widgets.label(r.cleared ? "SONG CLEARED" : "SONG FAILED", 15, r.cleared ? Theme.GREEN : Theme.DANGER, true);
        t.setAlignmentX(CENTER_ALIGNMENT);
        JLabel name = Widgets.label(title + (artist == null || artist.isBlank() ? "" : "  -  " + artist), 20, Theme.TEXT1, false);
        name.setAlignmentX(CENTER_ALIGNMENT);
        String sub = difficulty + (modsText == null || modsText.isBlank() ? "" : "  ·  " + modsText);
        JLabel subl = Widgets.label(sub, 14, Theme.TEXT3, false);
        subl.setAlignmentX(CENTER_ALIGNMENT);
        body.add(t); body.add(name); body.add(subl);
        body.add(Box.createVerticalStrut(10));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.CENTER, 32, 0));
        top.setOpaque(false);
        JLabel grade = Widgets.label(r.grade, 84, gradeColor(r.grade), true);
        top.add(grade);
        JPanel big = new JPanel(); big.setOpaque(false); big.setLayout(new BoxLayout(big, BoxLayout.Y_AXIS));
        big.add(Widgets.label(nf.format(Math.round(r.score)), 38, Theme.TEXT1, true));
        big.add(Widgets.label(String.format("%.2f%% accuracy   ·   max combo %d", r.accuracy, r.maxCombo), 16, Theme.TEXT2, false));
        JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4)); badges.setOpaque(false);
        if (r.allPerfect) badges.add(badge("ALL PERFECT", Theme.GOLD));
        else if (r.fullCombo) badges.add(badge("FULL COMBO", Theme.CYAN));
        if (newBest && !practice && !replaying) badges.add(badge("NEW BEST", Theme.PINK));
        if (practice) badges.add(badge("PRACTICE", Theme.GOLD));
        if (replaying) badges.add(badge("REPLAY", Theme.PURPLE));
        big.add(badges);
        top.add(big);
        top.setAlignmentX(CENTER_ALIGNMENT);
        body.add(top);
        body.add(Box.createVerticalStrut(8));

        JPanel counts = new JPanel(new GridLayout(1, 5, 12, 0)); counts.setOpaque(false);
        for (Judgement j : Judgement.values()) {
            JPanel cell = new JPanel(); cell.setOpaque(false); cell.setLayout(new BoxLayout(cell, BoxLayout.Y_AXIS));
            Color col = Theme.hex(j.displayColor(false));
            JLabel n = Widgets.label(String.valueOf(r.counts.getOrDefault(j, 0)), 26, col, true); n.setAlignmentX(CENTER_ALIGNMENT);
            JLabel l = Widgets.label(j.name(), 12, Theme.TEXT3, false); l.setAlignmentX(CENTER_ALIGNMENT);
            cell.add(n); cell.add(l); counts.add(cell);
        }
        counts.setAlignmentX(CENTER_ALIGNMENT);
        body.add(counts);

        if (!practice && !replaying && leaderboard != null && !leaderboard.isEmpty()) {
            body.add(Box.createVerticalStrut(14));
            JLabel lb = Widgets.label("TOP RUNS ON THIS TRACK", 12, Theme.TEXT3, true); lb.setAlignmentX(CENTER_ALIGNMENT);
            body.add(lb);
            SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd");
            int rank = 1;
            for (PlayerStats.Run run : leaderboard) {
                if (rank > 5) break;
                String line = String.format("%d.  %s   %s   %.1f%%   x%d   %s", rank, padGrade(run.grade), nf.format(Math.round(run.score)),
                        run.accuracy, run.maxCombo, df.format(new Date(run.date)));
                JLabel l = Widgets.label(line, 14, rank == 1 ? Theme.GOLD : Theme.TEXT2, false);
                l.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13)); l.setAlignmentX(CENTER_ALIGNMENT);
                body.add(l);
                rank++;
            }
        }
        replayBtn.setVisible(canReplay);
        revalidate(); repaint();
        setVisible(true);
    }

    private static String padGrade(String g) { return (g == null ? "-" : g) + (g != null && g.length() == 1 ? " " : ""); }

    private static JLabel badge(String text, Color c) {
        JLabel l = new JLabel(text, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
                Shape s = Theme.round(0.5, 0.5, getWidth() - 1, getHeight() - 1, getHeight());
                g.setColor(Theme.alpha(c, 0.18)); g.fill(s); g.setColor(c); g.draw(s); g.dispose();
                super.paintComponent(g0);
            }
        };
        l.setFont(Theme.display(11)); l.setForeground(c);
        l.setBorder(BorderFactory.createEmptyBorder(3, 12, 3, 12));
        return l;
    }
}
