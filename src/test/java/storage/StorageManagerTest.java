package storage;

import game.Judgement;
import game.ScoreManager;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.Assert.*;

public class StorageManagerTest {
    private static ScoreManager.Result result(double score, boolean cleared) {
        ScoreManager.Result r = new ScoreManager.Result();
        r.score = score; r.accuracy = 97.5; r.maxCombo = 40; r.grade = "S"; r.cleared = cleared;
        r.notesHit = 40; r.perfectCount = 30; r.playTimeSeconds = 30;
        return r;
    }

    @Test public void roundTripsSettingsStatsFavoritesAchievementsAndReplay() throws Exception {
        Path dir = Files.createTempDirectory("pulse-st");
        StorageManager a = new StorageManager(dir);
        a.settings().setMasterVolume(0.33);
        a.settings().setKey(0, java.awt.event.KeyEvent.VK_A);
        a.settings().setHitOffsetMs(-25);
        a.recordSongResult("neon-pulse", result(1000, true), "hard");
        a.recordSongResult("neon-pulse", result(2000, true), "normal");
        a.toggleFavorite("neon-pulse");
        a.unlockAchievement("combo_100");
        a.saveReplay("neon-pulse", List.of(new double[]{1.5, 2, 1}, new double[]{1.7, 2, 0}));
        a.flush();

        StorageManager b = new StorageManager(dir);
        assertEquals(0.33, b.settings().masterVolume, 1e-9);
        assertEquals(java.awt.event.KeyEvent.VK_A, b.settings().keys[0]);
        assertEquals(-25, b.settings().hitOffsetMs);
        assertEquals(2000, b.record("neon-pulse").bestScore, 0);
        assertEquals(2, b.getLeaderboard("neon-pulse").size());
        assertEquals(2000, b.getLeaderboard("neon-pulse").get(0).score, 0);
        assertEquals(1, b.data().stats.songsCleared);          // counted once per song
        assertTrue(b.isFavorite("neon-pulse"));
        assertTrue(b.isAchievementUnlocked("combo_100"));
        assertTrue(b.isExpertUnlocked("neon-pulse"));           // cleared on Hard
        assertEquals(2, b.getReplay("neon-pulse").size());
        assertEquals(1.7, b.getReplay("neon-pulse").get(1)[0], 1e-9);
        a.shutdown(); b.shutdown();
    }

    @Test public void leaderboardKeepsTopTen() throws Exception {
        StorageManager s = new StorageManager(Files.createTempDirectory("pulse-lb"));
        for (int i = 1; i <= 15; i++) s.recordSongResult("x", result(i * 100, true), "normal");
        List<models.PlayerStats.Run> lb = s.getLeaderboard("x");
        assertEquals(10, lb.size());
        assertEquals(1500, lb.get(0).score, 0);
        assertEquals(600, lb.get(9).score, 0);
        s.shutdown();
    }

    @Test public void corruptedFilesAreQuarantinedNotCrashing() throws Exception {
        Path dir = Files.createTempDirectory("pulse-bad");
        Files.writeString(dir.resolve("settings.json"), "{{{{ nope");
        Files.writeString(dir.resolve("save.json"), "");
        StorageManager s = new StorageManager(dir);
        assertEquals(0.8, s.settings().masterVolume, 1e-9);     // defaults
        assertTrue(s.data().songs.isEmpty());
        List<String> w = s.takeLoadWarnings();
        assertEquals(2, w.size());
        assertTrue(w.get(0).contains("reset"));
        try (var files = Files.list(dir)) {
            assertTrue(files.anyMatch(p -> p.getFileName().toString().contains(".corrupt-")));
        }
        assertTrue(s.takeLoadWarnings().isEmpty());                  // reported once
        s.shutdown();
    }

    @Test public void invalidValuesAreSanitized() throws Exception {
        Path dir = Files.createTempDirectory("pulse-san");
        Files.writeString(dir.resolve("settings.json"),
            "{\"masterVolume\":7,\"noteSpeed\":-3,\"hitOffsetMs\":900,\"keys\":[65,65,70,71]}");
        StorageManager s = new StorageManager(dir);
        assertEquals(1.0, s.settings().masterVolume, 0);
        assertEquals(0.6, s.settings().noteSpeed, 0);
        assertEquals(150, s.settings().hitOffsetMs);
        assertArrayEquals(models.Settings.DEFAULT_KEYS, s.settings().keys);   // duplicate keys -> defaults
        s.shutdown();
    }

    @Test public void duplicateKeyBindingSwapsInsteadOfDuplicating() throws Exception {
        StorageManager s = new StorageManager(Files.createTempDirectory("pulse-key"));
        int d = s.settings().keys[0], f = s.settings().keys[1];
        s.settings().setKey(0, f);
        assertEquals(f, s.settings().keys[0]);
        assertEquals(d, s.settings().keys[1]);
        s.shutdown();
    }

    @Test public void forgetSongRemovesRecords() throws Exception {
        StorageManager s = new StorageManager(Files.createTempDirectory("pulse-forget"));
        s.recordSongResult("imported:x", result(5, true), "hard");
        s.forgetSong("imported:x");
        assertNull(s.record("imported:x"));
        assertFalse(s.isExpertUnlocked("imported:x"));
        s.shutdown();
    }
}
