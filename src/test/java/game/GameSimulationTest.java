package game;

import audio.AudioEngine;
import audio.AudioManager;
import models.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import storage.StorageManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.junit.Assert.*;

/** Drives the real Game against the offline (virtual-clock) audio engine - no Timer, no sleeping. */
public class GameSimulationTest {
    private Path dir;
    private StorageManager storage;
    private AudioEngine engine;
    private AudioManager audio;
    private Game game;
    private final List<ScoreManager.Result> finished = new ArrayList<>();
    private final List<Judgement> judgements = new ArrayList<>();
    private final List<String> unlocked = new ArrayList<>();
    private final List<String> countdown = new ArrayList<>();
    private long nano = 1_000_000_000L;

    @Before public void setUp() throws Exception {
        dir = Files.createTempDirectory("pulse-test");
        storage = new StorageManager(dir);
        engine = AudioEngine.offline();
        audio = new AudioManager(storage.settings(), engine);
        game = new Game(storage.settings(), storage, audio);
        game.setClock(() -> nano);
        game.setListener(new Game.Listener() {
            @Override public void onFinish(ScoreManager.Result r) { finished.add(r); }
            @Override public void onJudgement(Judgement j, int p) { judgements.add(j); }
            @Override public void onAchievementUnlocked(Achievements.Achievement a) { unlocked.add(a.id()); }
            @Override public void onCountdown(String l, boolean go) { countdown.add(l); }
        });
    }

    @After public void tearDown() { storage.shutdown(); }

    private Beatmap load(String id) throws Exception { return new BeatmapLoader().load(id); }

    private double clockTime() { return audio.songTimeAtNano(nano); }

    private void frame() {
        engine.advance(1 / 120.0);
        nano += 8_333_333L;
        engine.syncVirtualClock(nano);
        game.tick(nano);
    }

    private record Ev(double t, int lane, boolean down) {}

    /** Plays a script of (time, lane, down) events exactly when song time reaches them. */
    private void play(List<Ev> script, double stopAtSong) {
        script.sort(Comparator.comparingDouble(Ev::t));
        int i = 0;
        int guard = 0;
        while (game.state() == Game.State.PLAYING && guard++ < 120 * 120) {
            double now = clockTime();
            while (i < script.size() && script.get(i).t <= now) {
                Ev e = script.get(i++);
                game.submitLane(e.lane, e.down, nano);
            }
            if (now > stopAtSong) break;
            frame();
        }
    }

    private List<Ev> perfectScript(Beatmap bm) {
        List<Ev> s = new ArrayList<>();
        for (Note n : bm.notes) {
            s.add(new Ev(n.time, n.lane, true));
            s.add(new Ev(n.isHold() ? n.endTime() : n.time + 0.05, n.lane, false));
        }
        return s;
    }

    @Test public void perfectPlayClearsWithFullComboAndSavesResult() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        play(perfectScript(bm), 1e9);
        assertEquals(Game.State.FINISHED, game.state());
        assertEquals(1, finished.size());
        ScoreManager.Result r = finished.get(0);
        assertTrue("cleared", r.cleared);
        assertTrue("full combo", r.fullCombo);
        assertEquals(0, (int) r.counts.get(Judgement.MISS));
        assertEquals(bm.noteCount(), r.notesHit);
        assertTrue("accuracy " + r.accuracy, r.accuracy > 95);
        assertTrue(storage.data().songs.containsKey("neon-pulse"));
        assertTrue("replay saved for new best", storage.hasReplay("neon-pulse"));
        assertTrue(unlocked.contains("first_full_combo"));
        assertTrue(countdown.containsAll(List.of("3", "2", "1", "GO!")));
    }

    @Test public void noInputFailsTheRun() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        play(new ArrayList<>(), 1e9);
        assertEquals(Game.State.FINISHED, game.state());
        ScoreManager.Result r = finished.get(0);
        assertFalse(r.cleared);
        assertEquals("F", r.grade);
        assertTrue(r.counts.get(Judgement.MISS) > 0);
    }

    @Test public void noFailKeepsRunAliveWithoutInput() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        Mods m = new Mods();
        m.noFail = true;
        game.setMods(m);
        game.start("normal");
        play(new ArrayList<>(), 1e9);
        assertTrue(finished.get(0).cleared);
    }

    @Test public void suddenDeathEndsOnFirstMiss() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        Mods m = new Mods();
        m.suddenDeath = true;
        game.setMods(m);
        game.start("normal");
        play(new ArrayList<>(), 1e9);
        assertEquals(1, finished.size());
        assertEquals(1, (int) finished.get(0).counts.get(Judgement.MISS));
    }

    @Test public void hitWindowsClassifyByAudioTime() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        Note first = bm.notes.get(0);
        // run up to 90ms before the first note, press: GOOD (<=150ms, >100ms is GOOD; 90ms is GREAT)
        while (clockTime() < first.time - 0.090) frame();
        game.submitLane(first.lane, true, nano);
        frame();
        assertEquals(Judgement.GREAT, judgements.get(0));
    }

    @Test public void pressOutsideWindowDoesNotJudge() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        Note first = bm.notes.get(0);
        while (clockTime() < first.time - 0.5) frame();
        game.submitLane(first.lane, true, nano);
        frame();
        assertTrue(judgements.isEmpty());
        assertFalse(first.judged);
    }

    @Test public void pauseFreezesSongClockAndResumeCountsDownThenContinues() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        while (clockTime() < 1.0) frame();
        game.togglePause();
        assertEquals(Game.State.PAUSED, game.state());
        double frozen = clockTime();
        engine.advance(2.0);
        engine.syncVirtualClock(nano += 2_000_000_000L);
        assertEquals("song clock must not move while paused", frozen, clockTime(), 1e-9);

        game.togglePause();
        assertEquals(Game.State.RESUMING, game.state());
        countdown.clear();
        for (int i = 0; i < 120 * 6 && game.state() == Game.State.RESUMING; i++) frame();
        assertEquals(Game.State.PLAYING, game.state());
        assertEquals(List.of("3", "2", "1", "GO!"), countdown);
        double after = clockTime();
        assertEquals("resumes from where it paused", frozen, after, 0.15);
    }

    @Test public void droppedFramesDoNotDesyncJudging() throws Exception {
        // Audio runs in 2ms steps; game frames are processed only every 4ms normally but with
        // frequent 250ms stalls (longer than the 200ms BAD window). Each input is stamped at the
        // exact instant it should hit, as real nanoTime stamps are, then processed late.
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        List<Ev> script = perfectScript(bm);
        script.sort(Comparator.comparingDouble(Ev::t));
        int i = 0, steps = 0, stallEvery = 0;
        int nextTickAt = 2;
        while (game.state() == Game.State.PLAYING && steps < 400000) {
            steps++;
            engine.advance(0.002);
            nano += 2_000_000L;
            engine.syncVirtualClock(nano);
            double now = clockTime();
            while (i < script.size() && script.get(i).t <= now) {
                Ev e = script.get(i++);
                game.submitLane(e.lane, e.down, nano);
            }
            if (steps >= nextTickAt) {
                game.tick(nano);
                stallEvery++;
                nextTickAt = steps + (stallEvery % 7 == 0 ? 125 : 2); // 250ms stall every 7th frame
            }
        }
        assertEquals(1, finished.size());
        ScoreManager.Result r = finished.get(0);
        assertEquals("a stalled frame must not turn on-time hits into misses", 0, (int) r.counts.get(Judgement.MISS));
        assertTrue("accuracy " + r.accuracy, r.accuracy > 90);
    }

    @Test public void holdReleasedEarlyBreaksAndCostsCombo() throws Exception {
        Beatmap bm = load("circuit-overdrive");
        Note hold = null;
        for (Note n : bm.notes) if (n.isHold() && n.duration > 0.6) { hold = n; break; }
        assertNotNull("chart should contain a long hold", hold);
        game.loadBeatmap(bm);
        Mods m = new Mods();
        m.noFail = true;
        game.setMods(m);
        game.start("normal");
        List<Ev> s = new ArrayList<>();
        s.add(new Ev(hold.time, hold.lane, true));
        s.add(new Ev(hold.time + 0.2, hold.lane, false)); // far too early
        play(s, hold.endTime() + 0.5);
        assertTrue("hold marked broken", hold.holdBroken);
        assertFalse(hold.holdComplete);
    }

    @Test public void holdHeldThroughCompletesAndAddsBonusScore() throws Exception {
        Beatmap bm = load("circuit-overdrive");
        Note hold = null;
        for (Note n : bm.notes) if (n.isHold()) { hold = n; break; }
        assertNotNull(hold);
        game.loadBeatmap(bm);
        game.start("normal");
        List<Ev> s = new ArrayList<>();
        s.add(new Ev(hold.time, hold.lane, true));
        s.add(new Ev(hold.endTime(), hold.lane, false));
        play(s, hold.endTime() + 0.3);
        assertTrue(hold.holdComplete);
        assertFalse(hold.holdBroken);
    }

    @Test public void practiceModeLoopsAndRewindsToCheckpointOnMiss() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.startPractice("normal", 5, 15);
        assertNotNull(game.practiceLoop());
        assertTrue(unlocked.contains("practice_makes_perfect"));
        // no input: the first miss must rewind (state goes PRACTICE_REWINDING), then play resumes
        boolean sawRewind = false;
        for (int i = 0; i < 120 * 30 && !sawRewind; i++) {
            frame();
            if (game.state() == Game.State.PRACTICE_REWINDING) sawRewind = true;
        }
        assertTrue("practice rewind", sawRewind);
        for (int i = 0; i < 120 * 3 && game.state() == Game.State.PRACTICE_REWINDING; i++) frame();
        assertEquals(Game.State.PLAYING, game.state());
        assertTrue("never finishes by itself in practice", finished.isEmpty());
        assertEquals(0, game.score().combo);
    }

    @Test public void replayReproducesTheOriginalRun() throws Exception {
        Beatmap bm = load("neon-pulse");
        game.loadBeatmap(bm);
        game.start("normal");
        play(perfectScript(bm), 1e9);
        ScoreManager.Result original = finished.get(0);
        List<double[]> replay = storage.getReplay("neon-pulse");
        assertNotNull(replay);

        finished.clear();
        int statsBefore = storage.data().songs.get("neon-pulse").runs.size();
        game.loadBeatmap(load("neon-pulse"));
        game.loadReplay(replay);
        game.start("normal");
        assertTrue(game.isReplayPlayback());
        int guard = 0;
        while (game.state() == Game.State.PLAYING && guard++ < 120 * 120) frame();
        assertEquals(1, finished.size());
        assertEquals(original.score, finished.get(0).score, 1e-9);
        assertEquals(original.maxCombo, finished.get(0).maxCombo);
        assertEquals("ghost run must not touch the leaderboard", statsBefore,
                storage.data().songs.get("neon-pulse").runs.size());
    }

    @Test public void snapshotIsPublishedWhilePlaying() throws Exception {
        game.loadBeatmap(load("neon-pulse"));
        game.start("normal");
        for (int i = 0; i < 10; i++) frame();
        RenderSnapshot s = game.snapshot();
        assertNotNull(s);
        assertEquals("Neon Pulse", s.hud.songTitle());
        assertEquals(4, s.laneLabels.length);
        assertEquals("D", s.laneLabels[0]);
    }
}
