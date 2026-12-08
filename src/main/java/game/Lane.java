package game;

/** One highway lane: theme color and a decaying press-glow (port of Lane.js). */
public final class Lane {

    /** A lane's palette entry: core hex plus a glow rgba (r,g,b + alpha 0.55). */
    public record LaneColor(String name, String core, int r, int g, int b) {}

    public static final LaneColor[] COLORS = {
        new LaneColor("cyan", "#4CF3FF", 76, 243, 255),
        new LaneColor("pink", "#FF5FD1", 255, 95, 209),
        new LaneColor("purple", "#B26BFF", 178, 107, 255),
        new LaneColor("green", "#5CFFA6", 92, 255, 166),
    };

    /** Okabe-Ito colorblind-safe alternative. */
    public static final LaneColor[] COLORS_COLORBLIND = {
        new LaneColor("blue", "#0072B2", 0, 114, 178),
        new LaneColor("orange", "#E69F00", 230, 159, 0),
        new LaneColor("reddish-purple", "#CC79A7", 204, 121, 167),
        new LaneColor("bluish-green", "#009E73", 0, 158, 115),
    };

    public final int index;
    public LaneColor color;
    public double pressGlow;   // 0..1
    public boolean pressed;

    public Lane(int index) {
        this.index = index;
        this.color = COLORS[index % COLORS.length];
    }

    public void press() {
        pressed = true;
        pressGlow = 1;
    }

    public void release() { pressed = false; }

    public void update(double dt) {
        if (pressGlow > 0) {
            double decay = pressed ? 2.2 : 5.5; // slower fade while held
            pressGlow = Math.max(0, pressGlow - decay * dt);
        }
    }
}
