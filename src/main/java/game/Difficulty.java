package game;

import java.util.LinkedHashMap;
import java.util.Map;

public class Difficulty {

    // beatmap density, how clump up the notes are
    public static class Density{
        public final double sensMult, minIntervalMult, chordChance, coincidenceWindowMult;
        public final boolean vocalEnable;

        Density(double sens, double minInt, boolean vocal, double chord, double coincidence){
            this.sensMult = sens; // sensitivity of audio detection
            this.minIntervalMult = minInt; // interval between each catch
            this.vocalEnable = vocal; // if mapping also capture audio
            this.chordChance = chord; // chances of double tap
            this.coincidenceWindowMult = coincidence; // timing on when to merge double 
        }
    }

    public final String id;
    public final String label;
    public final String description;
    public final double hitWinddowMult;
    public final Density density;

    private Difficulty(String id, String label, String description, double hitWindowMult, Denstity density){
        this.id = id;
        this.label = label;
        this.description = description;
        this.hitWinddowMult = hitWindowMult;
        this.density = density;
    }

    // using LinkedHashMap for faster iteration
    public static final String default_id = "normal";
    private static final Map<String, Difficulty> all = new LinkedHashMap<>();

    static{
        all.put("easy", new Difficulty("easy", "Easy", "Very few notes", 1.25,
            new Density(1.0, 1.5, false, 0, 1.0)));
        all.put("normal", new Difficulty("normal", "Normal", "Moderate amount of notes", 1.05,
            new Density(1.0, 1.3, true, 0,1.0)));
        all.put("hard", new Difficulty("hard", "Hard", "More notes", 0.85,
            new Density(1.0, 1.0, true, 0.15, 1.0)));
        all.put("extreme", new Difficulty("extreme", "Extreme", "Notes raining down really fast", 0.7,
            new Density(0.85, 0.75, true, 0.35, 1.3)));
    }

    // set to use default difficulty if failed to get difficulty
    public static Difficulty get(String id){
        Difficulty d = id == null ? null : all.get(id);
        return d != null ? d : all.get(default_id);
    }

    // uses iteratable for better performances
    public static Iterable<Difficulty> all() {
        return all.values();
    }
}
