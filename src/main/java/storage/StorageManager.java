package storage;

import com.google.gson.JsonParseException;
import game.ScoreManager;
import models.PlayerStats;
import models.Settings;
import utils.JsonUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * JSON-file persistence in the app data directory (port of StorageManager.js + Settings.js
 * persistence): settings.json and save.json. Writes are atomic and debounced; a corrupted
 * file is moved aside (never silently overwritten) and defaults are used, with a warning
 * the UI can show.
 */
public final class StorageManager {
    private static final int MAX_LEADERBOARD_RUNS = 10;
    private static final long DEBOUNCE_MS = 250;

    private final Path dir;
    private final Path settingsFile;
    private final Path saveFile;
    private Settings settings;
    private PlayerStats data;
    private final List<String> loadWarnings = new ArrayList<>();

    private final ScheduledExecutorService io = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pulse-storage-io");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> pendingSettings, pendingSave;

    public StorageManager(Path dir) {
        this.dir = dir;
        this.settingsFile = dir.resolve("settings.json");
        this.saveFile = dir.resolve("save.json");
        try { Files.createDirectories(dir); } catch (IOException e) { loadWarnings.add("Couldn't create the data folder " + dir + ": " + e.getMessage()); }
        loadSettings();
        loadSave();
        Runtime.getRuntime().addShutdownHook(new Thread(this::flush, "pulse-storage-flush"));
    }

    public Path dir() { return dir; }

    /** Problems found while loading (corrupted JSON etc.), for the UI to surface once. */
    public List<String> takeLoadWarnings() {
        List<String> copy = new ArrayList<>(loadWarnings);
        loadWarnings.clear();
        return copy;
    }

    public Settings settings() { return settings; }

    public synchronized PlayerStats data() { return data; }

    // ------------------------------------------------------------------ loading
    private void loadSettings() {
        Settings s = null;
        if (Files.exists(settingsFile)) {
            try {
                s = JsonUtils.read(settingsFile, Settings.class).sanitize();
            } catch (IOException | JsonParseException e) {
                quarantine(settingsFile, "settings");
            }
        }
        boolean fresh = s == null;
        settings = fresh ? new Settings() : s;
        settings.onChange = this::scheduleSettingsWrite;
        if (fresh) writeSettingsNow();
    }

    private void loadSave() {
        PlayerStats d = null;
        if (Files.exists(saveFile)) {
            try {
                d = JsonUtils.read(saveFile, PlayerStats.class).sanitize();
            } catch (IOException | JsonParseException e) {
                quarantine(saveFile, "player stats");
            }
        }
        data = d != null ? d : new PlayerStats();
    }

    private void quarantine(Path file, String what) {
        Path bak = file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis());
        try {
            Files.move(file, bak);
            loadWarnings.add("Your " + what + " file was unreadable and has been reset. The damaged file was kept as " + bak.getFileName() + ".");
        } catch (IOException e) {
            loadWarnings.add("Your " + what + " file was unreadable and has been reset.");
        }
    }

    // ------------------------------------------------------------------ writing
    private synchronized void scheduleSettingsWrite() {
        if (pendingSettings != null) pendingSettings.cancel(false);
        pendingSettings = io.schedule(this::writeSettingsNow, DEBOUNCE_MS, TimeUnit.MILLISECONDS);
    }

    private synchronized void scheduleSave() {
        if (pendingSave != null) pendingSave.cancel(false);
        pendingSave = io.schedule(this::writeSaveNow, DEBOUNCE_MS, TimeUnit.MILLISECONDS);
    }

    private void writeSettingsNow() {
        try { JsonUtils.write(settingsFile, settings); } catch (IOException e) { System.err.println("[storage] failed to write settings: " + e); }
    }

    private synchronized void writeSaveNow() {
        try { JsonUtils.write(saveFile, data, false); } catch (IOException e) { System.err.println("[storage] failed to write save: " + e); }
    }

    /** Writes anything still pending right now (shutdown, tests). */
    public synchronized void flush() {
        if (pendingSettings != null) { pendingSettings.cancel(false); pendingSettings = null; }
        if (pendingSave != null) { pendingSave.cancel(false); pendingSave = null; }
        writeSettingsNow();
        writeSaveNow();
    }

    // ------------------------------------------------------------------ results / leaderboard
    public synchronized void recordSongResult(String songId, ScoreManager.Result result, String difficultyId) {
        PlayerStats.SongRecord prev = data.songs.get(songId);
        boolean wasCleared = prev != null && prev.cleared;
        PlayerStats.SongRecord rec = prev != null ? prev : new PlayerStats.SongRecord();

        PlayerStats.Run run = new PlayerStats.Run();
        run.score = result.score;
        run.accuracy = result.accuracy;
        run.maxCombo = result.maxCombo;
        run.grade = result.grade;
        run.fullCombo = result.fullCombo;
        run.allPerfect = result.allPerfect;
        run.cleared = result.cleared;
        run.difficultyId = difficultyId;
        run.date = System.currentTimeMillis();

        List<PlayerStats.Run> runs = new ArrayList<>(rec.runs);
        runs.add(run);
        runs.sort(Comparator.comparingDouble((PlayerStats.Run r) -> r.score).reversed());
        rec.runs = new ArrayList<>(runs.subList(0, Math.min(MAX_LEADERBOARD_RUNS, runs.size())));

        rec.bestScore = Math.max(rec.bestScore, result.score);
        rec.bestAccuracy = Math.max(rec.bestAccuracy, result.accuracy);
        rec.highCombo = Math.max(rec.highCombo, result.maxCombo);
        rec.cleared = rec.cleared || result.cleared;
        data.songs.put(songId, rec);

        PlayerStats.Stats st = data.stats;
        st.notesHit += result.notesHit;
        st.perfectCount += result.perfectCount;
        st.highestCombo = Math.max(st.highestCombo, result.maxCombo);
        st.playTimeSeconds += result.playTimeSeconds;
        if (result.cleared && !wasCleared) st.songsCleared++;

        if (result.cleared && "hard".equals(difficultyId)) data.expertSongs.put(songId, true);
        scheduleSave();
    }

    public synchronized List<PlayerStats.Run> getLeaderboard(String songId) {
        PlayerStats.SongRecord r = data.songs.get(songId);
        return r == null ? List.of() : new ArrayList<>(r.runs);
    }

    public synchronized PlayerStats.SongRecord record(String songId) { return data.songs.get(songId); }

    // ------------------------------------------------------------------ replays
    public synchronized void saveReplay(String songId, List<double[]> events) {
        PlayerStats.SongRecord r = data.songs.computeIfAbsent(songId, k -> new PlayerStats.SongRecord());
        r.replay = events;
        scheduleSave();
    }

    public synchronized List<double[]> getReplay(String songId) {
        PlayerStats.SongRecord r = data.songs.get(songId);
        return r != null ? r.replay : null;
    }

    public synchronized boolean hasReplay(String songId) { return getReplay(songId) != null; }

    // ------------------------------------------------------------------ expert unlock
    public synchronized boolean isExpertUnlocked(String songId) {
        return songId != null && Boolean.TRUE.equals(data.expertSongs.get(songId));
    }

    // ------------------------------------------------------------------ favorites
    public synchronized List<String> getFavorites() { return new ArrayList<>(data.favorites); }

    public synchronized boolean isFavorite(String id) { return id != null && data.favorites.contains(id); }

    /** @return true if the song is now a favorite. */
    public synchronized boolean toggleFavorite(String id) {
        boolean now = !isFavorite(id);
        if (now) data.favorites.add(id); else data.favorites.remove(id);
        scheduleSave();
        return now;
    }

    // ------------------------------------------------------------------ achievements
    public synchronized List<String> getUnlockedAchievements() { return new ArrayList<>(data.achievements); }

    public synchronized boolean isAchievementUnlocked(String id) { return id != null && data.achievements.contains(id); }

    /** @return true if this call actually unlocked it. */
    public synchronized boolean unlockAchievement(String id) {
        if (id == null || isAchievementUnlocked(id)) return false;
        data.achievements.add(id);
        scheduleSave();
        return true;
    }

    /** Removes a song's records (when an imported song is deleted). */
    public synchronized void forgetSong(String songId) {
        data.songs.remove(songId);
        data.expertSongs.remove(songId);
        scheduleSave();
    }

    public void shutdown() {
        flush();
        io.shutdown();
    }
}
