package game;

import audio.AudioManager;
import input.InputManager;
import models.Settings;
import storage.StorageManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;

/**
 * The orchestrator (port of Game.js): the only place gameplay rules live - judging, holds,
 * slides, scoring, practice mode, replays, mods, countdowns.
 *
 * <p><b>Timing model.</b> Nothing here is driven by a Swing Timer or frame counting. Every
 * judgement uses a song time read off the audio engine's clock. Key events carry the
 * {@code System.nanoTime()} stamp taken when Swing delivered them; {@link #tick} converts each
 * stamp to song time via {@link AudioManager#songTimeAtNano}, so a late frame or a busy EDT
 * never shifts a hit. {@link #tick} (called by {@link GameLoop}) only advances visuals, sweeps
 * for misses and produces the {@link RenderSnapshot}; wall-clock deadlines are used solely for
 * the post-pause "3-2-1" and the practice rewind freeze, where the song clock isn't moving.
 *
 * <p>All state is guarded by {@code this}; listener callbacks run on the calling (game-loop)
 * thread, so UI code must hop to the EDT itself.
 */
public final class Game {
    // ---- tuning constants (verbatim from Game.js)
    static final double BASE_REACTION_TIME = 3.0;
    static final double SLIDE_FOLLOWUP_WINDOW = 0.25;
    static final double HOLD_TICK_INTERVAL_SECONDS = 0.1;
    static final double HOLD_TICK_SCORE = 15;
    static final double HOLD_COMPLETION_SCORE_PER_SECOND = 150;
    static final double HOLD_GLOW_LEVEL = 0.8;
    static final double HOLD_GLOW_PULSE = 0.2;
    static final double HOLD_GLOW_PULSE_HZ = 5;
    static final int[] COMBO_MILESTONES = {100, 250, 500, 1000};
    static final int COMBO_MILESTONE_REPEAT_INTERVAL = 1000;
    static final double COMBO_MILESTONE_CELEBRATION_SECONDS = 1.1;
    static final double SONG_START_COUNTDOWN_EPSILON = 1e-6;
    static final double PRACTICE_CHECKPOINT_INTERVAL_SEC = 10;
    static final long PRACTICE_REWIND_FREEZE_NS = 1_000_000_000L;
    static final long RESUME_COUNTDOWN_TICK_NS = 1_000_000_000L;

    private record CountdownStep(double at, String label, boolean isGo) {}
    private static final CountdownStep[] SONG_START_STEPS = {
        new CountdownStep(-3, "3", false), new CountdownStep(-2, "2", false),
        new CountdownStep(-1, "1", false), new CountdownStep(0, "GO!", true)
    };
    private static final String[] RESUME_LABELS = {"3", "2", "1", "GO!"};

    public enum State { IDLE, PLAYING, PAUSED, RESUMING, PRACTICE_REWINDING, FINISHED }

    /** Callbacks to the UI. Invoked on the game-loop thread (or whoever called the Game method). */
    public interface Listener {
        default void onJudgement(Judgement j, int points) {}
        default void onFinish(ScoreManager.Result result) {}
        default void onAchievementUnlocked(Achievements.Achievement a) {}
        default void onScreenShake() {}
        default void onPauseChange(boolean paused) {}
        default void onError(Throwable t) {}
        default void onCountdown(String label, boolean isGo) {}
    }

    public static final class PracticeLoop {
        public final double start, end;
        public double checkpoint;
        PracticeLoop(double start, double end) { this.start = start; this.end = end; this.checkpoint = start; }
    }

    private record InputEvent(int lane, boolean down, long nano) {}
    private record PendingSlide(int lane, double expiresAt) {}

    // ---- collaborators
    private final Settings settings;
    private final StorageManager storage;
    private final AudioManager audio;
    public final Camera camera = new Camera();
    private final ScoreManager score = new ScoreManager();
    private final ParticleSystem particles = new ParticleSystem();
    private final Lane[] lanes = new Lane[Beatmap.LANES];
    private volatile Listener listener = new Listener() {};

    // ---- run state
    private Beatmap beatmap;
    private Difficulty playDifficulty = Difficulty.get(Difficulty.DEFAULT_ID);
    private Mods mods = new Mods();
    private String modsText = "";
    private PracticeLoop practiceLoop;
    private List<double[]> replayRecording = new ArrayList<>();
    private List<double[]> replayEvents;
    private int replayCursor;
    private boolean replayPlayback;
    private State state = State.IDLE;
    private long lastNano = -1;          // previous tick's stamp (-1 = none yet, so the first dt is 0)
    private long lastTickNano;           // most recent tick stamp: the clock for wall-time phases
    private LongSupplier clock = System::nanoTime;
    private double judgementPulse, comboFlash, comboBounce;
    private Milestone milestoneCelebration;
    private final List<PendingSlide> pendingSlides = new ArrayList<>();
    private int songCountdownIndex;
    private boolean songCountdownDone;
    private boolean pausedDuringRun;
    private boolean lastRunNewBest;
    private int[] laneCursors = new int[Beatmap.LANES];
    private final Set<Note> activeHolds = new LinkedHashSet<>();
    private final Set<Note> brokenHolds = new LinkedHashSet<>();
    private final List<Note> visibleNotes = new ArrayList<>();
    private String[] laneLabelsCache;
    private boolean colorblindApplied;

    // wall-clock driven phases (resume countdown / practice rewind freeze)
    private int resumeStep;
    private long resumeNextNano;
    private long rewindUntilNano;

    private final ConcurrentLinkedQueue<InputEvent> inputQueue = new ConcurrentLinkedQueue<>();
    private volatile RenderSnapshot snapshot;

    private record Milestone(int combo, double life, double maxLife) {}

    public Game(Settings settings, StorageManager storage, AudioManager audio) {
        this.settings = settings;
        this.storage = storage;
        this.audio = audio;
        for (int i = 0; i < lanes.length; i++) lanes[i] = new Lane(i);
        lastTickNano = clock.getAsLong();
        applyLanePalette();
    }

    // ------------------------------------------------------------------ accessors
    /** Replaces the nanoTime source (tests drive a virtual clock). */
    public synchronized void setClock(LongSupplier c) { this.clock = c; this.lastTickNano = c.getAsLong(); }
    /** Keeps the logical camera (hit-effect positions) in step with the painted panel size. */
    public synchronized void resizeCamera(double w, double h) { camera.resize(w, h); }
    private double songNow() { return audio.songTimeAtNano(clock.getAsLong()); }

    public void setListener(Listener l) { listener = l == null ? new Listener() {} : l; }
    public synchronized State state() { return state; }
    public synchronized boolean isPlaying() { return state == State.PLAYING; }
    public RenderSnapshot snapshot() { return snapshot; }
    public synchronized Beatmap beatmap() { return beatmap; }
    public synchronized ScoreManager score() { return score; }
    public synchronized Difficulty playDifficulty() { return playDifficulty; }
    public synchronized Mods mods() { return mods.copy(); }
    public synchronized PracticeLoop practiceLoop() { return practiceLoop; }
    public synchronized boolean isReplayPlayback() { return replayPlayback; }
    public synchronized boolean lastRunWasNewBest() { return lastRunNewBest; }
    public AudioManager audio() { return audio; }

    /** Seconds a note is visible before its hit time (the note-speed setting scales it). */
    public double reactionTime() {
        double speed = Math.max(settings.noteSpeed, 0.01);
        return BASE_REACTION_TIME / speed;
    }

    // ------------------------------------------------------------------ configuration
    public synchronized void loadBeatmap(Beatmap bm) { this.beatmap = bm; }

    /** Easy/Normal/Hard/Expert; hand-charted imports are always forced to Normal. */
    public synchronized void setPlayDifficulty(String difficultyId) {
        if (beatmap != null && !beatmap.allowsDifficultyModifiers) {
            playDifficulty = Difficulty.get(Difficulty.DEFAULT_ID);
            return;
        }
        playDifficulty = Difficulty.get(difficultyId);
    }

    public synchronized void setMods(Mods selection) {
        Mods m = selection == null ? new Mods() : selection.copy();
        if (beatmap != null && !beatmap.allowsDifficultyModifiers) m.speedRate = Mods.DEFAULT_SPEED_RATE;
        this.mods = m;
        this.modsText = m.hudText();
    }

    /** Loads a recorded replay to drive input for the NEXT start() ("watch your PB"). */
    public synchronized void loadReplay(List<double[]> events) { this.replayEvents = events; }

    private void applyLanePalette() {
        Lane.LaneColor[] p = settings.colorblindMode ? Lane.COLORS_COLORBLIND : Lane.COLORS;
        for (int i = 0; i < lanes.length; i++) lanes[i].color = p[i % p.length];
        colorblindApplied = settings.colorblindMode;
    }

    private double computeLeadInSeconds() {
        double first = beatmap.notes.isEmpty() ? 0 : beatmap.notes.get(0).time;
        return Math.max(AudioManager.MIN_PREROLL_SECONDS, reactionTime() - first);
    }

    // ------------------------------------------------------------------ lifecycle
    /** Starts (or restarts) the loaded beatmap. Pass null to keep the last difficulty. */
    public synchronized void start(String difficultyId) {
        if (beatmap == null) throw new IllegalStateException("No beatmap loaded");
        if (difficultyId != null) setPlayDifficulty(difficultyId);
        audio.init();
        applyLanePalette();
        laneLabelsCache = null;
        inputQueue.clear();
        for (Lane l : lanes) { l.pressed = false; l.pressGlow = 0; }
        particles.clear();
        judgementPulse = comboFlash = comboBounce = 0;
        milestoneCelebration = null;

        replayPlayback = replayEvents != null;
        replayCursor = 0;
        lastRunNewBest = false;

        double resumeAt = practiceLoop != null ? practiceLoop.checkpoint : 0;
        resetRuntimeState(resumeAt);

        audio.setPlaybackRate(mods.speedRate);
        double leadIn = practiceLoop != null ? reactionTime() : computeLeadInSeconds();
        audio.scheduleSong(beatmap, leadIn, resumeAt);

        state = State.PLAYING;
        lastNano = -1;
        pendingSlides.clear();
        songCountdownIndex = 0;
        songCountdownDone = false;
    }

    /** Practice mode: loop [loopStart, loopEnd) until exitPractice()/stop(). */
    public synchronized void startPractice(String difficultyId, double loopStart, double loopEnd) {
        if (beatmap == null) throw new IllegalStateException("No beatmap loaded");
        double len = beatmap.length;
        double s = Math.max(0, Math.min(loopStart, len - 1));
        double e = Math.max(s + 1, Math.min(loopEnd, len));
        practiceLoop = new PracticeLoop(s, e);
        start(difficultyId);
        reportAchievementEvent("practice_started", new Achievements.Context());
    }

    public synchronized void exitPractice() { practiceLoop = null; }

    private void loopPracticeSection(boolean resetCheckpoint) {
        if (resetCheckpoint) practiceLoop.checkpoint = practiceLoop.start;
        double leadIn = reactionTime();
        double resumeAt = practiceLoop.checkpoint;
        resetRuntimeState(resumeAt);
        audio.scheduleSong(beatmap, leadIn, resumeAt);
    }

    private void advancePracticeCheckpoint(double songTime) {
        if (practiceLoop == null) return;
        double steps = Math.floor((songTime - practiceLoop.start) / PRACTICE_CHECKPOINT_INTERVAL_SEC);
        double candidate = practiceLoop.start + steps * PRACTICE_CHECKPOINT_INTERVAL_SEC;
        if (candidate > practiceLoop.checkpoint && candidate < practiceLoop.end) practiceLoop.checkpoint = candidate;
    }

    /** Instant rewind to the checkpoint, then a real-time freeze before play resumes. */
    private void beginPracticeRewind() {
        if (practiceLoop == null || state != State.PLAYING) return;
        double checkpoint = practiceLoop.checkpoint;
        resetRuntimeState(checkpoint);
        audio.freezeAt(checkpoint);
        state = State.PRACTICE_REWINDING;
        rewindUntilNano = lastTickNano + PRACTICE_REWIND_FREEZE_NS;
        publishSnapshot(songNow());
    }

    private void finishPracticeRewind() {
        loopPracticeSection(false);
        state = State.PLAYING;
        lastNano = -1;
    }

    private void resetRuntimeState(double resumeAt) {
        score.reset();
        pausedDuringRun = false;
        replayRecording = new ArrayList<>();
        for (Note n : beatmap.notes) {
            if (n.time < resumeAt) {
                // never presented this lap: silently judged, no score effect
                n.resetRuntime();
                n.judged = true;
                continue;
            }
            n.resetRuntime();
        }
        laneCursors = new int[lanes.length];
        activeHolds.clear();
        brokenHolds.clear();
        visibleNotes.clear();
    }

    public synchronized void stop() {
        state = State.IDLE;
        audio.stopSong();
        inputQueue.clear();
        activeHolds.clear();
        practiceLoop = null;
        replayEvents = null;
        replayPlayback = false;
        snapshot = null;
    }

    public synchronized void togglePause() {
        if (state == State.PLAYING) {
            drainInput();                 // inputs stamped before the pause still count
            state = State.PAUSED;
            pausedDuringRun = true;
            audio.pause(clock.getAsLong());
            listener.onPauseChange(true);
        } else if (state == State.PAUSED) {
            beginResumeCountdown();
        }
        // RESUMING / PRACTICE_REWINDING: ignored until they finish on their own
    }

    private void beginResumeCountdown() {
        state = State.RESUMING;
        listener.onPauseChange(false);
        resumeStep = 0;
        resumeNextNano = lastTickNano;
        // fire first step immediately via tick
    }

    private void advanceResume(long nowNano) {
        if (nowNano < resumeNextNano) return;
        if (resumeStep < RESUME_LABELS.length) {
            boolean go = resumeStep == RESUME_LABELS.length - 1;
            listener.onCountdown(RESUME_LABELS[resumeStep], go);
            audio.playCountdownBeep(go);
            resumeStep++;
            resumeNextNano = nowNano + RESUME_COUNTDOWN_TICK_NS;
        } else {
            audio.resumeSong();
            state = State.PLAYING;
            lastNano = -1;
        }
    }

    // ------------------------------------------------------------------ input
    /** Thread-safe entry point for lane events; nano is the System.nanoTime() the key event was received. */
    public void submitLane(int lane, boolean down, long nano) {
        if (lane < 0 || lane >= Beatmap.LANES) return;
        if (replayPlayback) return; // the ghost owns input; live keys must not mix in
        inputQueue.add(new InputEvent(lane, down, nano));
    }

    private void drainInput() {
        InputEvent e;
        while ((e = inputQueue.poll()) != null) {
            if (state == State.PLAYING) {
                double t = audio.songTimeAtNano(e.nano);
                if (e.down) handleLaneDown(e.lane, t); else handleLaneUp(e.lane, t);
            } else if (!e.down) {
                lanes[e.lane].release();
            }
        }
    }

    // ------------------------------------------------------------------ frame
    /** One frame of the game thread: judge queued inputs at their audio-clock times, then update + snapshot. */
    public synchronized void tick(long nowNano) {
        lastTickNano = nowNano;
        try {
            switch (state) {
                case PLAYING -> {
                    drainInput();
                    if (state != State.PLAYING) break;
                    double dt = lastNano < 0 ? 0 : Math.min(Math.max(0, (nowNano - lastNano) / 1e9), 1.0 / 15);
                    lastNano = nowNano;
                    update(dt, audio.songTimeAtNano(nowNano));
                    if (state == State.PLAYING || state == State.PRACTICE_REWINDING) publishSnapshot(audio.songTimeAtNano(nowNano));
                }
                case RESUMING -> {
                    drainInput();
                    advanceResume(nowNano);
                    publishSnapshot(songNow());
                }
                case PRACTICE_REWINDING -> {
                    drainInput();
                    if (nowNano >= rewindUntilNano) finishPracticeRewind();
                    else publishSnapshot(songNow());
                }
                case PAUSED -> { drainInput(); }
                default -> inputQueue.clear();
            }
        } catch (RuntimeException err) {
            err.printStackTrace();
            state = State.IDLE;
            audio.stopSong();
            snapshot = null;
            listener.onError(err);
        }
    }

    private void updateSongStartCountdown(double songTime) {
        if (songCountdownDone) return;
        if (songCountdownIndex < SONG_START_STEPS.length
                && songTime >= SONG_START_STEPS[songCountdownIndex].at - SONG_START_COUNTDOWN_EPSILON) {
            CountdownStep step = SONG_START_STEPS[songCountdownIndex];
            listener.onCountdown(step.label, step.isGo);
            audio.playCountdownBeep(step.isGo);
            songCountdownIndex++;
        }
        if (songCountdownIndex >= SONG_START_STEPS.length) songCountdownDone = true;
    }

    /** Package-visible so tests can step the simulation with an explicit dt/songTime. */
    void update(double dt, double songTime) {
        updateSongStartCountdown(songTime);
        if (replayPlayback) pumpReplayEvents(songTime);

        for (Lane l : lanes) l.update(dt);
        particles.update(dt);
        judgementPulse = Math.max(0, judgementPulse - dt * 3);
        comboFlash = Math.max(0, comboFlash - dt * 2);
        comboBounce = Math.max(0, comboBounce - dt * 6);
        if (milestoneCelebration != null) {
            double life = milestoneCelebration.life - dt;
            milestoneCelebration = life <= 0 ? null : new Milestone(milestoneCelebration.combo, life, milestoneCelebration.maxLife);
        }
        pendingSlides.removeIf(s -> s.expiresAt <= songTime);

        // Active holds: iterate a copy - resolving a hold mutates the set.
        for (Note note : new ArrayList<>(activeHolds)) {
            if (!activeHolds.contains(note)) continue;
            Camera.Edges edges = camera.laneEdges(note.lane, 0);
            particles.emitHoldTrail((edges.left + edges.right) / 2, edges.y, ParticleSystem.hex(lanes[note.lane].color.core()));
            updateHoldTick(note, songTime);

            double pulse = HOLD_GLOW_LEVEL + Math.sin(songTime * HOLD_GLOW_PULSE_HZ) * HOLD_GLOW_PULSE;
            lanes[note.lane].pressGlow = Math.max(lanes[note.lane].pressGlow, pulse);

            if (songTime >= note.endTime()) {
                resolveHoldRelease(note, songTime);
                if (state != State.PLAYING) return;
            } else if (!lanes[note.lane].pressed) {
                resolveHoldRelease(note, songTime); // backstop: keyup never arrived
                if (state != State.PLAYING) return;
            }
        }

        brokenHolds.removeIf(n -> songTime >= n.endTime());

        double missWindowMs = ScoreManager.scaledWindow(Judgement.BAD, playDifficulty.hitWindowMultiplier);
        double visibleBound = reactionTime() * 1.05;
        visibleNotes.clear();

        for (int lane = 0; lane < laneCursors.length; lane++) {
            List<Note> laneNotes = beatmap.notesInLane(lane);
            int cursor = laneCursors[lane];
            while (cursor < laneNotes.size() && laneNotes.get(cursor).judged) cursor++;

            for (int i = cursor; i < laneNotes.size(); i++) {
                Note note = laneNotes.get(i);
                double untilVisible = note.time - songTime;
                if (untilVisible > visibleBound) break;
                if (note.judged) continue;

                if (note.type == NoteType.GOLDEN && ThreadLocalRandom.current().nextDouble() < dt * 6) {
                    Camera.Edges edges = camera.laneEdges(note.lane, Math.max(untilVisible / reactionTime(), 0));
                    particles.emitGoldenSparkle((edges.left + edges.right) / 2, edges.y);
                }

                if (-untilVisible * 1000 > missWindowMs) {
                    judgeNote(note, Judgement.MISS, songTime);
                    if (state != State.PLAYING) return; // rewind/finish reset the structures under us
                }
                if (!note.judged) visibleNotes.add(note);
            }

            while (cursor < laneNotes.size() && laneNotes.get(cursor).judged) cursor++;
            laneCursors[lane] = cursor;
        }

        if (practiceLoop != null) {
            advancePracticeCheckpoint(songTime);
            if (songTime >= practiceLoop.end) loopPracticeSection(true);
            else if (!score.isAlive()) beginPracticeRewind();
        } else if (!score.isAlive()) {
            finish();
        } else if (songTime >= beatmap.length) {
            finish();
        }
    }

    // ------------------------------------------------------------------ lane events
    private void handleLaneDown(int laneIndex, double songTime) {
        if (state != State.PLAYING) return;
        lanes[laneIndex].press();
        replayRecording.add(new double[]{songTime, laneIndex, 1});

        for (int i = 0; i < pendingSlides.size(); i++) {
            if (pendingSlides.get(i).lane == laneIndex) {
                pendingSlides.remove(i);
                double[] p = laneHitPoint(laneIndex);
                particles.emitHitBurst(p[0], p[1], ParticleSystem.hex(lanes[laneIndex].color.core()), 0.6);
                break;
            }
        }

        Note candidate = findJudgeableNote(laneIndex, songTime);
        if (candidate == null) return;

        double deltaMs = (songTime - candidate.time) * 1000;
        Judgement judgement = ScoreManager.classify(Math.abs(deltaMs), playDifficulty.hitWindowMultiplier);
        if (judgement == null) return; // outside every window - the miss sweep handles it

        judgeNote(candidate, judgement, songTime);

        if (candidate.isHold() && judgement != Judgement.MISS && state == State.PLAYING) {
            candidate.holdActive = true;
            activeHolds.add(candidate);
        }
        if (candidate.type == NoteType.SLIDE && candidate.direction != null) {
            int target = "right".equals(candidate.direction) ? candidate.lane + 1 : candidate.lane - 1;
            if (target >= 0 && target < lanes.length) {
                pendingSlides.add(new PendingSlide(target, songTime + SLIDE_FOLLOWUP_WINDOW));
            }
        }
    }

    private void handleLaneUp(int laneIndex, double songTime) {
        if (state != State.PLAYING) return;
        lanes[laneIndex].release();
        replayRecording.add(new double[]{songTime, laneIndex, 0});
        for (Note note : new ArrayList<>(activeHolds)) {
            if (note.lane == laneIndex) {
                resolveHoldRelease(note, songTime);
                break; // at most one active hold per lane
            }
        }
    }

    /**
     * Fires every recorded event whose time has been reached. Unlike the original (which judged at
     * the pump time) each event is judged at its RECORDED time, so a dropped frame can't skew the
     * ghost - the replay reproduces the original run regardless of frame rate.
     */
    private void pumpReplayEvents(double songTime) {
        while (replayCursor < replayEvents.size() && replayEvents.get(replayCursor)[0] <= songTime) {
            double[] ev = replayEvents.get(replayCursor);
            replayCursor++;
            int lane = (int) ev[1];
            if (lane < 0 || lane >= lanes.length) continue;
            if (ev[2] != 0) handleLaneDown(lane, ev[0]); else handleLaneUp(lane, ev[0]);
            if (state != State.PLAYING) return;
        }
    }

    private Note findJudgeableNote(int laneIndex, double songTime) {
        List<Note> laneNotes = beatmap.notesInLane(laneIndex);
        double maxDeltaMs = ScoreManager.scaledWindow(Judgement.BAD, playDifficulty.hitWindowMultiplier) + 5;
        Note best = null;
        double bestDelta = Double.POSITIVE_INFINITY;
        for (int i = laneCursors[laneIndex]; i < laneNotes.size(); i++) {
            Note note = laneNotes.get(i);
            if (note.judged) continue;
            if ((note.time - songTime) * 1000 > maxDeltaMs) break;
            double deltaMs = Math.abs(songTime - note.time) * 1000;
            if (deltaMs <= maxDeltaMs && deltaMs < bestDelta) { best = note; bestDelta = deltaMs; }
        }
        return best;
    }

    // ------------------------------------------------------------------ judging
    private void judgeNote(Note note, Judgement judgement, double songTime) {
        note.judged = true;
        note.judgement = judgement;
        note.missed = judgement == Judgement.MISS;
        note.visualHitAt = songTime;

        boolean golden = note.type == NoteType.GOLDEN;
        int previousCombo = score.combo;
        int points = score.applyJudgement(judgement, golden);
        applyNoFailFloor();

        double[] p = laneHitPoint(note.lane);
        Lane.LaneColor color = lanes[note.lane].color;

        if (judgement == Judgement.MISS) {
            particles.emitMissFlash(p[0], p[1]);
            audio.playMissSfx();
            applySuddenDeathOnMiss();
            triggerScreenShakeIfEnabled();
            beginPracticeRewind();
        } else {
            double intensity = judgement == Judgement.PERFECT ? 1.2 : judgement == Judgement.GREAT ? 0.9 : 0.6;
            particles.emitHitBurst(p[0], p[1], ParticleSystem.hex(golden ? "#FFD75E" : color.core()), intensity);
            particles.emitJudgementText(p[0], p[1] - 30, judgement.name(), judgementColor(judgement));
            audio.playHitSfx(judgement);
            judgementPulse = 1;
            comboBounce = 1;
            if (score.combo > 0 && score.combo % 25 == 0) {
                comboFlash = 1;
                audio.playComboMilestoneSfx();
            }
            checkComboMilestone(previousCombo);
        }
        listener.onJudgement(judgement, points);
    }

    private void applyNoFailFloor() {
        if (mods.noFail && score.health <= 0) score.health = 1;
    }

    private void applySuddenDeathOnMiss() {
        if (mods.suddenDeath && state == State.PLAYING && practiceLoop == null) finish();
    }

    private static boolean isComboMilestone(int combo) {
        for (int m : COMBO_MILESTONES) if (m == combo) return true;
        int last = COMBO_MILESTONES[COMBO_MILESTONES.length - 1];
        return combo > last && combo % COMBO_MILESTONE_REPEAT_INTERVAL == 0;
    }

    private void checkComboMilestone(int previousCombo) {
        int combo = score.combo;
        if (combo == previousCombo || !isComboMilestone(combo)) return;
        milestoneCelebration = new Milestone(combo, COMBO_MILESTONE_CELEBRATION_SECONDS, COMBO_MILESTONE_CELEBRATION_SECONDS);
        for (int lane = 0; lane < lanes.length; lane++) {
            double[] p = laneHitPoint(lane);
            particles.emitHitBurst(p[0], p[1], ParticleSystem.hex("#FFD75E"), 1.4);
        }
        audio.playComboMilestoneBigSfx();
        Achievements.Context ctx = new Achievements.Context();
        ctx.combo = combo;
        reportAchievementEvent("combo_milestone", ctx);
    }

    private void reportAchievementEvent(String event, Achievements.Context ctx) {
        for (Achievements.Achievement a : Achievements.evaluate(event, ctx, storage)) listener.onAchievementUnlocked(a);
    }

    // ------------------------------------------------------------------ holds
    private void updateHoldTick(Note note, double songTime) {
        double elapsed = Math.max(0, songTime - note.time);
        int ticksDue = (int) Math.floor(elapsed / HOLD_TICK_INTERVAL_SECONDS);
        if (ticksDue > note.holdTicksAwarded) {
            int newTicks = ticksDue - note.holdTicksAwarded;
            note.holdTicksAwarded = ticksDue;
            score.score += HOLD_TICK_SCORE * newTicks; // deliberately not combo-scaled, not a judgement
            comboBounce = Math.max(comboBounce, 0.4);
        }
    }

    private void resolveHoldRelease(Note note, double songTime) {
        double deltaMs = (note.endTime() - songTime) * 1000;
        if (deltaMs <= 0) { completeHold(note, Judgement.PERFECT); return; } // never punish holding too long
        Judgement rel = ScoreManager.classifyRelease(deltaMs, playDifficulty.hitWindowMultiplier);
        if (rel != null) completeHold(note, rel); else breakHold(note);
    }

    private void completeHold(Note note, Judgement releaseJudgement) {
        note.holdActive = false;
        note.holdComplete = true;
        activeHolds.remove(note);

        double multiplier = releaseJudgement == Judgement.GOOD ? 0.6 : 1.0;
        int points = (int) Math.floor(HOLD_COMPLETION_SCORE_PER_SECOND * note.duration * multiplier + 0.5); // JS Math.round
        score.score += points;
        int previousCombo = score.combo;
        score.bumpComboForHoldTail();
        checkComboMilestone(previousCombo);

        double[] p = laneHitPoint(note.lane);
        double intensity = releaseJudgement == Judgement.PERFECT ? 1.0 : 0.7;
        particles.emitHitBurst(p[0], p[1], ParticleSystem.hex(lanes[note.lane].color.core()), intensity);
        particles.emitJudgementText(p[0], p[1] - 30, releaseJudgement.name() + " HOLD", judgementColor(releaseJudgement));
        audio.playHitSfx(releaseJudgement == Judgement.PERFECT ? Judgement.PERFECT : Judgement.GREAT);
        comboBounce = 1;
        listener.onJudgement(releaseJudgement, points);
    }

    private void breakHold(Note note) {
        note.holdActive = false;
        note.holdBroken = true;
        activeHolds.remove(note);
        brokenHolds.add(note); // dimmed remainder stays visible until its tail scrolls past

        int points = score.applyJudgement(Judgement.MISS);
        applyNoFailFloor();
        double[] p = laneHitPoint(note.lane);
        particles.emitMissFlash(p[0], p[1]);
        audio.playMissSfx();
        applySuddenDeathOnMiss();
        triggerScreenShakeIfEnabled();
        listener.onJudgement(Judgement.MISS, points);
        beginPracticeRewind();
    }

    private double[] laneHitPoint(int lane) {
        Camera.Edges e = camera.laneEdges(lane, 0);
        return new double[]{(e.left + e.right) / 2, e.y};
    }

    private int judgementColor(Judgement j) { return ParticleSystem.hex(j.displayColor(settings.colorblindMode)); }

    private void triggerScreenShakeIfEnabled() {
        if (settings.screenShake && !settings.reducedMotion) listener.onScreenShake();
    }

    // ------------------------------------------------------------------ finish
    private void finish() {
        state = State.FINISHED;
        double playTime = Math.max(0, songNow()); // read BEFORE stopSong
        audio.stopSong();
        snapshot = null;

        ScoreManager.Result result = score.buildResult(playTime);
        if (!replayPlayback) {
            var prev = storage.record(beatmap.id);
            boolean isNewBest = prev == null || result.score > prev.bestScore;
            lastRunNewBest = isNewBest;

            storage.recordSongResult(beatmap.id, result, playDifficulty.id);
            Achievements.Context ctx = new Achievements.Context();
            ctx.result = result;
            ctx.difficultyId = playDifficulty.id;
            ctx.mods = mods.copy();
            ctx.pausedDuringRun = pausedDuringRun;
            reportAchievementEvent("song_finished", ctx);

            if (isNewBest && !replayRecording.isEmpty()) storage.saveReplay(beatmap.id, new ArrayList<>(replayRecording));
        }
        replayEvents = null;
        listener.onFinish(result);
    }

    // ------------------------------------------------------------------ snapshot
    private static String formatTime(double current, double total) {
        return fmt(Math.max(0, current)) + " / " + fmt(total);
    }

    private static String fmt(double s) {
        int sec = (int) Math.floor(s);
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    private void publishSnapshot(double songTime) {
        if (beatmap == null) return;
        String diffLabel;
        if (beatmap.difficulty != null && !beatmap.difficulty.isEmpty()) {
            diffLabel = !beatmap.allowsDifficultyModifiers ? beatmap.difficulty
                    : beatmap.difficulty + " · " + playDifficulty.label;
        } else diffLabel = playDifficulty.label;

        String practiceText = practiceLoop == null ? null
                : "PRACTICE · " + formatTime(practiceLoop.start, practiceLoop.end).replace(" / ", "–");
        RenderSnapshot.Hud hud = new RenderSnapshot.Hud(beatmap.title, diffLabel, score.score, score.accuracy(),
                score.health, score.combo, comboBounce,
                Math.max(0, Math.min(1, songTime / beatmap.length)), formatTime(songTime, beatmap.length),
                settings.largeUI, modsText, practiceText);

        if (laneLabelsCache == null) {
            laneLabelsCache = new String[lanes.length];
            for (int i = 0; i < lanes.length; i++) laneLabelsCache[i] = InputManager.keyLabel(settings.keys[i]);
        }

        List<RenderSnapshot.NoteView> views = new ArrayList<>(visibleNotes.size() + activeHolds.size() + brokenHolds.size());
        for (Note n : visibleNotes) views.add(view(n));
        for (Note n : activeHolds) views.add(view(n));
        for (Note n : brokenHolds) views.add(view(n));

        List<RenderSnapshot.ParticleView> pv = new ArrayList<>();
        for (ParticleSystem.Particle p : particles.pool) {
            if (p.active) pv.add(new RenderSnapshot.ParticleView(p.x, p.y, p.size, p.startSize, p.rotation, p.life, p.maxLife, p.argb, p.shape));
        }
        List<RenderSnapshot.TextView> tv = new ArrayList<>();
        for (ParticleSystem.FloatingText t : particles.textPool) {
            if (t.active) tv.add(new RenderSnapshot.TextView(t.x, t.y, t.scale, t.life, t.maxLife, t.text, t.argb));
        }

        double[] glow = new double[lanes.length];
        boolean[] pressed = new boolean[lanes.length];
        Lane.LaneColor[] colors = new Lane.LaneColor[lanes.length];
        for (int i = 0; i < lanes.length; i++) { glow[i] = lanes[i].pressGlow; pressed[i] = lanes[i].pressed; colors[i] = lanes[i].color; }

        RenderSnapshot.Milestone ms = milestoneCelebration == null ? null
                : new RenderSnapshot.Milestone(milestoneCelebration.combo, milestoneCelebration.life, milestoneCelebration.maxLife);

        snapshot = new RenderSnapshot(songTime, reactionTime(), colors, glow, pressed, laneLabelsCache, views, pv, tv,
                judgementPulse, comboFlash, ms, mods.hidden, settings.reducedMotion, colorblindApplied, hud);
    }

    private static RenderSnapshot.NoteView view(Note n) {
        return new RenderSnapshot.NoteView(n.lane, n.type, n.time, n.endTime(), n.duration, n.direction, n.pairLane,
                n.judged, n.missed, n.holdActive, n.holdComplete, n.holdBroken, n.judgement, n.visualHitAt);
    }

    /** For tests/diagnostics. */
    synchronized List<Note> debugActiveHolds() { return Collections.unmodifiableList(new ArrayList<>(activeHolds)); }
}
