package game;

// the hit accuracy of the notes
public enum Judgement {
    // I took these from OSU Mania
    PERFECT("#FFD75E", 1.0, 0.25),
    GREAT("#4CF3FF", 0.8, 0.20),
    GOOD("#5CFFA6", 0.5, 0.16),
    BAD("#FF9F5F",0.2, 0.14),
    MISS("#FF5F6D", 0.0, 0.0);

    public final String color;
    public final double weight, sfxGain; // weight for accuracy and sfxGain for hit-sound gain

    Judgement(String color, double weight, double sfxGain){
        this.color = color;
        this.weight = weight;
        this.sfxGain = sfxGain;
    }

    public String displayColor(){
        return color;
    }

    public double velocity(){
        return PERFECT.sfxGain > 0 ? sfxGain/PERFECT.sfxGain : 1.0;
    }
}
