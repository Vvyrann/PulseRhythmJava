package game;

public class Note {
    public final int id;
    public final int lane; // 0-index is purple, 3-index is red
    public final NoteType type;
    public final long timeMs; // timing for when to hit the note
    public final long durationMs; // window for note hits

    // runtime state
    public boolean hit;
    public boolean missed;
    public boolean holding;
    public Judgement holdJudgement;
    
    public Note(int id, int lane, NoteType type, long timeMs, long durationMs){
        this.id = id;
        this.lane = lane;
        this.type = type;
        this.timeMs = timeMs;
        this.durationMs = durationMs;
    }

    public long endTimeMs(){
        return timeMs + durationMs;
    }

    public boolean isHold(){
        return type == NoteType.HOLD;
    }

    // check if it works
    public boolean isResolved(){
        return hit || missed;
    }

    // this prevents the game from recreating notes everytime you play the map again
    public void resetRuntime() {
        this.hit = false;
        this.missed = false;
        this.holding = false;
        this.holdJudgement = null;
    }
}
