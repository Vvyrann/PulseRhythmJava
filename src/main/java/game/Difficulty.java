package game;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Player-facing Easy / Normal / Hard / Expert modifier (port of Difficulty.js).
 * hitWindowMultiplier scales all timing windows; density feeds the AutoMapper.
 */
public final class Difficulty {

    /** AutoMapper note-density knobs. */
    public static final class Density {
        public final double sensitivityMultiplier, minIntervalMultiplier, chordChance, coincidenceWindowMultiplier;
        public final boolean vocalEnabled;

        Density(double sens, double minInt, boolean vocal, double chord, double coinc) {
            this.sensitivityMultiplier = sens;
            this.minIntervalMultiplier = minInt;
            this.vocalEnabled = vocal;
            this.chordChance = chord;
            this.coincidenceWindowMultiplier = coinc;
        }
    }

    public final String id;
    public final String label;
    public final String description;
    public final double hitWindowMultiplier;
    public final Density density;

    private Difficulty(String id, String label, String description, double hitWindowMultiplier, Density density) {
        this.id = id;
        this.label = label;
        this.description = description;
        this.hitWindowMultiplier = hitWindowMultiplier;
        this.density = density;
    }

    public static final String DEFAULT_ID = "normal";
    private static final Map<String, Difficulty> ALL = new LinkedHashMap<>();

    static {
        ALL.put("easy", new Difficulty("easy", "Easy", "Far fewer notes, mostly on the downbeat.", 1.25,
                new Density(1.0, 1.5, false, 0, 1.0)));
        ALL.put("normal", new Difficulty("normal", "Normal", "Standard note density - the way each chart was authored.", 1.0,
                new Density(1.0, 1.3, true, 0, 1.0)));
        ALL.put("hard", new Difficulty("hard", "Hard", "High density: subdivisions, off-beats, and chords.", 0.85,
                new Density(1.0, 1.0, true, 0.15, 1.0)));
        ALL.put("expert", new Difficulty("expert", "Expert", "Maximum density, punishing timing - unlocked by clearing a song on Hard.", 0.65,
                new Density(0.8, 0.7, true, 0.35, 1.3)));
    }

    /** Always returns a valid profile; unknown ids fall back to Normal. */
    public static Difficulty get(String id) {
        Difficulty d = id == null ? null : ALL.get(id);
        return d != null ? d : ALL.get(DEFAULT_ID);
    }

    public static Iterable<Difficulty> all() { return ALL.values(); }
}
