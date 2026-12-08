package models;

import java.util.ArrayList;
import java.util.List;

/**
 * Raw chart as stored in JSON (built-in charts and converted imports share this
 * exact shape - PULSE-native units: SECONDS and 1-indexed lanes).
 */
public class ChartData {
    public String id;
    public String title;
    public String artist;
    public String difficulty;
    public double bpm;
    public double offset;
    public double length;
    public String cover;
    public Double previewStart;   // seconds
    public Double previewTime;    // osu!-style milliseconds alias
    public List<RawNote> notes = new ArrayList<>();

    public static class RawNote {
        public double time;
        public int lane = 1;
        public String type = "tap";
        public Double duration;
        public String direction;
        public Integer pairLane;

        public RawNote() {}

        public RawNote(double time, int lane, String type) {
            this.time = time;
            this.lane = lane;
            this.type = type;
        }
    }
}
