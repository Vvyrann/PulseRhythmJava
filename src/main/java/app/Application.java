package app;

import audio.AudioDecoder;
import audio.AudioManager;
import audio.PcmBuffer;
import game.*;
import importer.BeatmapImporter;
import input.InputManager;
import models.PlayerStats;
import models.Settings;
import models.SongGroup;
import storage.*;
import ui.GameRenderer;
import ui.Theme;
import ui.screens.*;
import ui.screens.ToastLayer.Kind;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Composition root and navigator. Owns the services (storage, audio, game, library, importer),
 * the window, the screen stack and the overlay layers. All UI work happens on the EDT; anything
 * slow (decoding, synthesis, importing) runs on the background executor.
 */
public final class Application {
    public static final String TITLE = "title", SONGS = "songs", DIFF = "diff", SETTINGS = "settings", STATS = "stats",
            GAME = "game", CALIB = "calib";

    public record PlayRequest(SongGroup group, SongGroup.Diff chart, String difficultyId, Mods mods, boolean practice) {}

    public final StorageManager storage;
    public final Settings settings;
    public final AudioManager audio;
    public final Game game;
    public final InputManager input;
    public final SongLibrary library;
    public final BeatmapImporter importer;
    public final CalibrationController calibration;
    private final GameLoop loop;

    private final ExecutorService bg = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "pulse-worker"); t.setDaemon(true); return t;
    });

    private JFrame frame;
    private final CardLayout cards = new CardLayout();
    private final JPanel cardHost = new JPanel(cards);
    private volatile String current = TITLE;
    private final java.util.Map<String, Screen> screens = new java.util.HashMap<>();
    private TitleScreen title; private SongSelectScreen songs; private DifficultyScreen difficulty; private SettingsScreen settingsScreen;
    private StatsScreen stats; private GameplayPanel gameplay; private CalibrationPanel calibPanel;
    private PauseOverlay pause; private ResultsOverlay results; private ToastLayer toasts; private BusyOverlay busy;
    private Runnable settingsBack = () -> show(TITLE);
    private PlayRequest lastRequest;
    private boolean lastReplay;
    private volatile String previewId;
    private final AtomicInteger previewToken = new AtomicInteger();
    private PcmBuffer menuTheme;
    private boolean menuThemePlaying;
    private final javax.swing.Timer bgTimer;
    private final GameRenderer bgRenderer = new GameRenderer();
    private final long startNano = System.nanoTime();
    private boolean shuttingDown;

    // ---- fullscreen state
    private boolean fullscreen;
    private Rectangle windowedBounds;
    private volatile boolean modeSwitching;     // suppresses focus-loss auto-pause while the window is being rebuilt

    public Application() throws Exception {
        Path dir = AppPaths.dataDir();
        storage = new StorageManager(dir);
        settings = storage.settings();
        audio = new AudioManager(settings);
        game = new Game(settings, storage, audio);
        input = new InputManager(settings);
        BeatmapLoader builtIn = new BeatmapLoader();
        ImportedSongStorage imported = new ImportedSongStorage(dir);
        library = new SongLibrary(builtIn, imported, audio::prepare);
        importer = new BeatmapImporter(imported, this::confirmOverwrite);
        calibration = new CalibrationController(audio, input, settings);
        loop = new GameLoop(game, () -> { if (GAME.equals(current)) gameplay.repaint(); });
        bgTimer = new javax.swing.Timer(33, e -> {
            if (!GAME.equals(current) && !CALIB.equals(current) && frame != null && frame.isShowing()) frame.getContentPane().repaint();
        });
    }

    // ------------------------------------------------------------------ accessors for screens
    public JFrame frame() { return frame; }
    public double scale() { return settings.largeUI ? 1.2 : 1.0; }
    public boolean isCurrent(String screen) { return screen.equals(current); }
    public String previewingId() { return audio.hasPreview() ? previewId : null; }
    public void background(Runnable r) { bg.execute(() -> { try { r.run(); } catch (Throwable t) { System.err.println("[worker] " + t); } }); }

    // ------------------------------------------------------------------ startup
    public void start() {
        frame = new JFrame("PULSE // Rhythm");
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.setIconImage(appIcon());
        frame.setMinimumSize(new Dimension(1000, 640));

        title = new TitleScreen(this); songs = new SongSelectScreen(this); difficulty = new DifficultyScreen(this);
        settingsScreen = new SettingsScreen(this); stats = new StatsScreen(this); gameplay = new GameplayPanel(this);
        calibPanel = new CalibrationPanel(this);
        screens.put(TITLE, title); screens.put(SONGS, songs); screens.put(DIFF, difficulty); screens.put(SETTINGS, settingsScreen);
        screens.put(STATS, stats); screens.put(GAME, gameplay); screens.put(CALIB, calibPanel);
        cardHost.setOpaque(false);
        cardHost.add(title, TITLE); cardHost.add(songs, SONGS); cardHost.add(difficulty, DIFF); cardHost.add(settingsScreen, SETTINGS);
        cardHost.add(stats, STATS); cardHost.add(gameplay, GAME); cardHost.add(calibPanel, CALIB);

        pause = new PauseOverlay(() -> game.togglePause(), this::retry, this::settingsFromPause, () -> leaveGame(SONGS), () -> leaveGame(TITLE));
        results = new ResultsOverlay(new ResultsOverlay.Actions() {
            @Override public void retry() { Application.this.retry(); }
            @Override public void watchReplay() { Application.this.watchReplay(); }
            @Override public void songSelect() { leaveGame(SONGS); }
            @Override public void mainMenu() { leaveGame(TITLE); }
        });
        toasts = new ToastLayer();
        busy = new BusyOverlay();

        Root root = new Root();
        root.add(busy); root.add(toasts); root.add(results); root.add(pause); root.add(cardHost);
        frame.setContentPane(root);
        frame.setTransferHandler(new DropHandler());

        input.setLaneSink((lane, down, nano) -> { if (GAME.equals(current)) game.submitLane(lane, down, nano); });
        input.setOnEscape(() -> SwingUtilities.invokeLater(this::onEscape));
        input.setOnToggleFullscreen(() -> SwingUtilities.invokeLater(this::toggleFullscreen));
        input.setOnToggleFps(() -> SwingUtilities.invokeLater(gameplay::toggleFps));
        input.installGlobalKeyDispatch();
        calibration.onDone = d -> SwingUtilities.invokeLater(() -> {
            settingsScreen.refreshOffset();
            if (!d.cancelled()) toast("Calibration complete: hit offset set to " + (d.offsetMs() > 0 ? "+" : "") + d.offsetMs() + " ms", Kind.SUCCESS);
            openSettings(settingsBack);
        });

        game.setListener(new Game.Listener() {
            @Override public void onFinish(ScoreManager.Result r) { SwingUtilities.invokeLater(() -> showResults(r)); }
            @Override public void onAchievementUnlocked(Achievements.Achievement a) { SwingUtilities.invokeLater(() -> toastAchievement(a)); }
            @Override public void onScreenShake() { gameplay.renderer().shake(); }
            @Override public void onPauseChange(boolean paused) { SwingUtilities.invokeLater(() -> pause.setVisible(paused && GAME.equals(current))); }
            @Override public void onError(Throwable t) { SwingUtilities.invokeLater(() -> toast("Game error: " + t.getMessage(), Kind.ERROR)); }
            @Override public void onCountdown(String label, boolean isGo) { gameplay.showCountdown(label, isGo); }
        });

        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { quit(); }
            @Override public void windowDeactivated(WindowEvent e) { if (!modeSwitching) autoPause(); }
            @Override public void windowIconified(WindowEvent e) { if (!modeSwitching) autoPause(); }
        });

        windowedBounds = defaultWindowedBounds();
        frame.setBounds(windowedBounds);
        show(TITLE);
        if (Boolean.getBoolean("pulse.windowed")) frame.setVisible(true);
        else enterFullscreen();        // launches fullscreen by default (--windowed to opt out)
        bgTimer.start();
        loop.start();

        background(this::initAudioAndTheme);
        for (String w : storage.takeLoadWarnings()) toast(w, Kind.ERROR);
        for (String w : library.importedStorage().takeWarnings()) toast(w, Kind.ERROR);
    }

    private void initAudioAndTheme() {
        try {
            audio.init();
            if (!audio.hardwareClock()) SwingUtilities.invokeLater(() -> toast(
                    "No audio output device was found, so PULSE is running without sound. Details are on Settings > Audio.", Kind.ERROR));
        } catch (Throwable t) {
            SwingUtilities.invokeLater(() -> toast("Audio could not be started: " + t.getMessage(), Kind.ERROR));
        }
        try { menuTheme = AudioDecoderHolder.theme(); } catch (Throwable t) { System.err.println("[audio] menu theme unavailable: " + t); }
        SwingUtilities.invokeLater(this::syncMenuTheme);
    }

    /** Loads the bundled menu theme resource off the EDT. */
    private static final class AudioDecoderHolder {
        static PcmBuffer theme() throws Exception { return AudioDecoder.decodeResource("/assets/audio/menu-theme.mp3"); }
    }

    private void syncMenuTheme() {
        boolean want = TITLE.equals(current) && menuTheme != null;
        if (want && !menuThemePlaying) { audio.startMenuTheme(menuTheme); menuThemePlaying = true; }
        else if (!want && menuThemePlaying) { audio.stopMenuTheme(); menuThemePlaying = false; }
    }

    private static Image appIcon() {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics(); Theme.aa(g);
        g.setPaint(new GradientPaint(0, 0, Theme.CYAN, 64, 64, Theme.PINK));
        g.fillRoundRect(2, 2, 60, 60, 18, 18);
        g.setColor(new Color(10, 7, 22));
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawPolyline(new int[]{10, 22, 28, 36, 42, 54}, new int[]{34, 34, 14, 50, 34, 34}, 6);
        g.dispose();
        return img;
    }

    // ------------------------------------------------------------------ root layering
    private final class Root extends JLayeredPane {
        Root() {
            setOpaque(true); setBackground(Theme.BG_VOID);
            setLayout(null);
        }
        @Override public void doLayout() {
            for (Component c : getComponents()) c.setBounds(0, 0, getWidth(), getHeight());
        }
        @Override public void addImpl(Component c, Object constraints, int index) {
            // add order = bottom to top: cardHost last-added is bottom; assign layers explicitly
            super.addImpl(c, constraints, index);
        }
        @Override public void add(Component c, Object o) { super.add(c, o); }
        @Override public Component add(Component c) {
            int layer = c == cardHost ? 0 : c == pause ? 10 : c == results ? 20 : c == busy ? 30 : 40;
            super.add(c);
            setLayer(c, layer);
            return c;
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0;
            if (GAME.equals(current) || CALIB.equals(current)) return;
            double t = settings.reducedMotion ? 0 : (System.nanoTime() - startNano) / 1e9;
            bgRenderer.drawBackground(g, t, getWidth(), getHeight());
        }
    }

    // ------------------------------------------------------------------ fullscreen
    private static GraphicsDevice defaultDevice() { return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice(); }

    private GraphicsDevice currentDevice() {
        GraphicsConfiguration gc = frame.isDisplayable() ? frame.getGraphicsConfiguration() : null;
        return gc != null ? gc.getDevice() : defaultDevice();
    }

    private Rectangle defaultWindowedBounds() {
        Rectangle scr = defaultDevice().getDefaultConfiguration().getBounds();
        int w = Math.min(1280, (int) (scr.width * 0.9)), h = Math.min(760, (int) (scr.height * 0.9));
        return new Rectangle(scr.x + (scr.width - w) / 2, scr.y + (scr.height - h) / 2, w, h);
    }

    public boolean isFullscreen() { return fullscreen; }

    public void toggleFullscreen() { setFullscreen(!fullscreen); }

    /**
     * Real fullscreen via GraphicsDevice.setFullScreenWindow: undecorated window, no title bar or taskbar.
     * The same JFrame (and therefore the same screens, game state, audio and key dispatcher) is reused;
     * only the native window is rebuilt, because Swing can change decorations only while the frame is not displayable.
     */
    public void setFullscreen(boolean on) {
        if (on == fullscreen) return;
        beginModeSwitch();
        if (on) {
            windowedBounds = frame.getBounds();
            enterFullscreen();
        } else {
            leaveFullscreen();
        }
        finishModeSwitch();
    }

    private void enterFullscreen() {
        GraphicsDevice dev = currentDevice();
        if (frame.isDisplayable()) frame.dispose();
        frame.setUndecorated(true);
        frame.setResizable(false);
        if (dev.isFullScreenSupported()) {
            dev.setFullScreenWindow(frame);
        } else {                               // no exclusive mode available: borderless window covering the screen
            frame.setBounds(dev.getDefaultConfiguration().getBounds());
            frame.setVisible(true);
        }
        fullscreen = true;
        frame.toFront();
    }

    private void leaveFullscreen() {
        GraphicsDevice dev = currentDevice();
        if (dev.getFullScreenWindow() == frame) dev.setFullScreenWindow(null);
        frame.dispose();
        frame.setUndecorated(false);
        frame.setResizable(true);
        frame.setBounds(windowedBounds != null ? windowedBounds : defaultWindowedBounds());
        frame.setVisible(true);
        fullscreen = false;
        frame.toFront();
    }

    private void beginModeSwitch() { modeSwitching = true; input.releaseAll(); }

    private void finishModeSwitch() {
        frame.getContentPane().revalidate();
        frame.getContentPane().repaint();
        frame.getContentPane().requestFocusInWindow();
        javax.swing.Timer t = new javax.swing.Timer(900, e -> modeSwitching = false);   // let the focus events settle
        t.setRepeats(false);
        t.start();
    }

    /**
     * Runs a modal dialog so it can actually be seen: exclusive fullscreen can hide dialogs on some
     * systems, so for the dialog's lifetime the window drops to a borderless full-size window, then re-enters exclusive mode.
     */
    public <T> T modal(java.util.function.Supplier<T> dialog) {
        GraphicsDevice dev = currentDevice();
        boolean exclusive = fullscreen && dev.getFullScreenWindow() == frame;
        if (exclusive) {
            modeSwitching = true;
            dev.setFullScreenWindow(null);
            frame.setBounds(dev.getDefaultConfiguration().getBounds());
            frame.setVisible(true);
        }
        try {
            return dialog.get();
        } finally {
            if (exclusive) { dev.setFullScreenWindow(frame); finishModeSwitch(); }
        }
    }

    // ------------------------------------------------------------------ navigation
    public void show(String name) {
        Screen prev = screens.get(current);
        if (prev != null && !current.equals(name)) prev.onHide();
        current = name;
        if (!GAME.equals(name)) { pause.setVisible(false); }
        if (!GAME.equals(name) && !CALIB.equals(name)) input.releaseAll();
        cards.show(cardHost, name);
        Screen s = screens.get(name);
        if (s != null) s.onShow();
        if (!SONGS.equals(name) && !DIFF.equals(name)) { /* previews belong to song select/difficulty only */ if (!GAME.equals(name)) stopPreview(); }
        syncMenuTheme();
        frame.getContentPane().repaint();
        frame.getContentPane().requestFocusInWindow();
    }

    public void openDifficulty(SongGroup g, SongGroup.Diff chart) {
        difficulty.open(g, chart);
        show(DIFF);
    }

    public void openSettings(Runnable back) {
        settingsBack = back;
        settingsScreen.setBack(back);
        show(SETTINGS);
    }

    private void settingsFromPause() {
        pause.setVisible(false);
        openSettings(() -> { show(GAME); if (game.state() == Game.State.PAUSED) pause.setVisible(true); });
    }

    public void startCalibration() {
        settingsScreen.onHide();
        show(CALIB);
        calibration.start();
    }

    /** Title "Play": jump back into the last song, or open Song Selection. */
    public void continueOrSelect() {
        if (lastRequest != null) { openDifficulty(lastRequest.group(), lastRequest.chart()); }
        else show(SONGS);
    }

    private void onEscape() {
        switch (current) {
            case GAME -> {
                if (results.isVisible()) { leaveGame(SONGS); return; }
                Game.State st = game.state();
                if (st == Game.State.PLAYING || st == Game.State.PAUSED) game.togglePause();
            }
            case CALIB -> calibration.cancel();
            case SETTINGS -> settingsScreen.escape();
            case DIFF -> show(SONGS);
            case SONGS, STATS -> show(TITLE);
            default -> { }
        }
    }

    private void autoPause() {
        if (GAME.equals(current) && game.state() == Game.State.PLAYING) game.togglePause();
        if (CALIB.equals(current)) calibration.cancel();
    }

    public void quit() {
        if (shuttingDown) return;
        shuttingDown = true;
        try { loop.stop(); } catch (Throwable ignored) { }
        try { game.stop(); } catch (Throwable ignored) { }
        try { storage.flush(); storage.shutdown(); } catch (Throwable t) { System.err.println("[storage] " + t); }
        try { audio.shutdown(); } catch (Throwable ignored) { }
        bgTimer.stop();
        frame.dispose();
        System.exit(0);
    }

    // ------------------------------------------------------------------ toasts / busy
    public void toast(String msg, Kind kind) { runUi(() -> toasts.add(null, msg, kind)); }
    public void toastAchievement(Achievements.Achievement a) { runUi(() -> toasts.add("Achievement unlocked: " + a.title(), a.description(), Kind.ACHIEVEMENT)); audio.playComboMilestoneSfx(); }
    public void busy(String msg) { runUi(() -> busy.open(msg)); }
    public void idle() { runUi(busy::close); }
    private static void runUi(Runnable r) { if (SwingUtilities.isEventDispatchThread()) r.run(); else SwingUtilities.invokeLater(r); }

    // ------------------------------------------------------------------ previews
    public void previewSong(SongGroup g) {
        int tok = previewToken.incrementAndGet();
        bg.execute(() -> {
            try {
                SongLibrary.PreviewSource src = library.getPreviewSource(g);
                if (src == null || tok != previewToken.get()) return;
                previewId = g.id;
                audio.startPreview(src.pcm(), src.previewStart());
            } catch (Throwable t) { System.err.println("[preview] " + t); }
        });
    }

    public void stopPreview() {
        previewToken.incrementAndGet();
        if (audio.hasPreview()) audio.stopPreview(0.5);
        previewId = null;
    }

    // ------------------------------------------------------------------ playing
    public void play(PlayRequest req) { launch(req, null); }

    private void retry() { if (lastRequest != null) { if (lastReplay) watchReplay(); else launch(lastRequest, null); } }

    private void watchReplay() {
        if (lastRequest == null) return;
        List<double[]> ev = storage.getReplay(lastRequest.chart().id());
        if (ev == null) { toast("No replay saved for this chart yet.", Kind.INFO); return; }
        launch(lastRequest, ev);
    }

    private void launch(PlayRequest req, List<double[]> replay) {
        lastRequest = req; lastReplay = replay != null;
        results.setVisible(false); pause.setVisible(false);
        stopPreview();
        busy("Loading " + req.group().title + "…");
        bg.execute(() -> {
            try {
                game.stop();
                Beatmap bm = library.resolvePlayable(req.chart().id(), req.difficultyId());
                audio.prepare(bm);                       // synthesize / decode now so the start is instant
                game.loadBeatmap(bm);
                game.setMods(req.mods());
                if (replay != null) game.loadReplay(replay);
                SwingUtilities.invokeAndWait(() -> { show(GAME); gameplay.clearCountdown(); });
                if (req.practice()) game.startPractice(req.difficultyId(), 0, Double.MAX_VALUE);
                else game.start(req.difficultyId());
                idle();
            } catch (Throwable t) {
                idle();
                game.stop();
                Throwable c = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
                toast("Could not start the song: " + (c.getMessage() == null ? c.toString() : c.getMessage()), Kind.ERROR);
                SwingUtilities.invokeLater(() -> show(SONGS));
            }
        });
    }

    private void leaveGame(String to) {
        results.setVisible(false); pause.setVisible(false);
        game.stop();
        gameplay.clearCountdown();
        show(to);
    }

    private void showResults(ScoreManager.Result r) {
        Beatmap bm = game.beatmap();
        PlayRequest req = lastRequest;
        if (bm == null || req == null) return;
        boolean practice = req.practice();
        String modsText = req.mods() == null ? "" : req.mods().hudText();
        boolean replayed = lastReplay;
        boolean newBest = game.lastRunWasNewBest();
        List<PlayerStats.Run> lb = storage.getLeaderboard(bm.id);
        results.present(bm.title, bm.artist, Difficulty.get(req.difficultyId()).label, modsText, r, newBest, practice, lb,
                storage.hasReplay(bm.id), replayed);
    }

    // ------------------------------------------------------------------ importing
    public void chooseImportSong() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Import Song (mp3, ogg, wav)");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Audio files (mp3, ogg, wav)", "mp3", "ogg", "wav"));
        if (modal(() -> fc.showOpenDialog(frame)) == JFileChooser.APPROVE_OPTION) importPaths(List.of(fc.getSelectedFile().toPath()));
    }

    public void chooseImportBeatmap() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Import Beatmap (an osu!mania 4K folder)");
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (modal(() -> fc.showOpenDialog(frame)) == JFileChooser.APPROVE_OPTION) importPaths(List.of(fc.getSelectedFile().toPath()));
    }

    /** Audio file -> auto-mapped; folder -> osu!mania beatmap. Originals are only ever read. */
    public void importPaths(List<Path> paths) {
        busy("Importing…");
        bg.execute(() -> {
            List<BeatmapImporter.ImportResult> out = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            for (Path p : paths) {
                try {
                    if (Files.isDirectory(p)) { runUi(() -> busy.setMessage("Reading beatmap folder " + p.getFileName() + "…")); out.add(importer.importFromFolder(p)); }
                    else if (BeatmapImporter.isRawAudioFile(p.getFileName().toString())) {
                        runUi(() -> busy.setMessage("Analysing " + p.getFileName() + " and generating beatmaps…"));
                        out.add(importer.importFromAudioFile(p));
                    } else errors.add("\"" + p.getFileName() + "\" is not an audio file (mp3/ogg/wav) or a beatmap folder.");
                } catch (Throwable t) { errors.add("Import failed for \"" + p.getFileName() + "\": " + t.getMessage()); }
            }
            SwingUtilities.invokeLater(() -> finishImport(out, errors));
        });
    }

    private void finishImport(List<BeatmapImporter.ImportResult> results, List<String> errors) {
        busy.close();
        String lastId = null;
        for (String e : errors) toast(e, Kind.ERROR);
        for (BeatmapImporter.ImportResult r : results) {
            if (r.cancelled) { toast("Import cancelled.", Kind.INFO); continue; }
            if (!r.ok) { toast(r.message == null ? "Import failed." : r.message, Kind.ERROR); continue; }
            toast("Imported \"" + r.song.title + "\"" + (r.song.autoMapped ? " (auto-mapped)" : ""), Kind.SUCCESS);
            for (String w : r.warnings) toast(w, Kind.INFO);
            lastId = r.song.id;
            for (Achievements.Achievement a : Achievements.evaluate("import_success", new Achievements.Context(), storage)) toastAchievement(a);
        }
        songs.refresh();
        if (lastId != null) { show(SONGS); songs.select(lastId); }
    }

    private boolean confirmOverwrite(String message) {
        final boolean[] ok = {false};
        try {
            SwingUtilities.invokeAndWait(() -> ok[0] = modal(() -> JOptionPane.showConfirmDialog(frame, message, "Song already imported",
                    JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE)) == JOptionPane.YES_OPTION);
        } catch (Exception e) { return false; }
        return ok[0];
    }

    /** Drag-and-drop: drop audio files or beatmap folders anywhere on the window. */
    private final class DropHandler extends TransferHandler {
        @Override public boolean canImport(TransferSupport s) { return s.isDataFlavorSupported(DataFlavor.javaFileListFlavor) && !GAME.equals(current); }
        @Override public boolean importData(TransferSupport s) {
            if (!canImport(s)) return false;
            try {
                @SuppressWarnings("unchecked") List<File> files = (List<File>) s.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                List<Path> paths = new ArrayList<>();
                for (File f : files) paths.add(f.toPath());
                importPaths(paths);
                return true;
            } catch (Exception e) { toast("Could not read the dropped files: " + e.getMessage(), Kind.ERROR); return false; }
        }
    }
}
