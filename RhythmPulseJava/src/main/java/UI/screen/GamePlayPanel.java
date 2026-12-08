package UI.screen;

import UI.AppFrame;
import UI.Theme;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.Timer;

/**
 * Gameplay screen featuring a 4-lane note highway, live HUD (score, combo,
 * accuracy, progress), keyboard input (D, F, J, K), and stage controls.
 */
public class GamePlayPanel extends JPanel {

    private static final String[] LANE_KEYS = {"D", "F", "J", "K"};
    private static final int[] LANE_KEY_CODES = {
            KeyEvent.VK_D, KeyEvent.VK_F, KeyEvent.VK_J, KeyEvent.VK_K
    };
    private static final Color[] LANE_COLORS = {
            Theme.CYAN_ACCENT, Theme.ELECTRIC_BLUE, Theme.NEON_PURPLE, Theme.NEON_PINK
    };

    private final AppFrame appFrame;
    private final Random random = new Random();

    private SongSelectionPanel.SongData currentSong;
    private String currentDifficulty = "Medium";

    private JLabel songTitleLabel;
    private JLabel difficultyLabel;
    private JLabel scoreLabel;
    private JLabel accuracyLabel;
    private JLabel comboLabel;
    private JLabel judgementLabel;
    private JButton pauseButton;

    private NoteHighwayPanel highwayPanel;
    private Timer gameLoopTimer;
    private boolean paused = false;
    private int elapsedTicks = 0;
    private static final int TOTAL_TICKS = 900;

    private int score = 0;
    private int combo = 0;
    private int maxCombo = 0;
    private int perfectCount = 0;
    private int greatCount = 0;
    private int goodCount = 0;
    private int missCount = 0;

    private final List<FallingNote> activeNotes = new ArrayList<FallingNote>();
    private final boolean[] lanePressed = new boolean[4];

    public GamePlayPanel(AppFrame appFrame) {
        this.appFrame = appFrame;
        setLayout(new BorderLayout(0, 12));
        setOpaque(false);
        setBorder(Theme.createPadding(18, 32, 18, 32));
        setFocusable(true);

        add(buildHudHeader(), BorderLayout.NORTH);
        add(buildCenterStage(), BorderLayout.CENTER);
        add(buildBottomControls(), BorderLayout.SOUTH);

        setupKeyboardInput();
        setupGameTimer();
    }

    private JPanel buildHudHeader() {
        JPanel hud = Theme.createCardPanel();
        hud.setLayout(new BorderLayout(20, 0));
        hud.setBorder(Theme.createPadding(12, 20, 12, 20));

        JPanel trackInfo = new JPanel();
        trackInfo.setLayout(new BoxLayout(trackInfo, BoxLayout.Y_AXIS));
        trackInfo.setOpaque(false);

        songTitleLabel = Theme.createBodyLabel("Neon Overdrive");
        songTitleLabel.setFont(new Font("SansSerif", Font.BOLD, 18));
        difficultyLabel = Theme.createMutedLabel("Difficulty: Medium");
        difficultyLabel.setForeground(Theme.CYAN_ACCENT);

        trackInfo.add(songTitleLabel);
        trackInfo.add(Box.createVerticalStrut(2));
        trackInfo.add(difficultyLabel);

        JPanel scoreInfo = new JPanel(new FlowLayout(FlowLayout.RIGHT, 24, 0));
        scoreInfo.setOpaque(false);

        scoreLabel = new JLabel("000,000", SwingConstants.RIGHT);
        scoreLabel.setFont(new Font("SansSerif", Font.BOLD, 24));
        scoreLabel.setForeground(Theme.TEXT_PRIMARY);

        accuracyLabel = new JLabel("100.00%", SwingConstants.RIGHT);
        accuracyLabel.setFont(new Font("SansSerif", Font.BOLD, 18));
        accuracyLabel.setForeground(Theme.CYAN_ACCENT);

        scoreInfo.add(createHudStatBlock("ACCURACY", accuracyLabel));
        scoreInfo.add(createHudStatBlock("SCORE", scoreLabel));

        hud.add(trackInfo, BorderLayout.WEST);
        hud.add(scoreInfo, BorderLayout.EAST);
        return hud;
    }

    private JPanel createHudStatBlock(String label, JLabel valueLabel) {
        JPanel block = new JPanel();
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.setOpaque(false);
        JLabel title = Theme.createMutedLabel(label);
        title.setAlignmentX(RIGHT_ALIGNMENT);
        valueLabel.setAlignmentX(RIGHT_ALIGNMENT);
        block.add(title);
        block.add(valueLabel);
        return block;
    }

    private JPanel buildCenterStage() {
        JPanel stage = new JPanel(new BorderLayout(20, 0));
        stage.setOpaque(false);

        highwayPanel = new NoteHighwayPanel();
        stage.add(highwayPanel, BorderLayout.CENTER);
        stage.add(buildSideComboPanel(), BorderLayout.EAST);
        return stage;
    }

    private JPanel buildSideComboPanel() {
        JPanel side = Theme.createCardPanel();
        side.setPreferredSize(new Dimension(230, 0));
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(Theme.createPadding(24, 18, 24, 18));

        JLabel comboTitle = Theme.createCenteredLabel("COMBO", Theme.FONT_SECTION, Theme.TEXT_SECONDARY);
        comboTitle.setAlignmentX(CENTER_ALIGNMENT);

        comboLabel = Theme.createCenteredLabel("0x", new Font("SansSerif", Font.BOLD, 54), Theme.CYAN_ACCENT);
        comboLabel.setAlignmentX(CENTER_ALIGNMENT);

        judgementLabel = Theme.createCenteredLabel("READY", new Font("SansSerif", Font.BOLD, 20), Theme.NEON_PURPLE);
        judgementLabel.setAlignmentX(CENTER_ALIGNMENT);

        JLabel controlsTitle = Theme.createCenteredLabel("CONTROLS", Theme.FONT_SMALL, Theme.TEXT_MUTED);
        controlsTitle.setAlignmentX(CENTER_ALIGNMENT);

        JLabel keysHint = Theme.createCenteredLabel("Press D  F  J  K", Theme.FONT_BODY_BOLD, Theme.TEXT_PRIMARY);
        keysHint.setAlignmentX(CENTER_ALIGNMENT);

        side.add(Box.createVerticalGlue());
        side.add(comboTitle);
        side.add(Box.createVerticalStrut(6));
        side.add(comboLabel);
        side.add(Box.createVerticalStrut(18));
        side.add(judgementLabel);
        side.add(Box.createVerticalGlue());
        side.add(controlsTitle);
        side.add(Box.createVerticalStrut(4));
        side.add(keysHint);

        return side;
    }

    private JPanel buildBottomControls() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);

        JButton quitButton = Theme.createDangerButton("QUIT");
        quitButton.setPreferredSize(new Dimension(130, 40));
        quitButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                stopLoop();
                appFrame.showSongSelection();
            }
        });

        pauseButton = Theme.createSecondaryButton("PAUSE");
        pauseButton.setPreferredSize(new Dimension(140, 40));
        pauseButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                togglePause();
            }
        });

        JButton finishButton = Theme.createPrimaryButton("FINISH STAGE");
        finishButton.setPreferredSize(new Dimension(170, 40));
        finishButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                completeStage();
            }
        });

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        left.setOpaque(false);
        left.add(quitButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(pauseButton);
        right.add(finishButton);

        footer.add(left, BorderLayout.WEST);
        footer.add(right, BorderLayout.EAST);
        return footer;
    }

    private void setupKeyboardInput() {
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (paused) {
                    return;
                }
                int code = e.getKeyCode();
                for (int lane = 0; lane < LANE_KEY_CODES.length; lane++) {
                    if (code == LANE_KEY_CODES[lane]) {
                        lanePressed[lane] = true;
                        checkLaneHit(lane);
                        highwayPanel.repaint();
                        break;
                    }
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                int code = e.getKeyCode();
                for (int lane = 0; lane < LANE_KEY_CODES.length; lane++) {
                    if (code == LANE_KEY_CODES[lane]) {
                        lanePressed[lane] = false;
                        highwayPanel.repaint();
                        break;
                    }
                }
            }
        });
    }

    private void setupGameTimer() {
        gameLoopTimer = new Timer(16, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!paused) {
                    updateFrame();
                }
            }
        });
    }

    public void startSong(SongSelectionPanel.SongData song, String difficulty) {
        this.currentSong = song;
        this.currentDifficulty = difficulty != null ? difficulty : "Medium";

        songTitleLabel.setText(song != null ? song.getTitle() : "Unknown Track");
        difficultyLabel.setText("Difficulty: " + this.currentDifficulty);

        score = 0;
        combo = 0;
        maxCombo = 0;
        perfectCount = 0;
        greatCount = 0;
        goodCount = 0;
        missCount = 0;
        elapsedTicks = 0;
        paused = false;
        pauseButton.setText("PAUSE");
        activeNotes.clear();
        judgementLabel.setText("READY");
        judgementLabel.setForeground(Theme.NEON_PURPLE);

        updateHudLabels();
        gameLoopTimer.start();
        requestFocusInWindow();
    }

    public void stopLoop() {
        if (gameLoopTimer != null && gameLoopTimer.isRunning()) {
            gameLoopTimer.stop();
        }
    }

    private void togglePause() {
        paused = !paused;
        pauseButton.setText(paused ? "RESUME" : "PAUSE");
        judgementLabel.setText(paused ? "PAUSED" : "GO!");
        judgementLabel.setForeground(paused ? Theme.STATUS_WARNING : Theme.CYAN_ACCENT);
        if (!paused) {
            requestFocusInWindow();
        }
        highwayPanel.repaint();
    }

    private void updateFrame() {
        elapsedTicks++;

        int spawnInterval = getSpawnIntervalForDifficulty();
        if (elapsedTicks % spawnInterval == 0) {
            int lane = random.nextInt(4);
            activeNotes.add(new FallingNote(lane, -20.0));
        }

        double speed = getNoteSpeedForDifficulty();
        int receptorY = highwayPanel.getReceptorY();

        Iterator<FallingNote> it = activeNotes.iterator();
        while (it.hasNext()) {
            FallingNote note = it.next();
            note.y += speed;
            if (note.y > receptorY + 48) {
                it.remove();
                registerHit("MISS", 0);
            }
        }

        highwayPanel.repaint();

        if (elapsedTicks >= TOTAL_TICKS) {
            completeStage();
        }
    }

    private void checkLaneHit(int lane) {
        int receptorY = highwayPanel.getReceptorY();
        FallingNote closest = null;
        double minDist = Double.MAX_VALUE;

        for (FallingNote note : activeNotes) {
            if (note.lane == lane) {
                double dist = Math.abs(note.y - receptorY);
                if (dist < minDist) {
                    minDist = dist;
                    closest = note;
                }
            }
        }

        if (closest != null && minDist <= 55) {
            activeNotes.remove(closest);
            if (minDist <= 18) {
                registerHit("PERFECT", 300);
            } else if (minDist <= 36) {
                registerHit("GREAT", 200);
            } else {
                registerHit("GOOD", 100);
            }
        }
    }

    private void registerHit(String judgement, int basePoints) {
        if ("MISS".equals(judgement)) {
            combo = 0;
            missCount++;
            judgementLabel.setForeground(Theme.STATUS_DANGER);
        } else {
            combo++;
            if (combo > maxCombo) {
                maxCombo = combo;
            }
            score += basePoints + (combo * 10);

            if ("PERFECT".equals(judgement)) {
                perfectCount++;
                judgementLabel.setForeground(Theme.CYAN_ACCENT);
            } else if ("GREAT".equals(judgement)) {
                greatCount++;
                judgementLabel.setForeground(Theme.STATUS_SUCCESS);
            } else {
                goodCount++;
                judgementLabel.setForeground(Theme.STATUS_WARNING);
            }
        }

        judgementLabel.setText(judgement);
        updateHudLabels();
    }

    private void updateHudLabels() {
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.US);
        scoreLabel.setText(nf.format(score));
        comboLabel.setText(combo + "x");
        accuracyLabel.setText(String.format(Locale.US, "%.2f%%", calculateAccuracy()));
    }

    private double calculateAccuracy() {
        int totalHits = perfectCount + greatCount + goodCount + missCount;
        if (totalHits == 0) {
            return 100.0;
        }
        double weighted = perfectCount + (greatCount * 0.75) + (goodCount * 0.5);
        return (weighted / totalHits) * 100.0;
    }

    private String calculateGrade(double accuracy) {
        if (accuracy >= 95.0) {
            return "S";
        } else if (accuracy >= 90.0) {
            return "A";
        } else if (accuracy >= 80.0) {
            return "B";
        } else if (accuracy >= 70.0) {
            return "C";
        }
        return "D";
    }

    private void completeStage() {
        stopLoop();

        int total = perfectCount + greatCount + goodCount + missCount;
        if (total == 0) {
            perfectCount = 320;
            greatCount = 28;
            goodCount = 6;
            missCount = 2;
            maxCombo = 290;
            score = 924600;
        }

        double acc = calculateAccuracy();
        String grade = calculateGrade(acc);
        appFrame.finishGameplay(currentSong, currentDifficulty, score, acc, maxCombo, grade,
                perfectCount, greatCount, goodCount, missCount);
    }

    private int getSpawnIntervalForDifficulty() {
        if ("Easy".equalsIgnoreCase(currentDifficulty)) {
            return 34;
        } else if ("Hard".equalsIgnoreCase(currentDifficulty)) {
            return 18;
        } else if ("Extreme".equalsIgnoreCase(currentDifficulty)) {
            return 13;
        }
        return 25;
    }

    private double getNoteSpeedForDifficulty() {
        if ("Easy".equalsIgnoreCase(currentDifficulty)) {
            return 4.5;
        } else if ("Hard".equalsIgnoreCase(currentDifficulty)) {
            return 7.5;
        } else if ("Extreme".equalsIgnoreCase(currentDifficulty)) {
            return 9.2;
        }
        return 6.0;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Theme.paintRhythmBackground(g, getWidth(), getHeight());
    }

    private static class FallingNote {
        final int lane;
        double y;

        FallingNote(int lane, double y) {
            this.lane = lane;
            this.y = y;
        }
    }

    private class NoteHighwayPanel extends JPanel {

        public NoteHighwayPanel() {
            setOpaque(false);
        }

        public int getReceptorY() {
            return Math.max(200, getHeight() - 74);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            int highwayW = Math.min(480, w - 20);
            int startX = (w - highwayW) / 2;
            int laneW = highwayW / 4;
            int receptorY = getReceptorY();

            RoundRectangle2D bg = new RoundRectangle2D.Float(startX, 4, highwayW, h - 8, 16, 16);
            g2.setColor(new Color(14, 18, 36, 225));
            g2.fill(bg);
            g2.setColor(Theme.BORDER_SUBTLE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(bg);

            double progress = Math.min(1.0, (double) elapsedTicks / TOTAL_TICKS);
            g2.setColor(Theme.BG_SURFACE);
            g2.fillRoundRect(startX + 12, 12, highwayW - 24, 6, 6, 6);
            if (progress > 0) {
                int fillW = (int) ((highwayW - 24) * progress);
                g2.setPaint(new GradientPaint(startX, 12, Theme.ELECTRIC_BLUE, startX + highwayW, 12, Theme.CYAN_ACCENT));
                g2.fillRoundRect(startX + 12, 12, fillW, 6, 6, 6);
            }

            for (int i = 0; i < 4; i++) {
                int lx = startX + i * laneW;
                if (lanePressed[i]) {
                    Color c = LANE_COLORS[i];
                    g2.setPaint(new GradientPaint(lx, receptorY - 180, new Color(c.getRed(), c.getGreen(), c.getBlue(), 0),
                            lx, receptorY, new Color(c.getRed(), c.getGreen(), c.getBlue(), 70)));
                    g2.fillRect(lx, 24, laneW, receptorY - 24);
                }
                if (i > 0) {
                    g2.setColor(new Color(46, 57, 99, 140));
                    g2.drawLine(lx, 24, lx, h - 12);
                }
            }

            g2.setColor(new Color(0, 245, 212, 160));
            g2.setStroke(new BasicStroke(2.5f));
            g2.drawLine(startX + 8, receptorY, startX + highwayW - 8, receptorY);

            g2.setFont(Theme.FONT_BUTTON);
            FontMetrics fm = g2.getFontMetrics();
            for (int i = 0; i < 4; i++) {
                int cx = startX + i * laneW + laneW / 2;
                int r = 20;
                Color c = LANE_COLORS[i];

                g2.setColor(lanePressed[i] ? c : new Color(c.getRed(), c.getGreen(), c.getBlue(), 70));
                g2.fillOval(cx - r, receptorY - r, r * 2, r * 2);

                g2.setColor(c);
                g2.setStroke(new BasicStroke(2.0f));
                g2.drawOval(cx - r, receptorY - r, r * 2, r * 2);

                String keyText = LANE_KEYS[i];
                int tx = cx - fm.stringWidth(keyText) / 2;
                int ty = receptorY + r + 24;
                g2.setColor(lanePressed[i] ? Theme.TEXT_PRIMARY : Theme.TEXT_SECONDARY);
                g2.drawString(keyText, tx, ty);
            }

            for (FallingNote note : activeNotes) {
                int nx = startX + note.lane * laneW + 12;
                int nw = laneW - 24;
                int nh = 20;
                int ny = (int) note.y - nh / 2;
                Color c = LANE_COLORS[note.lane];

                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 80));
                g2.fillRoundRect(nx - 2, ny - 2, nw + 4, nh + 4, 12, 12);

                g2.setColor(c);
                g2.fillRoundRect(nx, ny, nw, nh, 10, 10);

                g2.setColor(Theme.TEXT_PRIMARY);
                g2.fillRoundRect(nx + 4, ny + 4, nw - 8, 5, 4, 4);
            }

            g2.dispose();
        }
    }
}
