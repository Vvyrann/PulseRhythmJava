package models;

import java.util.ArrayList;
import java.util.List;

/** Persisted metadata of one imported song (song.json inside its folder). Port of the IndexedDB song record. */
public class SongRecord {
    public String id;
    public String title;
    public String artist;
    public String creator = "";
    public String source = "";
    public List<String> tags = new ArrayList<>();
    public long importedAt;
    public Double previewStart;          // seconds, null = use default
    public String audioFile;             // file name inside the song folder
    public String audioMimeType;
    public String coverFile;             // nullable
    public boolean autoMapped;
    public List<DifficultyRecord> difficulties = new ArrayList<>();

    public static class DifficultyRecord {
        public String id;
        public String version;
        public double bpm;
        public double length;
        public int noteCount;
        public String chartFile;         // chart JSON file name inside the song folder
    }

    public SongRecord sanitize() {
        if (tags == null) tags = new ArrayList<>();
        if (difficulties == null) difficulties = new ArrayList<>();
        if (creator == null) creator = "";
        if (source == null) source = "";
        return this;
    }
}
