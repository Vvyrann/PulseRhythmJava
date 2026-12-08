package game;

/** The five chart note types (ported from Note.js's NoteType). */
public enum NoteType {
    TAP, HOLD, SLIDE, DOUBLE, GOLDEN;

    /** Chart JSON uses lower-case names; unknown/missing values fall back to TAP like Note.js. */
    public static NoteType parse(String s) {
        if (s == null) return TAP;
        switch (s.toLowerCase()) {
            case "hold": return HOLD;
            case "slide": return SLIDE;
            case "double": return DOUBLE;
            case "golden": return GOLDEN;
            default: return TAP;
        }
    }
}
