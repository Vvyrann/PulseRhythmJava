package UI.screen;

import UI.AppFrame;
import UI.Theme;
import audio.BeatmapPlayer;
import game.GameSession;
import game.Judgement;
import game.Lane;
import game.Note;
import models.Song;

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
import java.util.List;
import java.util.Locale;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingConstants;
import javax.swing.Timer;

public class GamePlayPanel extends JPanel {

    private static final String[] LANE_KEYS = {"D", "F", "J", "K"};
    private static final int[] LANE_KEY_CODES = {
            KeyEvent.VK_D, KeyEvent.VK_F, KeyEvent.VK_J, KeyEvent.VK_K
    };
    private final AppFrame appFrame;
    private GameSession gameSession;
    private BeatmapPlayer beatmapPlayer;
    private long trackLengthMs = 180_000;
    private int noteSpeedSetting = 5;

    private Song currentSong;
    private String currentDifficulty = "Medium";

    private JLabel songTitleLabel;
    private JLabel difficultyLabel;
    private JLabel scoreLabel;
    private JLabel accuracyLabel;
    private JLabel comboLabel;
    private JLabel judgementLabel;
    private JButton pauseButton;
    private JProgressBar hpBar;
    private int currentHp = 100;
    private boolean gameEnded;

    private NoteHighwayPanel highwayPanel;
    private Timer gameLoopTimer;
    private boolean paused = false;
    private int elapsedTicks = 0;
    private final Lane[] lanes = {new Lane(0), new Lane(1), new Lane(2), new Lane(3)};

    private int score = 0;
    private int combo = 0;
    private int maxCombo = 0;
    private int perfectCount = 0;
    private int greatCount = 0;
    private int goodCount = 0;
    private int missCount = 0;

    private final List<FallingNote> activeNotes = new ArrayList<FallingNote>();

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
        hpBar = new JProgressBar(0, 100);
        hpBar.setValue(100);
        hpBar.setString("HP 100 / 100");
        hpBar.setStringPainted(true);
        hpBar.setForeground(Theme.STATUS_SUCCESS);
        hpBar.setBackground(Theme.BG_SURFACE);
        hpBar.setPreferredSize(new Dimension(250, 20));
        hpBar.setMaximumSize(new Dimension(250, 20));
        hpBar.setBorderPainted(false);
        trackInfo.add(Box.createVerticalStrut(6));
        trackInfo.add(hpBar);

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
        JLabel holdHint = Theme.createCenteredLabel("Hold the key through long notes",
                Theme.FONT_SMALL, Theme.TEXT_MUTED);
        holdHint.setAlignmentX(CENTER_ALIGNMENT);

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
        side.add(Box.createVerticalStrut(8));
        side.add(holdHint);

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
                appFrame.stopAudio();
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

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        left.setOpaque(false);
        left.add(quitButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(pauseButton);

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
                        lanes[lane].press();
                        syncSessionTime();
                        showJudgement(gameSession.handleKeyPressed(code));
                        highwayPanel.repaint();
                        break;
                    }
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                int code = e.getKeyCode();
                syncSessionTime();
                gameSession.handleKeyReleased(code);
                for (int lane = 0; lane < LANE_KEY_CODES.length; lane++) {
                    if (code == LANE_KEY_CODES[lane]) {
                        lanes[lane].release();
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

    public void startSong(Song song, String difficulty, GameSession session,
                          BeatmapPlayer beatmapPlayer, long trackLengthMs, int noteSpeedSetting) {
        this.currentSong = song;
        this.currentDifficulty = difficulty != null ? difficulty : "Medium";
        this.gameSession = session;
        this.beatmapPlayer = beatmapPlayer;
        this.trackLengthMs = Math.max(1, trackLengthMs);
        this.noteSpeedSetting = Math.max(1, Math.min(10, noteSpeedSetting));
        currentHp = 100;
        gameEnded = false;
        hpBar.setValue(currentHp);
        hpBar.setString("HP 100 / 100");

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
        gameSession.start();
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
        if (gameSession != null) gameSession.stop();
    }

    private void togglePause() {
        paused = !paused;
        if (paused) gameSession.pause(); else gameSession.resume();
        if (paused) {
            appFrame.pauseAudio();
        } else {
            appFrame.resumeAudio();
        }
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
        for (Lane lane : lanes) lane.update(0.016);
        syncSessionTime();
        long songTime = gameSession.getSongTimeMs();
        gameSession.updateMisses();
        gameSession.updateHoldNote();
        syncScore();
        if (currentHp <= 0) {
            completeStage(true);
            return;
        }

        activeNotes.clear();
        long approachMs = 800 + (10 - noteSpeedSetting) * 220L;
        for (Note note : getActiveBeatmapNotes()) {
            if (note.isHold() && note.holding) {
                long remaining = Math.max(0, note.endTimeMs() - songTime);
                activeNotes.add(new FallingNote(note.lane, highwayPanel.getReceptorY(),
                        note.timeMs, remaining, true, true));
            } else if (!note.isResolved() && note.timeMs >= songTime && note.timeMs <= songTime + approachMs) {
                double fraction = 1.0 - (double) (note.timeMs - songTime) / approachMs;
                int top = 24;
                int receptor = highwayPanel.getReceptorY();
                activeNotes.add(new FallingNote(note.lane, top + fraction * (receptor - top),
                        note.timeMs, note.durationMs, note.isHold(), false));
            }
        }
        highwayPanel.repaint();
        if (songTime >= trackLengthMs
                && getActiveBeatmapNotes().stream().allMatch(Note::isResolved)) {
            completeStage(false);
        }
    }

    private void syncSessionTime() {
        if (appFrame.hasLoadedAudio()) {
            gameSession.synchronizeSongTime(appFrame.getAudioPositionMs());
        }
    }

    private List<Note> getActiveBeatmapNotes() {
        return appFrame.hasLoadedAudio() ? beatmapPlayer.getNotes() : gameSession.getBeatmap().getNotes();
    }

    private void showJudgement(Judgement judgement) {
        if (judgement == null) return;
        judgementLabel.setText(judgement.name());
        judgementLabel.setForeground(switch (judgement) {
            case PERFECT -> Theme.CYAN_ACCENT;
            case GREAT -> Theme.STATUS_SUCCESS;
            case GOOD, BAD -> Theme.STATUS_WARNING;
            case MISS -> Theme.STATUS_DANGER;
        });
        syncScore();
        if (currentHp <= 0) completeStage(true);
        highwayPanel.repaint();
    }

    private void syncScore() {
        game.ScoreManager manager = gameSession.getScoreManager();
        score = (int) Math.min(Integer.MAX_VALUE, manager.getScore());
        combo = manager.getCombo();
        maxCombo = manager.getMaxCombo();
        perfectCount = manager.getCount(Judgement.PERFECT);
        greatCount = manager.getCount(Judgement.GREAT);
        goodCount = manager.getCount(Judgement.GOOD) + manager.getCount(Judgement.BAD);
        missCount = manager.getCount(Judgement.MISS);
        int badCount = manager.getCount(Judgement.BAD);
        currentHp = Math.max(0, Math.min(100, 100 - missCount * 12 - badCount * 5
                + perfectCount));
        hpBar.setValue(currentHp);
        hpBar.setString("HP " + currentHp + " / 100");
        hpBar.setForeground(currentHp <= 25 ? Theme.STATUS_DANGER
                : currentHp <= 55 ? Theme.STATUS_WARNING : Theme.STATUS_SUCCESS);
        updateHudLabels();
    }

    private Color getLaneColor(int index) {
        Lane.laneColor laneColor = lanes[index].color;
        return new Color(laneColor.r(), laneColor.g(), laneColor.b());
    }

    private void updateHudLabels() {
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.US);
        scoreLabel.setText(nf.format(score));
        comboLabel.setText(combo + "x");
        accuracyLabel.setText(String.format(Locale.US, "%.2f%%", calculateAccuracy()));
    }

    private double calculateAccuracy() {
        return gameSession == null ? 100.0 : gameSession.getScoreManager().getAccuracyPercent();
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

    private void completeStage(boolean lost) {
        if (gameEnded) return;
        gameEnded = true;
        stopLoop();
        syncScore();

        double acc = calculateAccuracy();
        String grade = lost ? "F" : calculateGrade(acc);
        appFrame.finishGameplay(currentSong, currentDifficulty, score, acc, maxCombo, grade,
                perfectCount, greatCount, goodCount, missCount);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Theme.paintRhythmBackground(g, getWidth(), getHeight());
    }

    private static class FallingNote {
        final int lane;
        double y;
        final long timeMs;
        final long holdDurationMs;
        final boolean hold;
        final boolean holding;

        FallingNote(int lane, double y, long timeMs, long holdDurationMs, boolean hold, boolean holding) {
            this.lane = lane;
            this.y = y;
            this.timeMs = timeMs;
            this.holdDurationMs = holdDurationMs;
            this.hold = hold;
            this.holding = holding;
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

            double progress = gameSession == null ? 0
                    : Math.min(1.0, (double) gameSession.getSongTimeMs() / trackLengthMs);
            g2.setColor(Theme.BG_SURFACE);
            g2.fillRoundRect(startX + 12, 12, highwayW - 24, 6, 6, 6);
            if (progress > 0) {
                int fillW = (int) ((highwayW - 24) * progress);
                g2.setPaint(new GradientPaint(startX, 12, Theme.ELECTRIC_BLUE, startX + highwayW, 12, Theme.CYAN_ACCENT));
                g2.fillRoundRect(startX + 12, 12, fillW, 6, 6, 6);
            }

            for (int i = 0; i < 4; i++) {
                int lx = startX + i * laneW;
                if (lanes[i].pressGlow > 0) {
                    Color c = getLaneColor(i);
                    int glowAlpha = (int) (lanes[i].pressGlow * 90);
                    g2.setPaint(new GradientPaint(lx, receptorY - 180,
                            new Color(c.getRed(), c.getGreen(), c.getBlue(), 0),
                            lx, receptorY, new Color(c.getRed(), c.getGreen(), c.getBlue(), glowAlpha)));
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
                Color c = getLaneColor(i);

                int receptorAlpha = lanes[i].press ? 255 : (int) (70 + lanes[i].pressGlow * 100);
                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), receptorAlpha));
                g2.fillOval(cx - r, receptorY - r, r * 2, r * 2);

                g2.setColor(c);
                g2.setStroke(new BasicStroke(2.0f));
                g2.drawOval(cx - r, receptorY - r, r * 2, r * 2);

                String keyText = LANE_KEYS[i];
                int tx = cx - fm.stringWidth(keyText) / 2;
                int ty = receptorY + r + 24;
                g2.setColor(lanes[i].press ? Theme.TEXT_PRIMARY : Theme.TEXT_SECONDARY);
                g2.drawString(keyText, tx, ty);
            }

            for (FallingNote note : activeNotes) {
                int nx = startX + note.lane * laneW + 12;
                int nw = laneW - 24;
                int nh = 20;
                int ny = (int) note.y - nh / 2;
                Color c = getLaneColor(note.lane);

                if (note.hold) {
                    long approachMs = 800 + (10 - noteSpeedSetting) * 220L;
                    int holdHeight = (int) Math.min(receptorY - 28,
                            (double) note.holdDurationMs / approachMs * (receptorY - 24));
                    int holdTop = note.holding ? receptorY - holdHeight : ny - holdHeight;
                    g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 110));
                    g2.fillRoundRect(nx + nw / 3, holdTop, Math.max(8, nw / 3),
                            Math.max(8, holdHeight), 8, 8);
                }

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
