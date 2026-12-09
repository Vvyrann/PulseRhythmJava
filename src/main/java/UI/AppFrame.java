package UI;

import UI.screen.GamePlayPanel;
import UI.screen.ImportSongPanel;
import UI.screen.MainMenuPanel;
import UI.screen.ResultPanel;
import UI.screen.SettingsPanel;
import UI.screen.SongSelectionPanel;
import models.Song;
import models.Settings;
import storage.SongStorage;
import audio.BeatmapPlayer;
import game.Beatmap;
import game.BeatmapGenerator;
import game.GameSession;

import java.awt.CardLayout;
import java.awt.Dimension;
import javax.swing.JFrame;
import javax.swing.JPanel;
import java.nio.file.Path;

public class AppFrame extends JFrame {

    public static final String SCREEN_MAIN_MENU = "MAIN_MENU";
    public static final String SCREEN_SETTINGS = "SETTINGS";
    public static final String SCREEN_SONG_SELECTION = "SONG_SELECTION";
    public static final String SCREEN_IMPORT_SONG = "IMPORT_SONG";
    public static final String SCREEN_GAMEPLAY = "GAMEPLAY";
    public static final String SCREEN_RESULT = "RESULT";

    private static final int DEFAULT_WIDTH = 1024;
    private static final int DEFAULT_HEIGHT = 720;

    private final CardLayout cardLayout;
    private final JPanel cardContainer;

    private final MainMenuPanel mainMenuPanel;
    private final SettingsPanel settingsPanel;
    private final SongSelectionPanel songSelectionPanel;
    private final ImportSongPanel importSongPanel;
    private final GamePlayPanel gamePlayPanel;
    private final ResultPanel resultPanel;
    private final BeatmapPlayer beatmapPlayer = new BeatmapPlayer();
    private boolean audioLoaded;
    private final Settings settings = new Settings();
    private final SongStorage songStorage = new SongStorage();
    private long currentTrackLengthMs;

    public AppFrame() {
        setTitle("Rhythm Pulse");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        cardLayout = new CardLayout();
        cardContainer = new JPanel(cardLayout);
        cardContainer.setPreferredSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT));

        mainMenuPanel = new MainMenuPanel(this);
        settingsPanel = new SettingsPanel(this, settings);
        songSelectionPanel = new SongSelectionPanel(this);
        importSongPanel = new ImportSongPanel(this);
        gamePlayPanel = new GamePlayPanel(this);
        resultPanel = new ResultPanel(this);

        cardContainer.add(mainMenuPanel, SCREEN_MAIN_MENU);
        cardContainer.add(settingsPanel, SCREEN_SETTINGS);
        cardContainer.add(songSelectionPanel, SCREEN_SONG_SELECTION);
        cardContainer.add(importSongPanel, SCREEN_IMPORT_SONG);
        cardContainer.add(gamePlayPanel, SCREEN_GAMEPLAY);
        cardContainer.add(resultPanel, SCREEN_RESULT);

        setContentPane(cardContainer);
        pack();
        setLocationRelativeTo(null);

        showMainMenu();
    }

    public void showMainMenu() {
        cardLayout.show(cardContainer, SCREEN_MAIN_MENU);
    }

    public void showSettings() {
        cardLayout.show(cardContainer, SCREEN_SETTINGS);
    }

    public void showSongSelection() {
        cardLayout.show(cardContainer, SCREEN_SONG_SELECTION);
    }

    public void showImportSong() {
        cardLayout.show(cardContainer, SCREEN_IMPORT_SONG);
    }

    public void importNewSong(Song song) {
        if (song != null) {
            songSelectionPanel.addSong(song);
            try {
                songStorage.save(songSelectionPanel.getSongs());
            } catch (java.io.IOException ex) {
                javax.swing.JOptionPane.showMessageDialog(this,
                        "Song was added for this session but could not be saved: " + ex.getMessage(),
                        "Library Storage Error", javax.swing.JOptionPane.WARNING_MESSAGE);
            }
            songSelectionPanel.selectSong(song);
        }
        showSongSelection();
    }

    public void showResult(Song song, String difficulty,
                           int score, double accuracy, int maxCombo, String grade,
                           int perfect, int great, int good, int miss) {
        resultPanel.setResultData(song, difficulty, score, accuracy, maxCombo, grade,
                perfect, great, good, miss);
        cardLayout.show(cardContainer, SCREEN_RESULT);
    }

    public void launchSampleGameplay(Song song, String difficulty) {
        if (song == null) {
            showSongSelection();
            return;
        }
        beatmapPlayer.stop();
        beatmapPlayer.close();
        audioLoaded = false;
        long analyzedDuration = BeatmapGenerator.getAnalyzedDurationMs(song);
        currentTrackLengthMs = analyzedDuration > 0 ? analyzedDuration : parseDurationMs(song.getDuration());
        if (currentTrackLengthMs <= 0) currentTrackLengthMs = parseDurationMs(song.getDuration());
        Beatmap beatmap = BeatmapGenerator.generate(song, difficulty, currentTrackLengthMs);
        if (song.getAudioPath() != null) {
            try {
                beatmapPlayer.loadBeatmap(beatmap);
                long decodedDuration = beatmapPlayer.getLengthMs();
                if (decodedDuration > 0) {
                    if (Math.abs(decodedDuration - currentTrackLengthMs) > 100) {
                        currentTrackLengthMs = decodedDuration;
                        beatmap = BeatmapGenerator.generate(song, difficulty, currentTrackLengthMs);
                        beatmapPlayer.setBeatmap(beatmap);
                    }
                    audioLoaded = true;
                }
            } catch (Exception ex) {
                beatmapPlayer.close();
                javax.swing.JOptionPane.showMessageDialog(this,
                        "Could not play this audio file: " + ex.getMessage(),
                        "Audio Error", javax.swing.JOptionPane.ERROR_MESSAGE);
                return;
            }
        }
        song.setBpm((int) Math.round(beatmap.getBpm()));
        song.setDuration(formatDuration(currentTrackLengthMs));
        songSelectionPanel.refreshSongMetadata(song);
        if (audioLoaded) beatmapPlayer.play();
        cardLayout.show(cardContainer, SCREEN_GAMEPLAY);
        gamePlayPanel.startSong(song, difficulty, new GameSession(beatmap), beatmapPlayer,
                currentTrackLengthMs, settingsPanel.getNoteSpeed());
    }

    public void finishGameplay(Song song, String difficulty,
                               int score, double accuracy, int maxCombo, String grade,
                               int perfect, int great, int good, int miss) {
        stopAudio();
        if (song != null && "Hard".equalsIgnoreCase(difficulty) && !"F".equalsIgnoreCase(grade)) {
            songSelectionPanel.markHardCompleted(song.getTitle());
            try {
                songStorage.save(songSelectionPanel.getSongs());
            } catch (java.io.IOException ex) {
                javax.swing.JOptionPane.showMessageDialog(this,
                        "Extreme unlock could not be saved: " + ex.getMessage(),
                        "Library Storage Error", javax.swing.JOptionPane.WARNING_MESSAGE);
            }
        }
        showResult(song, difficulty, score, accuracy, maxCombo, grade, perfect, great, good, miss);
    }

    public void retryCurrentSong(Song song, String difficulty) {
        if (song == null) {
            showSongSelection();
        } else {
            launchSampleGameplay(song, difficulty);
        }
    }

    public void pauseAudio() { if (audioLoaded) beatmapPlayer.pause(); }
    public void resumeAudio() { if (audioLoaded) beatmapPlayer.resume(); }
    public void stopAudio() {
        beatmapPlayer.stop();
        beatmapPlayer.close();
        audioLoaded = false;
    }
    public boolean hasLoadedAudio() { return audioLoaded; }
    public long getAudioPositionMs() { return audioLoaded ? beatmapPlayer.getPositionMs() : 0; }
    private long parseDurationMs(String duration) {
        try {
            String[] parts = duration.split(":");
            return (Long.parseLong(parts[0]) * 60 + Long.parseLong(parts[1])) * 1000;
        } catch (RuntimeException ex) {
            return 200_000;
        }
    }

    private String formatDuration(long durationMs) {
        long totalSeconds = Math.max(0, durationMs / 1000);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    public void applyDisplaySettings(String resolutionOption, boolean fullscreen) {
        if (fullscreen) {
            setExtendedState(JFrame.MAXIMIZED_BOTH);
            return;
        }

        setExtendedState(JFrame.NORMAL);
        int width = DEFAULT_WIDTH;
        int height = DEFAULT_HEIGHT;

        if (resolutionOption != null) {
            if (resolutionOption.startsWith("1280")) {
                width = 1280;
                height = 800;
            } else if (resolutionOption.startsWith("1366")) {
                width = 1366;
                height = 768;
            }
        }

        cardContainer.setPreferredSize(new Dimension(width, height));
        pack();
        setLocationRelativeTo(null);
    }

}
