package UI;

import UI.screen.GamePlayPanel;
import UI.screen.ImportSongPanel;
import UI.screen.MainMenuPanel;
import UI.screen.ResultPanel;
import UI.screen.SettingsPanel;
import UI.screen.SongSelectionPanel;

import java.awt.CardLayout;
import java.awt.Dimension;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Main application window for Rhythm Pulse.
 * Uses a single JFrame with CardLayout to manage navigation between all screens.
 */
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

    public AppFrame() {
        setTitle("Rhythm Pulse");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        cardLayout = new CardLayout();
        cardContainer = new JPanel(cardLayout);
        cardContainer.setPreferredSize(new Dimension(DEFAULT_WIDTH, DEFAULT_HEIGHT));

        mainMenuPanel = new MainMenuPanel(this);
        settingsPanel = new SettingsPanel(this);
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

    public void importNewSong(SongSelectionPanel.SongData song) {
        if (song != null) {
            songSelectionPanel.addSong(song);
            songSelectionPanel.selectSong(song);
        }
        showSongSelection();
    }

    public void showResult(SongSelectionPanel.SongData song, String difficulty,
                           int score, double accuracy, int maxCombo, String grade,
                           int perfect, int great, int good, int miss) {
        resultPanel.setResultData(song, difficulty, score, accuracy, maxCombo, grade,
                perfect, great, good, miss);
        cardLayout.show(cardContainer, SCREEN_RESULT);
    }

    public void launchSampleGameplay(SongSelectionPanel.SongData song, String difficulty) {
        if (song == null) {
            showSongSelection();
            return;
        }
        cardLayout.show(cardContainer, SCREEN_GAMEPLAY);
    }

    public void finishGameplay(SongSelectionPanel.SongData song, String difficulty,
                               int score, double accuracy, int maxCombo, String grade,
                               int perfect, int great, int good, int miss) {
        if (song != null && "Hard".equalsIgnoreCase(difficulty)) {
            songSelectionPanel.markHardCompleted(song.getTitle());
        }
        showResult(song, difficulty, score, accuracy, maxCombo, grade, perfect, great, good, miss);
    }

    public void retryCurrentSong(SongSelectionPanel.SongData song, String difficulty) {
        if (song == null) {
            showSongSelection();
        } else {
            launchSampleGameplay(song, difficulty);
        }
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

    public static void main(String[] args) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                AppFrame frame = new AppFrame();
                frame.setVisible(true);
            }
        });
    }
}
