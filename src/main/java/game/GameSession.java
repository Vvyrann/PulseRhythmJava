package game;

import input.InputManager;

// when the game is running
public class GameSession {
    private final Beatmap beatmap;
    private final InputManager inputM;
    private final ScoreManager scoreM;

    private boolean running;
    private boolean paused;

    public GameSession(Beatmap beatmap){
        if(beatmap == null){
            throw new IllegalArgumentException("Beatmap cannot be null");
        }
        this.beatmap = beatmap;
        this.inputM = new InputManager();
        this.scoreM = new ScoreManager();

        this.running = false;
        this.paused = false;
    }

    public void start(){
        // first reset the note and the manager
        for(Note note : beatmap.getNotes()){
            note.resetRuntime();
        }
        scoreM.reset();
        inputM.reset();

        startTime = System.nanoTime();
        pausedTime = 0;
        activeHold = null;

        running = true;
        paused = false;
    }
    
    public void pause(){
        if(running && !paused){
            pausedTime = getSongTimeMs();
            paused = true;
        }
    }

    public void resume(){
        if(running && paused){
            startTime = System.nanoTime() - (pausedTime * 1_000_000);
            paused = false;
        }
    }

    public Beatmap getBeatmap(){
        return beatmap;
    }

    public InputManager getInputManager(){
        return inputM;
    }

    public ScoreManager getScoreManager(){
        return scoreM;
    }

    public boolean isRunning(){
        return running;
    }

    public boolean isPaused(){
        return paused;
    }

    // setting up for song duration
    private long startTime;
    private long pausedTime;

    public long getSongTimeMs(){
        if(!running){
            return 0;
        }
        if(paused){
            return pausedTime;
        }
        // duration = current - start, also converting it into ms
        return (System.nanoTime() - startTime) / 1_000_000;
    }

    /** Synchronizes gameplay judgements to the audio player's playback clock. */
    public void synchronizeSongTime(long songTimeMs) {
        if (!running || paused) return;
        long safeTime = Math.max(0, songTimeMs);
        startTime = System.nanoTime() - safeTime * 1_000_000;
    }

    public boolean isActive(){
        return running && !paused;
    }

    public void stop(){
        running = false;
        paused = false;
        pausedTime = 0;
        inputM.reset();
        activeHold = null;
    }

    // check if note is judged
    public boolean isNoteJudged(Note note, long hitWindowMs){
        long difference = Math.abs(getSongTimeMs() - note.timeMs);
        return difference <= hitWindowMs;
    } 

    // find the closest note to the judgement line
    // Only considers notes in the requested lane.
    // Ignores notes that have already been hit or missed.
    // Finds the note closest to its scheduled hit time.
    // Returns null if no eligible note exists.
    public Note getClosestNote(int lane){
        Note closest = null;
        long smallestDiff = Long.MAX_VALUE;

        for(Note note : beatmap.getNotes()){
            // skip the notes that are not in the same lane or if the note is already resolved
            if(note.lane != lane || note.isResolved()){
                continue;
            }

            long diff = Math.abs(getSongTimeMs() - note.timeMs);
            if(diff < smallestDiff){
                smallestDiff = diff;
                closest = note;
            }
        }
        return closest;
    }

    // find the timing window (hit accuracy)
    public Judgement calcJudgement(long diff){
        Difficulty d = beatmap.getDifficulty();
        double mult = d.hitWindowMult;
        diff = Math.abs(diff);
        if(diff <= 50 * mult){
            return Judgement.PERFECT;
        }else if(diff <= 100 * mult){
            return Judgement.GREAT;
        }else if(diff <= 150 * mult){
            return Judgement.GOOD;
        }else if(diff <= 200 * mult){
            return Judgement.BAD;
        }
        return Judgement.MISS;
    }

    // tap judgement
    // What it does:
    // 1. Finds the closest unresolved note in the pressed lane.
    // 2. Ignores the note if it's a hold note.
    // 3. Checks whether the press is within the judgement window.
    // 4. Marks the note as hit and updates the score.
    // 5. Returns the judgement so the UI can display it.
    public Judgement hitTapNote(int lane){
        Note note = getClosestNote(lane);

        if(note == null || note.isHold()){
            return null;
        }

        long difference = Math.abs(getSongTimeMs() - note.timeMs);

        if(difference > 200 * beatmap.getDifficulty().hitWindowMult){
            return null;
        }

        Judgement judgement = calcJudgement(difference);

        note.hit = true;
        scoreM.record(judgement);

        return judgement;
    }

    // update misses
    // What it does:
    // - Unplayed tap notes -> MISS after their hit window expires.
    // - Unplayed hold notes -> MISS only after their endpoint.
    // - Successfully started holds → ignored because note.hit is already true.
    // - Later notes -> still checked even if an earlier hold hasn't expired.

    public void updateMisses(){
        long currentTime = getSongTimeMs();
        double hitWindow = 200 * beatmap.getDifficulty().hitWindowMult;

        for(Note note : beatmap.getNotes()){
            if(note.isResolved()){
                continue;
            }

            if(note.isHold()){
                if(currentTime >= note.endTimeMs()){
                    note.missed = true;
                    scoreM.record(Judgement.MISS);
                }
            }else if(currentTime > note.timeMs + hitWindow){
                note.missed = true;
                scoreM.record(Judgement.MISS);
            }
        }
    }

    // time for holding
    private Note activeHold;

    // This handles the initial press of a hold note. 
    // It records the initial judgement and remembers which note is being held.
    public Judgement startHoldNote(int lane){
        if(activeHold != null){
            return null;
        }
        Note note = getClosestNote(lane);

        if(note == null || !note.isHold()){
            return null;
        }

        long diff = Math.abs(getSongTimeMs() - note.timeMs);

        if(diff > 200 * beatmap.getDifficulty().hitWindowMult){
            return null;
        }
        Judgement judgement = calcJudgement(diff);

        note.hit = true;
        note.holding = true;
        note.holdJudgement = judgement;

        activeHold = note;

        return judgement;
    }

    // hold notes handling
    // - Release before endpoint -> MISS.
    // - Release at or after endpoint -> saved judgement awarded.
    public void releasedHoldNote(int lane){
        if(activeHold == null || activeHold.lane != lane){
            return;
        }

        if(getSongTimeMs() < activeHold.endTimeMs()){
            activeHold.missed = true;
            scoreM.record(Judgement.MISS);
        }else{
            scoreM.record(activeHold.holdJudgement);
        }

        activeHold.holding = false;
        activeHold = null;
    }


    // check to see if hold note was completed successful
    // If the player releases before the hold note ends, it counts as a MISS.
    // If the player releases after the note ends, no penalty is given.
    // The active hold is cleared afterward.
    
    public void updateHoldNote(){
        if(activeHold == null){
            return;
        }

        long currentTime = getSongTimeMs();

        if(currentTime >= activeHold.endTimeMs()){
            activeHold.holding = false;
            scoreM.record(activeHold.holdJudgement);
            activeHold = null;
        }
    }


    // connecting input with game session
    public Judgement onLanePressed(int lane){
        if(!isActive()){
            return null;
        }

        Note note = getClosestNote(lane);

        if(note == null){
            return null;
        }

        if(note.isHold()){
            return startHoldNote(lane);
        }

        return hitTapNote(lane);
    }

    public void onLaneReleased(int lane){
        if(!isActive()){
            return;
        }

        releasedHoldNote(lane);
    }

    // What it does:
    // 1. Finds which lane corresponds to the pressed key.
    // 2. Ignores keys that aren't assigned to a lane.
    // 3. Updates InputManager.
    // 4. Prevents keyboard auto-repeat from triggering multiple hits.
    // 5. Passes the input to our tap/hold judgement logic.
    public Judgement handleKeyPressed(int keyCode){
        int lane = inputM.getLaneForKey(keyCode);

        if(lane == -1 || !isActive()){
            return null;
        }

        inputM.keyPressed(keyCode);

        if(!inputM.consumeJustPressed(lane)){
            return null;
        }

        return onLanePressed(lane);
    }

    // time for input baby
    // - Identifies which lane the released key belongs to.
    // - Updates the pressed state in InputManager.
    // - Checks whether gameplay is active.
    // - Passes the release to hold-note handling.
    public void handleKeyReleased(int keyCode){
        int lane = inputM.getLaneForKey(keyCode);

        if(lane == -1){
            return;
        }

        inputM.keyReleased(keyCode);

        if(isActive()){
            onLaneReleased(lane);
        }
    }


}
