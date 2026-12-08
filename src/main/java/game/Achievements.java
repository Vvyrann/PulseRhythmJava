package game;

import storage.StorageManager;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Achievement catalog + evaluation (port of Achievements.js). */
public final class Achievements {
    private Achievements() {}

    /** What an event reports; only the fields relevant to that event are set. */
    public static final class Context {
        public ScoreManager.Result result;
        public String difficultyId;
        public Mods mods;
        public boolean pausedDuringRun;
        public int combo;
        public boolean isFavorited;
        public StorageManager storage;
    }

    public record Achievement(String id, String title, String description, String icon, String event,
                              Predicate<Context> check) {}

    public static final List<Achievement> ALL = List.of(
        new Achievement("first_import", "Crate Digger", "Import your first song.", "📥", "import_success", c -> true),
        new Achievement("first_favorite", "Curator", "Favorite a song.", "❤", "favorite_toggled", c -> c.isFavorited),
        new Achievement("combo_100", "Warming Up", "Reach a 100 combo.", "🔥", "combo_milestone", c -> c.combo >= 100),
        new Achievement("combo_500", "On Fire", "Reach a 500 combo.", "🔥", "combo_milestone", c -> c.combo >= 500),
        new Achievement("combo_1000", "Unstoppable", "Reach a 1000 combo.", "🌟", "combo_milestone", c -> c.combo >= 1000),
        new Achievement("first_full_combo", "Flawless Chain", "Full combo any song - never break your combo once.", "✨", "song_finished", c -> c.result.fullCombo),
        new Achievement("first_all_perfect", "Perfectionist", "All Perfect any song - every single note judged Perfect.", "💎", "song_finished", c -> c.result.allPerfect),
        new Achievement("expert_blind_clear", "Nerves of Steel", "Clear an Expert chart in one sitting, without ever pausing.", "🎯", "song_finished",
                c -> c.result.cleared && "expert".equals(c.difficultyId) && !c.pausedDuringRun),
        new Achievement("songs_cleared_10", "Getting Somewhere", "Clear 10 songs, total, across every play.", "🏁", "song_finished",
                c -> c.result.cleared && c.storage.data().stats.songsCleared >= 10),
        new Achievement("songs_cleared_50", "Regular", "Clear 50 songs, total, across every play.", "🏆", "song_finished",
                c -> c.result.cleared && c.storage.data().stats.songsCleared >= 50),
        new Achievement("hidden_clear", "In the Dark", "Clear a song with the Hidden mod active.", "🌑", "song_finished",
                c -> c.result.cleared && c.mods != null && c.mods.hidden),
        new Achievement("speed_demon", "Speed Demon", "Clear a song at 1.5x speed.", "⚡", "song_finished",
                c -> c.result.cleared && c.mods != null && c.mods.speedRate >= 1.5),
        new Achievement("sudden_death_clear", "Tightrope", "Clear a song with Sudden Death active - not a single miss allowed.", "🪂", "song_finished",
                c -> c.result.cleared && c.mods != null && c.mods.suddenDeath),
        new Achievement("practice_makes_perfect", "Drill Sergeant", "Use Practice Mode to loop a section.", "🔁", "practice_started", c -> true)
    );

    /**
     * Reports that `event` happened. Every not-yet-unlocked achievement listening for it is
     * checked; passing ones are persisted and returned (only the newly unlocked).
     */
    public static List<Achievement> evaluate(String event, Context ctx, StorageManager storage) {
        List<Achievement> unlocked = new ArrayList<>();
        if (storage == null) return unlocked;
        ctx.storage = storage;
        for (Achievement a : ALL) {
            if (!a.event().equals(event) || storage.isAchievementUnlocked(a.id())) continue;
            boolean passed;
            try {
                passed = a.check().test(ctx);
            } catch (RuntimeException e) {
                passed = false; // a faulty check never blocks gameplay
            }
            if (passed && storage.unlockAchievement(a.id())) unlocked.add(a);
        }
        return unlocked;
    }

    public static Achievement byId(String id) {
        for (Achievement a : ALL) if (a.id().equals(id)) return a;
        return null;
    }
}
