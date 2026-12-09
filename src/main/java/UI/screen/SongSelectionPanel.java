package UI.screen;

import UI.AppFrame;
import UI.Theme;
import models.Song;
import models.SongGroup;
import storage.SongStorage;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;

public class SongSelectionPanel extends JPanel {

    public static final String[] DIFFICULTIES = {"Easy", "Medium", "Hard", "Extreme"};

    private final AppFrame appFrame;
    private final SongGroup songGroup = new SongGroup();
    private final List<SongItemCard> songCards = new ArrayList<SongItemCard>();

    private JPanel songListContainer;
    private Song selectedSong;
    private String selectedDifficulty = "Medium";

    private CoverArtPanel detailCoverPanel;
    private JLabel detailTitleLabel;
    private JLabel detailArtistLabel;
    private JLabel detailMetaLabel;
    private JLabel difficultyHintLabel;
    private final List<JButton> difficultyButtons = new ArrayList<JButton>();
    private JButton playButton;

    public SongSelectionPanel(AppFrame appFrame) {
        this.appFrame = appFrame;
        setLayout(new BorderLayout(20, 14));
        setOpaque(false);
        setBorder(Theme.createPadding(24, 36, 24, 36));

        add(buildHeaderSection(), BorderLayout.NORTH);
        add(buildMainContentSection(), BorderLayout.CENTER);
        add(buildFooterSection(), BorderLayout.SOUTH);

        loadSampleSongs();
        loadSavedSongs();
        if (!songGroup.getSongs().isEmpty()) {
            selectSong(songGroup.getSongs().get(0));
        }
    }

    private JPanel buildHeaderSection() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);

        JPanel titleStack = new JPanel();
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));
        titleStack.setOpaque(false);

        titleStack.add(Theme.createTitleLabel("SELECT TRACK"));
        titleStack.add(Box.createVerticalStrut(4));
        titleStack.add(Theme.createSubtitleLabel("Choose a song and difficulty to begin"));

        header.add(titleStack, BorderLayout.WEST);
        return header;
    }

    private JPanel buildMainContentSection() {
        JPanel content = new JPanel(new GridLayout(1, 2, 22, 0));
        content.setOpaque(false);

        content.add(buildSongListPanel());
        content.add(buildSongDetailPanel());
        return content;
    }

    private JPanel buildSongListPanel() {
        JPanel wrapper = Theme.createRoundedPanel(new Color(20, 25, 46, 200), Theme.BORDER_SUBTLE, Theme.RADIUS_CARD);
        wrapper.setLayout(new BorderLayout(0, 10));
        wrapper.setBorder(Theme.createPadding(14, 14, 14, 14));

        JLabel listHeader = Theme.createSectionLabel("AVAILABLE SONGS");
        wrapper.add(listHeader, BorderLayout.NORTH);

        songListContainer = new JPanel();
        songListContainer.setLayout(new BoxLayout(songListContainer, BoxLayout.Y_AXIS));
        songListContainer.setOpaque(false);

        JScrollPane scrollPane = new JScrollPane(songListContainer);
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        Theme.styleScrollPane(scrollPane);

        wrapper.add(scrollPane, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel buildSongDetailPanel() {
        JPanel detailCard = Theme.createCardPanel();
        detailCard.setLayout(new BorderLayout(0, 16));
        detailCard.setBorder(Theme.createPadding(22, 22, 22, 22));

        JPanel topInfo = new JPanel(new BorderLayout(16, 0));
        topInfo.setOpaque(false);

        detailCoverPanel = new CoverArtPanel(Theme.NEON_PURPLE, Theme.ELECTRIC_BLUE);
        detailCoverPanel.setPreferredSize(new Dimension(112, 112));

        JPanel textInfo = new JPanel();
        textInfo.setLayout(new BoxLayout(textInfo, BoxLayout.Y_AXIS));
        textInfo.setOpaque(false);

        detailTitleLabel = Theme.createTitleLabel("Song Title");
        detailTitleLabel.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 22));
        detailArtistLabel = Theme.createSubtitleLabel("Artist");
        detailMetaLabel = Theme.createMutedLabel("Duration • BPM");

        textInfo.add(detailTitleLabel);
        textInfo.add(Box.createVerticalStrut(6));
        textInfo.add(detailArtistLabel);
        textInfo.add(Box.createVerticalStrut(10));
        textInfo.add(detailMetaLabel);

        topInfo.add(detailCoverPanel, BorderLayout.WEST);
        topInfo.add(textInfo, BorderLayout.CENTER);

        JPanel diffSection = new JPanel();
        diffSection.setLayout(new BoxLayout(diffSection, BoxLayout.Y_AXIS));
        diffSection.setOpaque(false);

        JLabel diffHeader = Theme.createSectionLabel("SELECT DIFFICULTY");
        diffHeader.setAlignmentX(LEFT_ALIGNMENT);
        diffSection.add(diffHeader);
        diffSection.add(Box.createVerticalStrut(10));

        JPanel diffGrid = new JPanel(new GridLayout(2, 2, 10, 10));
        diffGrid.setOpaque(false);
        diffGrid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 108));
        diffGrid.setAlignmentX(LEFT_ALIGNMENT);

        for (final String diff : DIFFICULTIES) {
            JButton btn = createDifficultyButton(diff);
            difficultyButtons.add(btn);
            diffGrid.add(btn);
        }

        diffSection.add(diffGrid);
        diffSection.add(Box.createVerticalStrut(12));

        difficultyHintLabel = Theme.createMutedLabel("");
        difficultyHintLabel.setAlignmentX(LEFT_ALIGNMENT);
        diffSection.add(difficultyHintLabel);

        JPanel tipBox = Theme.createRoundedPanel(Theme.BG_SURFACE, Theme.BORDER_SUBTLE, 10);
        tipBox.setLayout(new BorderLayout());
        tipBox.setBorder(Theme.createPadding(10, 14, 10, 14));
        JLabel tipLabel = Theme.createMutedLabel(
                "Tip: Complete Hard difficulty on a track to unlock Extreme mode.");
        tipBox.add(tipLabel, BorderLayout.CENTER);

        detailCard.add(topInfo, BorderLayout.NORTH);
        detailCard.add(diffSection, BorderLayout.CENTER);
        detailCard.add(tipBox, BorderLayout.SOUTH);
        return detailCard;
    }

    private JButton createDifficultyButton(final String difficulty) {
        JButton button = Theme.createSecondaryButton(difficulty.toUpperCase());
        button.setPreferredSize(new Dimension(140, 44));
        button.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if ("Extreme".equals(difficulty) && selectedSong != null && !selectedSong.isExtremeUnlocked()) {
                    difficultyHintLabel.setForeground(Theme.STATUS_WARNING);
                    difficultyHintLabel.setText("LOCKED: Complete Hard difficulty on \"" + selectedSong.getTitle() + "\" first.");
                    return;
                }
                selectedDifficulty = difficulty;
                refreshDifficultyUI();
            }
        });
        return button;
    }

    private JPanel buildFooterSection() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);

        JButton backButton = Theme.createSecondaryButton("BACK");
        backButton.setPreferredSize(new Dimension(140, 44));
        backButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showMainMenu();
            }
        });

        JButton importButton = Theme.createAccentButton("IMPORT SONG", Theme.NEON_PURPLE);
        importButton.setPreferredSize(new Dimension(170, 44));
        importButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                appFrame.showImportSong();
            }
        });

        playButton = Theme.createPrimaryButton("PLAY");
        playButton.setPreferredSize(new Dimension(180, 44));
        playButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (selectedSong != null) {
                    appFrame.launchSampleGameplay(selectedSong, selectedDifficulty);
                }
            }
        });

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        left.setOpaque(false);
        left.add(backButton);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(importButton);
        right.add(playButton);

        footer.add(left, BorderLayout.WEST);
        footer.add(right, BorderLayout.EAST);
        return footer;
    }

    private void loadSampleSongs() {
        addSong(new Song("Jingle Bells", "Traditional", "03:42", "Lv. 3 - 9", 177,
                Theme.ELECTRIC_BLUE, Theme.CYAN_ACCENT,
                Path.of("data", "audio", "jingle_bells.mp3").toAbsolutePath().toString()));
        addSong(new Song("Set Fire to the Rain", "Adele", "02:30", "Lv. 2 - 8", 162,
                Theme.NEON_PURPLE, Theme.NEON_PINK,
                Path.of("data", "audio", "set_fire_to_the_rain.mp3").toAbsolutePath().toString()));
        addSong(new Song("I Wanna Be Yours", "Arctic Monkeys", "05:28", "Lv. 4 - 10", 71,
                Theme.CYAN_ACCENT, Theme.ELECTRIC_BLUE,
                Path.of("data", "audio", "i_wanna_be_yours.mp3").toAbsolutePath().toString()));
        addSong(new Song("Photograph", "Ed Sheeran", "02:33", "Lv. 5 - 11", 177,
                Theme.NEON_PINK, Theme.NEON_PURPLE,
                Path.of("data", "audio", "photograph.mp3").toAbsolutePath().toString()));
    }

    private void loadSavedSongs() {
        try {
            for (Song savedSong : new SongStorage().load()) {
                Song existing = findSongByAudioPath(savedSong.getAudioPath());
                if (existing == null) {
                    addSong(savedSong);
                } else {
                    existing.setBpm(savedSong.getBpm());
                    existing.setDuration(savedSong.getDuration());
                    existing.setExtremeUnlocked(savedSong.isExtremeUnlocked());
                }
            }
        } catch (java.io.IOException ex) {
            javax.swing.JOptionPane.showMessageDialog(this,
                    "Saved songs could not be loaded: " + ex.getMessage(),
                    "Library Storage Error", javax.swing.JOptionPane.WARNING_MESSAGE);
        }
    }

    public void addSong(Song song) {
        songGroup.add(song);
        SongItemCard card = new SongItemCard(song);
        songCards.add(card);
        songListContainer.add(card);
        songListContainer.add(Box.createVerticalStrut(10));
        songListContainer.revalidate();
        songListContainer.repaint();
    }

    public List<Song> getSongs() {
        return songGroup.getSongs();
    }

    private Song findSongByAudioPath(String audioPath) {
        if (audioPath == null) return null;
        for (Song song : songGroup.getSongs()) {
            if (audioPath.equals(song.getAudioPath())) return song;
        }
        return null;
    }

    public void refreshSongMetadata(Song song) {
        if (selectedSong == song) {
            detailMetaLabel.setText("Duration: " + song.getDuration() + "   •   "
                    + song.getBpm() + " BPM   •   " + song.getDifficultyRange());
        }
        for (SongItemCard card : songCards) {
            if (card.getSong() == song) card.refreshMetadata();
        }
    }

    public void selectSong(Song song) {
        this.selectedSong = song;

        if ("Extreme".equals(selectedDifficulty) && !song.isExtremeUnlocked()) {
            selectedDifficulty = "Hard";
        }

        for (SongItemCard card : songCards) {
            card.setSelected(card.getSong() == song);
        }

        detailCoverPanel.setColors(song.getPrimaryColor(), song.getSecondaryColor());
        detailTitleLabel.setText(song.getTitle());
        detailArtistLabel.setText(song.getArtist());
        detailMetaLabel.setText("Duration: " + song.getDuration()
                + "   •   " + song.getBpm() + " BPM   •   " + song.getDifficultyRange());

        refreshDifficultyUI();
    }

    public void markHardCompleted(String songTitle) {
        for (Song song : songGroup.getSongs()) {
            if (song.getTitle().equals(songTitle)) {
                song.setExtremeUnlocked(true);
                if (song == selectedSong) {
                    refreshDifficultyUI();
                }
                break;
            }
        }
    }

    private void refreshDifficultyUI() {
        boolean extremeUnlocked = selectedSong != null && selectedSong.isExtremeUnlocked();

        for (int i = 0; i < DIFFICULTIES.length; i++) {
            String diff = DIFFICULTIES[i];
            JButton btn = difficultyButtons.get(i);
            boolean isSelected = diff.equals(selectedDifficulty);

            if ("Extreme".equals(diff) && !extremeUnlocked) {
                btn.setText("EXTREME [LOCKED]");
                btn.setForeground(Theme.TEXT_MUTED);
            } else {
                btn.setText(isSelected ? "> " + diff.toUpperCase() + " <" : diff.toUpperCase());
                btn.setForeground(isSelected ? Theme.CYAN_ACCENT : Theme.TEXT_PRIMARY);
            }
            btn.repaint();
        }

        if (!extremeUnlocked) {
            difficultyHintLabel.setForeground(Theme.TEXT_MUTED);
            difficultyHintLabel.setText("Extreme is locked. Complete Hard difficulty to unlock it.");
        } else {
            difficultyHintLabel.setForeground(Theme.STATUS_SUCCESS);
            difficultyHintLabel.setText("All difficulties unlocked! Selected: " + selectedDifficulty);
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Theme.paintRhythmBackground(g, getWidth(), getHeight());
    }

    private class SongItemCard extends JPanel {
        private final Song song;
        private JLabel durationLabel;
        private boolean selected = false;
        private boolean hovered = false;

        public SongItemCard(final Song song) {
            this.song = song;
            setLayout(new BorderLayout(12, 0));
            setOpaque(false);
            setBorder(Theme.createPadding(10, 12, 10, 14));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 78));
            setPreferredSize(new Dimension(380, 78));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            CoverArtPanel cover = new CoverArtPanel(song.getPrimaryColor(), song.getSecondaryColor());
            cover.setPreferredSize(new Dimension(56, 56));

            JPanel infoPanel = new JPanel();
            infoPanel.setLayout(new BoxLayout(infoPanel, BoxLayout.Y_AXIS));
            infoPanel.setOpaque(false);

            JLabel titleLabel = Theme.createBodyLabel(song.getTitle());
            titleLabel.setFont(Theme.FONT_BODY_BOLD);
            JLabel artistLabel = Theme.createMutedLabel(song.getArtist());

            infoPanel.add(titleLabel);
            infoPanel.add(Box.createVerticalStrut(4));
            infoPanel.add(artistLabel);

            JPanel rightMeta = new JPanel();
            rightMeta.setLayout(new BoxLayout(rightMeta, BoxLayout.Y_AXIS));
            rightMeta.setOpaque(false);

            durationLabel = new JLabel(song.getDuration(), SwingConstants.RIGHT);
            durationLabel.setFont(Theme.FONT_BODY_BOLD);
            durationLabel.setForeground(Theme.CYAN_ACCENT);
            durationLabel.setAlignmentX(RIGHT_ALIGNMENT);

            JLabel diffLabel = new JLabel(song.getDifficultyRange(), SwingConstants.RIGHT);
            diffLabel.setFont(Theme.FONT_SMALL);
            diffLabel.setForeground(Theme.TEXT_SECONDARY);
            diffLabel.setAlignmentX(RIGHT_ALIGNMENT);

            rightMeta.add(durationLabel);
            rightMeta.add(Box.createVerticalStrut(4));
            rightMeta.add(diffLabel);

            add(cover, BorderLayout.WEST);
            add(infoPanel, BorderLayout.CENTER);
            add(rightMeta, BorderLayout.EAST);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    selectSong(song);
                }
            });
        }

        public Song getSong() { return song; }

        public void refreshMetadata() { durationLabel.setText(song.getDuration()); }

        public void setSelected(boolean selected) {
            this.selected = selected;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D rect = new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 12, 12);

            Color bg = selected ? Theme.BG_CARD_HOVER : (hovered ? new Color(31, 39, 69) : Theme.BG_CARD);
            g2.setColor(bg);
            g2.fill(rect);

            g2.setColor(selected ? Theme.CYAN_ACCENT : (hovered ? Theme.ELECTRIC_BLUE : Theme.BORDER_SUBTLE));
            g2.setStroke(new BasicStroke(selected ? 2.0f : 1.2f));
            g2.draw(rect);

            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class CoverArtPanel extends JPanel {
        private Color primary;
        private Color secondary;

        public CoverArtPanel(Color primary, Color secondary) {
            this.primary = primary;
            this.secondary = secondary;
            setOpaque(false);
        }

        public void setColors(Color primary, Color secondary) {
            this.primary = primary;
            this.secondary = secondary;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D rect = new RoundRectangle2D.Float(0, 0, w, h, 12, 12);
            g2.setPaint(new GradientPaint(0, 0, primary, w, h, secondary));
            g2.fill(rect);

            g2.setColor(new Color(255, 255, 255, 210));
            int bars = 5;
            int barW = Math.max(3, w / 12);
            int gap = Math.max(3, w / 14);
            int totalW = bars * barW + (bars - 1) * gap;
            int startX = (w - totalW) / 2;
            double[] heights = {0.35, 0.72, 0.52, 0.85, 0.42};
            for (int i = 0; i < bars; i++) {
                int bh = (int) (h * heights[i] * 0.65);
                int bx = startX + i * (barW + gap);
                int by = (h - bh) / 2;
                g2.fillRoundRect(bx, by, barW, bh, barW, barW);
            }

            g2.dispose();
        }
    }
}
