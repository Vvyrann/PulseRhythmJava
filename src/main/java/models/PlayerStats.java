package models;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything persisted about the player besides settings (save.json): aggregate stats,
 * per-song bests/leaderboards/replays, per-song Expert unlocks, favorites and achievements.
 * (Replaces the original's localStorage keys pulse-rhythm-save-v2, rhythm_game_favorites
 * and rhythm_game_achievements.)
 */
public class PlayerStats {
    public int version = 2;
    public Stats stats = new Stats();
    public Map<String, SongRecord> songs = new LinkedHashMap<>();
    /** songId -> true once that song was cleared on Hard (unlocks Expert for it). */
    public Map<String, Boolean> expertSongs = new HashMap<>();
    public List<String> favorites = new ArrayList<>();
    public List<String> achievements = new ArrayList<>();

    public static class Stats {
        public long notesHit;
        public long perfectCount;
        public int highestCombo;
        public double playTimeSeconds;
        public int songsCleared;
    }

    public static class SongRecord {
        public double bestScore;
        public double bestAccuracy;
        public int highCombo;
        public boolean cleared;
        public List<Run> runs = new ArrayList<>();
        /** Best run's inputs: [songTime, lane, isDown(1/0)] per event. */
        public List<double[]> replay;
    }

    public static class Run {
        public double score;
        public double accuracy;
        public int maxCombo;
        public String grade;
        public boolean fullCombo;
        public boolean allPerfect;
        public boolean cleared;
        public String difficultyId;
        public long date;
    }

    /** Repairs null collections that a hand-edited/older file could leave behind. */
    public PlayerStats sanitize() {
        if (stats == null) stats = new Stats();
        if (songs == null) songs = new LinkedHashMap<>();
        if (expertSongs == null) expertSongs = new HashMap<>();
        if (favorites == null) favorites = new ArrayList<>();
        if (achievements == null) achievements = new ArrayList<>();
        for (SongRecord r : songs.values()) if (r.runs == null) r.runs = new ArrayList<>();
        return this;
    }
}
