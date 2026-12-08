package game;

/** Gameplay mods (port of Mods.js): Hidden / Sudden Death / No Fail toggles plus a speed preset. */
public final class Mods {
    public static final double[] SPEED_PRESETS = {0.75, 1.0, 1.25, 1.5};
    public static final String[] SPEED_LABELS = {"0.75x", "1x", "1.25x", "1.5x"};
    public static final double DEFAULT_SPEED_RATE = 1.0;

    public boolean hidden;
    public boolean suddenDeath;
    public boolean noFail;
    public double speedRate = DEFAULT_SPEED_RATE;

    public Mods copy() {
        Mods m = new Mods();
        m.hidden = hidden;
        m.suddenDeath = suddenDeath;
        m.noFail = noFail;
        m.speedRate = speedRate;
        return m;
    }

    public static boolean isValidSpeedRate(double rate) {
        for (double p : SPEED_PRESETS) if (Math.abs(p - rate) < 1e-9) return true;
        return false;
    }

    /** Sudden Death and No Fail contradict each other: turning one on clears the other. */
    public void setSuddenDeath(boolean on) {
        suddenDeath = on;
        if (on) noFail = false;
    }

    public void setNoFail(boolean on) {
        noFail = on;
        if (on) suddenDeath = false;
    }

    public void setSpeedRate(double rate) {
        speedRate = isValidSpeedRate(rate) ? rate : DEFAULT_SPEED_RATE;
    }

    /** Short HUD text, e.g. "HD · SD · 1.5x" (empty when no mods are active). */
    public String hudText() {
        StringBuilder sb = new StringBuilder();
        if (hidden) sb.append("HD");
        if (suddenDeath) append(sb, "SD");
        if (noFail) append(sb, "NF");
        if (speedRate != DEFAULT_SPEED_RATE) append(sb, trimRate(speedRate) + "x");
        return sb.toString();
    }

    private static void append(StringBuilder sb, String s) {
        if (sb.length() > 0) sb.append(" · ");
        sb.append(s);
    }

    private static String trimRate(double r) {
        String s = Double.toString(r);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }
}
