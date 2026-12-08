package game;

/**
 * Virtual camera looking down the 4-lane highway (port of Camera.js).
 * Every screen value derives from one depth value through a single projection:
 * depth 0 = judgement line, 1 = spawn point.
 *   e = depth ^ fov;  closeness = 1 - e
 *   scale = lerp(minScale, 1, closeness);  y = lerp(vanishingY, baseY, closeness)
 */
public final class Camera {
    public double fov = 0.62;                 // perspective exponent: lower = more aggressive
    public double minScale = 0.32;
    public double highwayHeightRatio = 0.82;
    public double topWidthRatio = 0.16;
    public final int laneCount = 4;

    public double screenWidth, screenHeight, centerX, baseY, vanishingY, vanishingX;
    public double bottomWidth, topWidth, laneWidthBase;

    /** Result holder reused by hot loops to avoid allocation. */
    public static final class Projection {
        public double x, y, scale, width, laneWidth;
    }

    public static final class Edges {
        public double left, right, y, scale;
    }

    public Camera() { resize(1280, 720); }

    public void resize(double width, double height) {
        screenWidth = width;
        screenHeight = height;
        centerX = width / 2;
        baseY = height * 0.90;
        vanishingY = height * (1 - highwayHeightRatio);
        vanishingX = centerX;
        double referenceDim = Math.min(width, height * 1.6);
        bottomWidth = referenceDim * 0.86;
        topWidth = bottomWidth * topWidthRatio;
        laneWidthBase = bottomWidth / laneCount;
    }

    private double eased(double t) {
        double clamped = Math.min(Math.max(t, 0), 1.3); // small overshoot past the line
        return Math.pow(Math.max(clamped, 0), fov);
    }

    public Projection project(int laneIndex, double depth, Projection out) {
        double e = eased(depth);
        double closeness = 1 - e;
        out.scale = minScale + (1.0 - minScale) * closeness;
        out.y = vanishingY + (baseY - vanishingY) * closeness;
        double laneOffset = laneIndex - (laneCount - 1) / 2.0;
        double widthAtDepth = topWidth + (bottomWidth - topWidth) * closeness;
        double laneWidthAtDepth = widthAtDepth / laneCount;
        out.x = centerX + laneOffset * laneWidthAtDepth;
        out.width = laneWidthAtDepth;
        out.laneWidth = laneWidthAtDepth;
        return out;
    }

    public Projection project(int laneIndex, double depth) {
        return project(laneIndex, depth, new Projection());
    }

    public Edges laneEdges(int laneIndex, double depth, Edges out) {
        Projection p = project(laneIndex, depth, scratch);
        out.left = p.x - p.width / 2;
        out.right = p.x + p.width / 2;
        out.y = p.y;
        out.scale = p.scale;
        return out;
    }

    public Edges laneEdges(int laneIndex, double depth) {
        return laneEdges(laneIndex, depth, new Edges());
    }

    public Edges highwayEdges(double depth, Edges out) {
        double closeness = 1 - eased(depth);
        double widthAtDepth = topWidth + (bottomWidth - topWidth) * closeness;
        out.y = vanishingY + (baseY - vanishingY) * closeness;
        out.left = centerX - widthAtDepth / 2;
        out.right = centerX + widthAtDepth / 2;
        return out;
    }

    public Edges highwayEdges(double depth) {
        return highwayEdges(depth, new Edges());
    }

    /** Screen x at the judgement line -> lane index (mouse/touch input). */
    public int laneAtScreenX(double screenX) {
        Edges e = highwayEdges(0);
        double laneWidth = (e.right - e.left) / laneCount;
        int lane = (int) Math.floor((screenX - e.left) / laneWidth);
        return Math.min(Math.max(lane, 0), laneCount - 1);
    }

    private final Projection scratch = new Projection();
}
