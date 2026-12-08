package game;

/**
 * Judgement tiers with their per-tier properties (Note.js's JUDGEMENT_META).
 * Colors are hex strings so the game package stays free of AWT.
 */
public enum Judgement {
    PERFECT("#FFD75E", null, 1.0, 0.25),
    GREAT("#4CF3FF", null, 0.8, 0.20),
    GOOD("#5CFFA6", "#009E73", 0.5, 0.16),
    BAD("#FF9F5F", "#E69F00", 0.2, 0.14),
    MISS("#FF5F6D", "#D55E00", 0.0, 0.0);

    public final String color;
    /** Okabe-Ito colorblind-safe replacement, or null when the default is already safe. */
    public final String colorblindColor;
    /** Accuracy weight (0..1). */
    public final double weight;
    /** Relative hit-sfx gain, used to derive hit-sound velocity. */
    public final double sfxGain;

    Judgement(String color, String colorblindColor, double weight, double sfxGain) {
        this.color = color;
        this.colorblindColor = colorblindColor;
        this.weight = weight;
        this.sfxGain = sfxGain;
    }

    public String displayColor(boolean colorblind) {
        return colorblind && colorblindColor != null ? colorblindColor : color;
    }

    /** Hit-sound velocity relative to PERFECT (AudioManager.playHitSfx). */
    public double velocity() {
        return PERFECT.sfxGain > 0 ? sfxGain / PERFECT.sfxGain : 1.0;
    }
}
