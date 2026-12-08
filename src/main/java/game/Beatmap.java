package game;

import java.util.ArrayList;
import java.util.List;
import java.util.Collections;

public class Beatmap {
    private final String title, audioPath;
    private final Difficulty d;
    private final int laneCount;
    private final double bpm;
    private final List<Note> notes;

    public Beatmap(String title, String audioPath, Difficulty d, int laneCount, double bpm, List<Note> notes){
        this.title = title != null ? title : "Untitled";
        if(audioPath == null || audioPath.isBlank()){
            throw new IllegalArgumentException("Audio path must not be null or empty.");
        }
        this.audioPath = audioPath;
        if(d == null){
            throw new IllegalArgumentException("Difficulty must not be null.");
        }
        this.d = d;
        if(laneCount <= 0){
            throw new IllegalArgumentException("Lane count must be positive.");
        }
        this.laneCount = laneCount;
         if(bpm <= 0 || !Double.isFinite(bpm)){
            throw new IllegalArgumentException("BPM must be positive.");
        }
        this.bpm = bpm;
        this.notes = notes != null ? notes : new ArrayList<>();
        this.notes.sort((a, b) -> Long.compare(a.timeMs, b.timeMs));
    }

    public String getTitle(){
        return title;
    }

    public String getAudioPath(){
        return audioPath;
    }

    public Difficulty getDifficulty(){
        return d;
    }

    public int getLaneCount(){
        return laneCount;
    }

    public double getBpm(){
        return bpm;
    }

    // return read-only notes
    public List<Note> getNotes(){
        return Collections.unmodifiableList(notes);
    }
}
