package models;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** One entry of the song-select list (built-in or imported), with its chart difficulties. */
public final class SongGroup {
    public record Diff(String id, String label, double bpm, double length) {}

    public String id;
    public String title;
    public String artist;
    public String creator = "";
    public boolean imported;
    public double previewStart;
    /** Classpath resource of a built-in cover (e.g. /assets/images/cover-x.png), else null. */
    public String coverResource;
    /** Cover image file for imported songs, else null. */
    public Path coverPath;
    public final List<Diff> difficulties = new ArrayList<>();

    public double length() {
        double m = 0;
        for (Diff d : difficulties) m = Math.max(m, d.length());
        return m;
    }

    public double bpm() { return difficulties.isEmpty() ? 0 : difficulties.get(0).bpm(); }
}
