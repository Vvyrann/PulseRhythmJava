package UI.screen;

import UI.AppFrame;
import UI.Theme;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.text.NumberFormat;
import java.util.Locale;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/**
 * Results screen displayed after a song finishes, highlighting the player's
 * grade, score, accuracy, max combo, and hit judgement breakdown.
 */
public class ResultPanel extends JPanel {

    private final AppFrame appFrame;

    private SongSelectionPanel.SongData currentSong;
    private String currentDifficulty = "Medium";

    private JLabel songTitleLabel;
    private JLabel difficultyBadgeLabel;
    private GradeBadgePanel gradeBadgePanel;

    private JLabel scoreValueLabel;
    private JLabel accuracyValueLabel;
    private JLabel maxComboValueLabel;

    private JLabel perfectValueLabel;
    private JLabel greatValueLabel;
    private JLabel goodValueLabel;
    private JLabel missValueLabel;

    public ResultPanel(AppFrame appFrame) {
        this.appFrame = appFrame;
        setLayout(new BorderLayout(0, 18));
        setOpaque(false);
        setBorder(Theme.createPadding(24, 44, 24, 44));

        add(buildHeaderSection(), BorderLayout.NORTH);
        add(buildBodySection(), BorderLayout.CENTER);
        add(buildFooterSection(), BorderLayout.SOUTH);

        setResultData(null, "Neon Overdrive", "Hard", 948520, 96.84, 342, "S", 412, 34, 8, 2);
    }

    private JPanel buildHeaderSection() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);

        JPanel left = new JPanel();
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.setOpaque(false);

        JLabel screenLabel = Theme.createSectionLabel("STAGE CLEAR");
        songTitleLabel = Theme.createTitleLabel("Neon Overdrive");
        difficultyBadgeLabel = Theme.createSubtitleLabel("Difficulty: Hard");

        left.add(screenLabel);
        left.add(Box.createVerticalStrut(4));
        left.add(songTitleLabel);
        left.add(Box.createVerticalStrut(2));
        left.add(difficultyBadgeLabel);

        header.add(left, BorderLayout.WEST);
        return header;
    }

    private JPanel buildBodySection() {
        JPanel body = new JPanel(new GridLayout(1, 2, 22, 0));
        body.setOpaque(false);

        body.add(buildGradeHighlightCard());
        body.add(buildStatsColumn());
        return body;
    }

    private JPanel buildGradeHighlightCard() {
        JPanel card = Theme.createCardPanel();
        card.setLayout(new BorderLayout(0, 12));
        card.setBorder(Theme.createPadding(24, 24, 24, 24));

        JLabel label = Theme.createCenteredLabel("FINAL GRADE", Theme.FONT_SECTION, Theme.CYAN_ACCENT);
        card.add(label, BorderLayout.NORTH);

        JPanel centerWrap = new JPanel(new GridBagLayout());
        centerWrap.setOpaque(false);
        gradeBadgePanel = new GradeBadgePanel("S");
        gradeBadgePanel.setPreferredSize(new Dimension(200, 200));
        centerWrap.add(gradeBadgePanel);
        card.add(centerWrap, BorderLayout.CENTER);

        JLabel commentLabel = Theme.createCenteredLabel(
                "Outstanding rhythm precision!", Theme.FONT_BODY, Theme.TEXT_SECONDARY);
        card.add(commentLabel, BorderLayout.SOUTH);

        return card;
    }

    private JPanel buildStatsColumn() {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setOpaque(false);

        column.add(buildPerformanceCard());
        column.add(Box.createVerticalStrut(14));
        column.add(buildHitStatisticsCard());
        return column;
    }

    private JPanel buildPerformanceCard() {
        JPanel card = Theme.createCardPanel();
        card.setLayout(new BorderLayout(0, 12));
        card.setBorder(Theme.createPadding(18, 22, 18, 22));

        card.add(Theme.createSectionLabel("PERFORMANCE SUMMARY"), BorderLayout.NORTH);

        JPanel metrics = new JPanel(new GridLayout(3, 1, 0, 10));
        metrics.setOpaque(false);

        scoreValueLabel = createBigMetricValue("0", Theme.TEXT_PRIMARY);
        accuracyValueLabel = createBigMetricValue("0.00%", Theme.CYAN_ACCENT);
        maxComboValueLabel = createBigMetricValue("0x", Theme.NEON_PURPLE);

        metrics.add(createMetricRow("Final Score", scoreValueLabel));
        metrics.add(createMetricRow("Accuracy", accuracyValueLabel));
        metrics.add(createMetricRow("Max Combo", maxComboValueLabel));

        card.add(metrics, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildHitStatisticsCard() {
        JPanel card = Theme.createCardPanel();
        card.setLayout(new BorderLayout(0, 12));
        card.setBorder(Theme.createPadding(18, 22, 18, 22));

        card.add(Theme.createSectionLabel("HIT STATISTICS"), BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(2, 2, 12, 12));
        grid.setOpaque(false);

        perfectValueLabel = createStatCountLabel("0", Theme.CYAN_ACCENT);
        greatValueLabel = createStatCountLabel("0", Theme.STATUS_SUCCESS);
        goodValueLabel = createStatCountLabel("0", Theme.STATUS_WARNING);
        missValueLabel = createStatCountLabel("0", Theme.STATUS_DANGER);

        grid.add(createStatTile("PERFECT", perfectValueLabel, Theme.CYAN_ACCENT));
        grid.add(createStatTile("GREAT", greatValueLabel, Theme.STATUS_SUCCESS));
        grid.add(createStatTile("GOOD", goodValueLabel, Theme.STATUS_WARNING));
        grid.add(createStatTile("MISS", missValueLabel, Theme.STATUS_DANGER));

        card.add(grid, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildFooterSection() {
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 18, 0));
        footer.setOpaque(false);

        JButton retryButton = Theme.createPrimaryButton("RETRY");
        retryButton.setPreferredSize(new Dimension(170, 44));
        retryButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.retryCurrentSong(currentSong, currentDifficulty);
            }
        });

        JButton songSelectButton = Theme.createSecondaryButton("SONG SELECTION");
        songSelectButton.setPreferredSize(new Dimension(200, 44));
        songSelectButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showSongSelection();
            }
        });

        JButton mainMenuButton = Theme.createSecondaryButton("MAIN MENU");
        mainMenuButton.setPreferredSize(new Dimension(170, 44));
        mainMenuButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showMainMenu();
            }
        });

        footer.add(retryButton);
        footer.add(songSelectButton);
        footer.add(mainMenuButton);
        return footer;
    }

    public void setResultData(SongSelectionPanel.SongData song, String difficulty,
                              int score, double accuracy, int maxCombo, String grade,
                              int perfect, int great, int good, int miss) {
        setResultData(song, song != null ? song.getTitle() : "Unknown Track",
                difficulty, score, accuracy, maxCombo, grade, perfect, great, good, miss);
    }

    public void setResultData(SongSelectionPanel.SongData song, String songTitle, String difficulty,
                              int score, double accuracy, int maxCombo, String grade,
                              int perfect, int great, int good, int miss) {
        this.currentSong = song;
        this.currentDifficulty = difficulty;

        songTitleLabel.setText(songTitle);
        difficultyBadgeLabel.setText("Difficulty: " + difficulty);

        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.US);
        scoreValueLabel.setText(nf.format(score));
        accuracyValueLabel.setText(String.format(Locale.US, "%.2f%%", accuracy));
        maxComboValueLabel.setText(maxCombo + "x");

        gradeBadgePanel.setGrade(grade);

        perfectValueLabel.setText(String.valueOf(perfect));
        greatValueLabel.setText(String.valueOf(great));
        goodValueLabel.setText(String.valueOf(good));
        missValueLabel.setText(String.valueOf(miss));
    }

    private JLabel createBigMetricValue(String text, Color color) {
        JLabel lbl = new JLabel(text, SwingConstants.RIGHT);
        lbl.setFont(new Font("SansSerif", Font.BOLD, 22));
        lbl.setForeground(color);
        return lbl;
    }

    private JPanel createMetricRow(String title, JLabel valueLabel) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        JLabel titleLbl = Theme.createBodyLabel(title);
        titleLbl.setForeground(Theme.TEXT_SECONDARY);
        row.add(titleLbl, BorderLayout.WEST);
        row.add(valueLabel, BorderLayout.EAST);
        return row;
    }

    private JLabel createStatCountLabel(String text, Color color) {
        JLabel lbl = new JLabel(text, SwingConstants.CENTER);
        lbl.setFont(new Font("SansSerif", Font.BOLD, 24));
        lbl.setForeground(color);
        return lbl;
    }

    private JPanel createStatTile(String label, JLabel valueLabel, Color accent) {
        JPanel tile = Theme.createRoundedPanel(Theme.BG_SURFACE, accent, 12);
        tile.setLayout(new BoxLayout(tile, BoxLayout.Y_AXIS));
        tile.setBorder(Theme.createPadding(10, 12, 10, 12));

        JLabel titleLbl = Theme.createCenteredLabel(label, Theme.FONT_SMALL, Theme.TEXT_SECONDARY);
        titleLbl.setAlignmentX(CENTER_ALIGNMENT);
        valueLabel.setAlignmentX(CENTER_ALIGNMENT);

        tile.add(titleLbl);
        tile.add(Box.createVerticalStrut(4));
        tile.add(valueLabel);
        return tile;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Theme.paintRhythmBackground(g, getWidth(), getHeight());
    }

    private static class GradeBadgePanel extends JPanel {
        private String grade;

        public GradeBadgePanel(String grade) {
            this.grade = grade;
            setOpaque(false);
        }

        public void setGrade(String grade) {
            this.grade = grade;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int size = Math.min(getWidth(), getHeight()) - 20;
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;

            Color gradeColor = Theme.getGradeColor(grade);

            g2.setColor(new Color(gradeColor.getRed(), gradeColor.getGreen(), gradeColor.getBlue(), 45));
            g2.fillOval(x - 10, y - 10, size + 20, size + 20);

            g2.setColor(Theme.BG_SURFACE);
            g2.fillOval(x, y, size, size);

            g2.setColor(gradeColor);
            g2.setStroke(new BasicStroke(4.0f));
            g2.drawOval(x, y, size, size);

            g2.setFont(Theme.FONT_GRADE);
            java.awt.FontMetrics fm = g2.getFontMetrics();
            int tx = (getWidth() - fm.stringWidth(grade)) / 2;
            int ty = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(gradeColor);
            g2.drawString(grade, tx, ty);

            g2.dispose();
        }
    }
}
