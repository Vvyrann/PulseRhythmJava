package game;

import models.ChartData;

/**
 * One chart note plus the runtime state the game loop mutates (port of Note.js).
 * Note never touches audio or rendering.
 */
public final class Note {
    private static int autoId = 0;

    public final int id = autoId++;
    public final double time;         // seconds, when the note should be hit
    public final int lane;            // 0-indexed
    public final NoteType type;
    public final double duration;     // hold notes only
    public final String direction;    // slide notes only: "left" | "right"
    public final int pairLane;        // double notes only (0-indexed) or -1

    // runtime state
    public boolean judged;
    public Judgement judgement;
    public boolean holdActive;
    public boolean holdComplete;
    public boolean holdBroken;
    public boolean missed;
    public double visualHitAt = Double.NaN;
    public int holdTicksAwarded;

    public Note(ChartData.RawNote d) {
        this.time = d.time;
        this.lane = d.lane - 1;
        this.type = NoteType.parse(d.type);
        this.duration = d.duration == null ? 0 : d.duration;
        this.direction = d.direction;
        this.pairLane = d.pairLane == null ? -1 : d.pairLane - 1;
    }

    public boolean isHold() { return type == NoteType.HOLD; }

    public double endTime() { return isHold() ? time + duration : time; }

    /** 0 at the judgement line .. 1 at the spawn point. */
    public double depth(double songTime, double reactionTime) {
        return (time - songTime) / reactionTime;
    }

    void resetRuntime() {
        judged = false;
        judgement = null;
        holdActive = false;
        holdComplete = false;
        holdBroken = false;
        missed = false;
        holdTicksAwarded = 0;
    }
}
