package game;

// using enum for constant naming
public enum NoteType {
    TAP, HOLD;

    public static NoteType parse(String s) {
        if (s == null) return TAP;
        switch (s.toLowerCase().trim()) {
            case "hold" -> {return HOLD;}
            default -> {return TAP;}
        }
    }
}