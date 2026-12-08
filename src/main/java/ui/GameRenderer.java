package ui;

import game.Camera;
import game.Lane;
import game.NoteType;
import game.ParticleSystem;
import game.RenderSnapshot;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.geom.*;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Graphics2D port of Renderer.js. Stateless about game rules: it paints a {@link RenderSnapshot}
 * (built on the game thread) and nothing else, so it is safe to call from the EDT while the game
 * loop keeps running. Gradients are cached per size; canvas shadowBlur is emulated with layered
 * translucent strokes ({@link Theme#glow}).
 */
public final class GameRenderer {
    static final double HIDDEN_FADE_START_DEPTH = 0.4, HIDDEN_FADE_END_DEPTH = 0.12, HIDDEN_MIN_ALPHA = 0.08;

    static double hiddenFadeAlpha(double depth) {
        if (depth >= HIDDEN_FADE_START_DEPTH) return 1;
        if (depth <= HIDDEN_FADE_END_DEPTH) return HIDDEN_MIN_ALPHA;
        double t = (depth - HIDDEN_FADE_END_DEPTH) / (HIDDEN_FADE_START_DEPTH - HIDDEN_FADE_END_DEPTH);
        return HIDDEN_MIN_ALPHA + t * (1 - HIDDEN_MIN_ALPHA);
    }

    /** One calibration frame (see CalibrationPanel). */
    public record CalibrationFrame(double time, double timeToNextTick, double tickInterval, double tickPulse,
                                   boolean started, int tapsRecorded, int tapsRequired, boolean largeUI) {}

    private record Star(double x, double y, double r, double twinkleSpeed, double twinklePhase, double parallax) {}

    private final Camera camera = new Camera();
    private int w = 1280, h = 720;
    private List<Star> stars = List.of();
    private final double nebulaSeed = new Random().nextDouble() * 1000;
    private Paint bgGradient, highwayGradient, judgementGradient;
    private Paint[] laneGlowGradients;
    private Lane.LaneColor[] gradientColors;
    private final Map<String, Paint> noteGradients = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Paint> glowGradients = new HashMap<>();
    private final NumberFormat scoreFormat = NumberFormat.getIntegerInstance();

    // ---- per-frame cost control: slow-changing layers are cached instead of re-rasterised every frame
    private static final double BACKDROP_REFRESH_SECONDS = 0.25;   // nebula drifts ~2 px/s, so 4 Hz is invisible
    private static final int NEBULA_DOWNSCALE = 4;                  // blobs are smooth: render them at 1/4 size
    private BufferedImage backdrop, nebulaSmall, gameBackdrop;
    private double gameBackdropTime = Double.NaN;
    private double backdropTime = Double.NaN;
    // ---- glow sprites: a note's halo is 4 wide anti-aliased strokes; the same few sizes recur constantly,
    // so each (size, colour, radius) halo is rasterised once and then blitted.
    private record GlowKey(int kind, int w, int h, int arc, int radius, int rgba) {}
    private final Map<GlowKey, BufferedImage> glowSprites = new java.util.LinkedHashMap<>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<GlowKey, BufferedImage> e) { return size() > 700; }
    };
    private BufferedImage highwayLayer;
    private final Ellipse2D.Double starShape = new Ellipse2D.Double();
    private final Color[] starColors = new Color[32];
    private static final float[] BLOB_FRACTIONS = {0f, 1f};
    private static final Color[] BLOB_COLORS = {new Color(76, 243, 255, 26), new Color(178, 107, 255, 26), new Color(255, 95, 209, 18)};
    private static final Color[] BLOB_CLEAR = {new Color(76, 243, 255, 0), new Color(178, 107, 255, 0), new Color(255, 95, 209, 0)};

    // screen shake is a pure paint-time translation: it never touches note positions
    private volatile long shakeStartNano = Long.MIN_VALUE;

    public Camera camera() { return camera; }

    public void shake() { shakeStartNano = System.nanoTime(); }

    // ------------------------------------------------------------------ sizing
    public void resize(int width, int height) {
        if (width <= 0 || height <= 0 || (width == w && height == h && highwayGradient != null)) return;
        w = width;
        h = height;
        camera.resize(w, h);
        Random r = new Random(7);
        int count = (int) Math.round((w * (double) h) / 9000);
        List<Star> s = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            s.add(new Star(r.nextDouble() * w, r.nextDouble() * h, r.nextDouble() * 1.4 + 0.2,
                    0.5 + r.nextDouble() * 1.5, r.nextDouble() * Math.PI * 2, 0.2 + r.nextDouble() * 0.8));
        }
        stars = s;
        backdrop = null; nebulaSmall = null; gameBackdrop = null; highwayLayer = null; glowSprites.clear(); holdHalos.clear(); noteSprites.clear(); particleGlows.clear(); warmGeneration++; warmStarted = false; readyBackdrop = null; spareBackdrop = null; holdBodyGradients.clear(); backdropTime = Double.NaN; gameBackdropTime = Double.NaN;
        buildStaticGradients();
        noteGradients.clear();
        glowGradients.clear();
    }

    private void buildStaticGradients() {
        bgGradient = new LinearGradientPaint(0, 0, 0, h, new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(0x0A0716), new Color(0x120A24), new Color(0x1A0F2E)});
        Camera.Edges near = camera.highwayEdges(0), far = camera.highwayEdges(1);
        highwayGradient = new LinearGradientPaint(0, (float) far.y, 0, (float) near.y, new float[]{0f, 0.7f, 1f},
                new Color[]{new Color(20, 10, 40, 13), new Color(20, 12, 46, 140), new Color(24, 14, 54, 217)});
        judgementGradient = new LinearGradientPaint((float) near.left, 0, (float) near.right, 0, new float[]{0f, 0.5f, 1f},
                new Color[]{Theme.CYAN, Theme.PURPLE, Theme.PINK});
        gradientColors = null; // lane glow gradients rebuilt lazily for the active palette
    }

    private void ensureLaneGlows(Lane.LaneColor[] colors) {
        if (laneGlowGradients != null && colors == gradientColors) return;
        laneGlowGradients = new Paint[camera.laneCount];
        for (int i = 0; i < camera.laneCount; i++) {
            Camera.Edges nearE = camera.laneEdges(i, 0), farE = camera.laneEdges(i, 0.35);
            Lane.LaneColor c = colors[i % colors.length];
            laneGlowGradients[i] = new LinearGradientPaint(0, (float) farE.y, 0, (float) nearE.y, new float[]{0f, 1f},
                    new Color[]{new Color(255, 255, 255, 0), new Color(c.r(), c.g(), c.b(), 140)});
        }
        gradientColors = colors;
    }

    // ------------------------------------------------------------------ entry points
    /** Paints one gameplay frame. */
    public void render(Graphics2D g, RenderSnapshot s, int width, int height) {
        resize(width, height);
        Theme.aa(g);
        long shakeAge = System.nanoTime() - shakeStartNano;
        AffineTransform saved = g.getTransform();
        if (shakeStartNano != Long.MIN_VALUE && shakeAge < 250_000_000L) {
            double t = shakeAge / 250_000_000.0;
            double[] dx = {0, -4, 4, -3, 3, 0}, dy = {0, 2, -2, -1, 1, 0};
            int seg = Math.min(4, (int) (t * 5));
            double f = t * 5 - seg;
            g.translate(dx[seg] + (dx[seg + 1] - dx[seg]) * f, dy[seg] + (dy[seg + 1] - dy[seg]) * f);
        }

        if (!warmStarted || !warmedCore.equals(s.laneColors[0].core())) startPrewarm(s.laneColors);
        drawGameplayBackdrop(g, s.songTime);
        drawLaneGlows(g, s);
        drawJudgementLine(g, s);
        drawNotes(g, s);
        drawParticles(g, s);
        drawFloatingTexts(g, s);
        drawHud(g, s.hud);
        if (s.comboFlash > 0 && !s.reducedMotion) drawScreenPulse(g, s.comboFlash);
        if (s.milestone != null) drawMilestoneBanner(g, s.milestone, s.reducedMotion);
        g.setTransform(saved);
    }

    // ------------------------------------------------------------------ background
    /** Animated space background; also used behind every menu screen. */
    public void drawBackground(Graphics2D g, double time, int width, int height) {
        resize(width, height);
        if (backdrop == null || Double.isNaN(backdropTime) || Math.abs(time - backdropTime) >= BACKDROP_REFRESH_SECONDS) rebuildBackdrop(time);
        g.drawImage(backdrop, 0, 0, null);
        drawStars(g, time);
    }

    private static int quant(double v) { return Math.max(2, (int) Math.round(v / 3.0) * 3); }

    /** Halo around a rounded rectangle centred on (cx, cy); sizes are quantised to 3 px so sprites are reused. */
    private void glowRoundRect(Graphics2D g, double cx, double cy, double w, double h, double arcRatio, Color c, int radius) {
        int qw = quant(w), qh = quant(h), arc = Math.max(1, (int) Math.round(qh * arcRatio));
        GlowKey key = new GlowKey(0, qw, qh, arc, radius, c.getRGB());
        BufferedImage sp = glowSprites.get(key);
        int pad = radius + 3;
        if (sp == null) {
            sp = new BufferedImage(qw + 2 * pad, qh + 2 * pad, BufferedImage.TYPE_INT_ARGB);
            Graphics2D sg = sp.createGraphics();
            Theme.aa(sg);
            sg.translate(pad + qw / 2.0, pad + qh / 2.0);
            Theme.glow(sg, Theme.round(-qw / 2.0, -qh / 2.0, qw, qh, arc), c, radius, false);
            sg.dispose();
            glowSprites.put(key, sp);
        }
        g.drawImage(sp, (int) Math.round(cx - qw / 2.0) - pad, (int) Math.round(cy - qh / 2.0) - pad, null);
    }

    /** Halo around a horizontal line from x1 to x2 at y (the judgement line). */
    private void glowHLine(Graphics2D g, double x1, double x2, double y, Color c, double radius) {
        int len = (int) Math.round(x2 - x1), r = (int) Math.round(radius);
        GlowKey key = new GlowKey(1, len, 0, 0, r, c.getRGB());
        BufferedImage sp = glowSprites.get(key);
        int pad = r + 3;
        if (sp == null) {
            sp = new BufferedImage(len + 2 * pad, 2 * pad, BufferedImage.TYPE_INT_ARGB);
            Graphics2D sg = sp.createGraphics();
            Theme.aa(sg);
            Theme.glow(sg, new Line2D.Double(pad, pad, pad + len, pad), c, r, false);
            sg.dispose();
            glowSprites.put(key, sp);
        }
        g.drawImage(sp, (int) Math.round(x1) - pad, (int) Math.round(y) - pad, null);
    }

    /** Gradient + three drifting nebula blobs. The blobs are rasterised at 1/4 size and upscaled, which is
     *  ~16x cheaper than full-size radial-gradient fills and visually identical (they are very soft). */
    private void rebuildBackdrop(double time) {
        if (backdrop == null) backdrop = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int sw = Math.max(1, w / NEBULA_DOWNSCALE), sh = Math.max(1, h / NEBULA_DOWNSCALE);
        if (nebulaSmall == null) nebulaSmall = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
        paintNebula(nebulaSmall, time);
        Graphics2D bg = backdrop.createGraphics();
        bg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        bg.drawImage(nebulaSmall, 0, 0, w, h, null);
        bg.dispose();
        backdropTime = time;
    }

    private void paintNebula(BufferedImage small, double time) {
        final int cw = w, ch = h;
        Graphics2D sg = small.createGraphics();
        sg.scale(small.getWidth() / (double) cw, small.getHeight() / (double) ch);
        sg.setPaint(bgGradient);
        sg.fillRect(0, 0, cw, ch);
        double[][] blobs = {{0.2, 0.01, 0.5}, {0.5, -0.013, 0.42}, {0.8, 0.008, 0.6}};
        for (int i = 0; i < blobs.length; i++) {
            double speed = blobs[i][1], r = ch * blobs[i][2];
            double bx = cw * blobs[i][0] + Math.sin(time * speed + i * 2 + nebulaSeed) * cw * 0.15;
            double by = ch * 0.3 + Math.cos(time * speed * 0.8 + i) * ch * 0.2;
            sg.setPaint(new RadialGradientPaint((float) bx, (float) by, (float) r, BLOB_FRACTIONS, new Color[]{BLOB_COLORS[i], BLOB_CLEAR[i]}));
            sg.fillRect(0, 0, cw, ch);
        }
        sg.dispose();
    }

    private void drawStars(Graphics2D g, double time) { drawStars(g, time, null, null); }

    /** Highway fill opacity (0..1) at fraction t down the highway; mirrors highwayGradient's stops. */
    private static double highwayOpacity(double t) {
        if (t <= 0) return 13 / 255.0;
        if (t >= 1) return 217 / 255.0;
        return (t < 0.7 ? 13 + (140 - 13) * (t / 0.7) : 140 + (217 - 140) * ((t - 0.7) / 0.3)) / 255.0;
    }

    private void drawStars(Graphics2D g, double time, Camera.Edges near, Camera.Edges far) {
        for (Star st : stars) {
            double twinkle = 0.5 + 0.5 * Math.sin(time * st.twinkleSpeed + st.twinklePhase);
            double y = (st.y + time * 6 * st.parallax) % h;
            if (y < 0) y += h;
            double alpha = 0.3 + twinkle * 0.7;
            if (near != null && y >= far.y && y <= near.y) {
                double t = (y - far.y) / (near.y - far.y);
                double left = far.left + t * (near.left - far.left), right = far.right + t * (near.right - far.right);
                if (st.x >= left && st.x <= right) alpha *= 1 - highwayOpacity(t);
            }
            int level = (int) (alpha * (starColors.length - 1) + 0.5);
            Color c = starColors[level];
            if (c == null) c = starColors[level] = new Color(255, 255, 255, Math.round(255f * level / (starColors.length - 1)));
            g.setColor(c);
            starShape.setFrame(st.x - st.r, y - st.r, st.r * 2, st.r * 2);
            g.fill(starShape);
        }
    }

    // ------------------------------------------------------------------ highway
    /**
     * Background + highway as ONE opaque cached image (refreshed ~4x/s as the nebula drifts), then the
     * twinkling stars on top. Per frame this is a single opaque blit instead of gradient fills and
     * wide glow strokes. Stars are dimmed where the (translucent) highway would have covered them,
     * which keeps the original draw order's look.
     */
    private volatile BufferedImage readyBackdrop;
    private volatile double readyBackdropTime;
    private BufferedImage spareBackdrop;
    private volatile boolean backdropBuilding;

    private void drawGameplayBackdrop(Graphics2D g, double time) {
        BufferedImage ready = readyBackdrop;
        if (ready != null) {                       // swap in the image the background thread finished
            readyBackdrop = null;
            spareBackdrop = gameBackdrop;
            gameBackdrop = ready;
            gameBackdropTime = readyBackdropTime;
        }
        if (gameBackdrop == null) {                // first frame only: build synchronously
            gameBackdrop = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            renderGameBackdrop(gameBackdrop, time, true);
            gameBackdropTime = time;
        } else if ((Double.isNaN(gameBackdropTime) || Math.abs(time - gameBackdropTime) >= BACKDROP_REFRESH_SECONDS) && !backdropBuilding) {
            // the nebula drifts ~2 px/s: refresh it off the render thread so no frame ever pays for it
            backdropBuilding = true;
            if (spareBackdrop == null || spareBackdrop.getWidth() != w || spareBackdrop.getHeight() != h)
                spareBackdrop = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            final BufferedImage target = spareBackdrop;
            spareBackdrop = null;
            final int gen = warmGeneration;
            WORKER.execute(() -> {
                try {
                    renderGameBackdrop(target, time, false);
                    if (gen == warmGeneration) { readyBackdropTime = time; readyBackdrop = target; }
                } catch (RuntimeException ignored) { /* a resize raced the build: the next refresh retries */
                } finally { backdropBuilding = false; }
            });
        }
        g.drawImage(gameBackdrop, 0, 0, null);
        Camera.Edges near = camera.highwayEdges(0), far = camera.highwayEdges(1);
        drawStars(g, time, near, far);
    }

    /** Gradient + nebula + static highway into {@code target}. Pure with respect to render-thread state when !sync. */
    private void renderGameBackdrop(BufferedImage target, double time, boolean sync) {
        if (highwayLayer == null) {
            if (!sync) throw new IllegalStateException("highway layer not ready");
            highwayLayer = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D hg = highwayLayer.createGraphics();
            Theme.aa(hg);
            drawHighway(hg);
            hg.dispose();
        }
        int sw = Math.max(1, w / NEBULA_DOWNSCALE), sh = Math.max(1, h / NEBULA_DOWNSCALE);
        BufferedImage small = sync && nebulaSmall != null ? nebulaSmall : new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
        paintNebula(small, time);
        Graphics2D bg = target.createGraphics();
        bg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        bg.drawImage(small, 0, 0, target.getWidth(), target.getHeight(), null);
        bg.drawImage(highwayLayer, 0, 0, null);
        bg.dispose();
    }

    private void drawHighway(Graphics2D g) {
        Camera.Edges near = camera.highwayEdges(0), far = camera.highwayEdges(1);
        Path2D.Double poly = new Path2D.Double();
        poly.moveTo(far.left, far.y);
        poly.lineTo(far.right, far.y);
        poly.lineTo(near.right, near.y);
        poly.lineTo(near.left, near.y);
        poly.closePath();
        g.setPaint(highwayGradient);
        g.fill(poly);

        Path2D.Double edges = new Path2D.Double();
        edges.moveTo(far.left, far.y); edges.lineTo(near.left, near.y);
        edges.moveTo(far.right, far.y); edges.lineTo(near.right, near.y);
        Theme.glow(g, edges, new Color(140, 120, 255, 153), 6, false);
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(140, 120, 255, 89));
        g.draw(edges);

        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(255, 255, 255, 20));
        for (int i = 1; i < camera.laneCount; i++) {
            double nx = near.left + (near.right - near.left) * i / camera.laneCount;
            double fx = far.left + (far.right - far.left) * i / camera.laneCount;
            g.draw(new Line2D.Double(fx, far.y, nx, near.y));
        }
    }

    private void drawLaneGlows(Graphics2D g, RenderSnapshot s) {
        ensureLaneGlows(s.laneColors);
        Composite old = g.getComposite();
        for (int i = 0; i < s.pressGlow.length; i++) {
            if (s.pressGlow[i] <= 0.01) continue;
            Camera.Edges nearE = camera.laneEdges(i, 0), farE = camera.laneEdges(i, 0.35);
            Path2D.Double p = new Path2D.Double();
            p.moveTo(farE.left, farE.y); p.lineTo(farE.right, farE.y);
            p.lineTo(nearE.right, nearE.y); p.lineTo(nearE.left, nearE.y); p.closePath();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, s.pressGlow[i] * 0.5)));
            g.setPaint(laneGlowGradients[i]);
            g.fill(p);
        }
        g.setComposite(old);

        g.setFont(Theme.body(Math.round(18 * (s.hud.largeUI() ? 1.2 : 1))));
        FontMetrics fm = g.getFontMetrics();
        for (int i = 0; i < s.laneLabels.length; i++) {
            Camera.Edges e = camera.laneEdges(i, 0);
            double cx = (e.left + e.right) / 2;
            g.setColor(s.pressed[i] ? Color.WHITE : new Color(255, 255, 255, 89));
            String t = s.laneLabels[i];
            g.drawString(t, (float) (cx - fm.stringWidth(t) / 2.0), (float) (e.y + 28 + (fm.getAscent() - fm.getDescent()) / 2.0));
        }
    }

    private void drawJudgementLine(Graphics2D g, RenderSnapshot s) {
        Camera.Edges e = camera.highwayEdges(0);
        double pulse = s.judgementPulse;
        Line2D.Double line = new Line2D.Double(e.left - 6, e.y, e.right + 6, e.y);
        glowHLine(g, e.left - 6, e.right + 6, e.y, new Color(178, 107, 255, 230), 10 + pulse * 12);
        g.setPaint(judgementGradient);
        g.setStroke(new BasicStroke((float) (4 + pulse * 3), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.draw(line);
    }

    // ------------------------------------------------------------------ notes
    // reusable scratch for drawNotes (render runs on one thread): no per-frame list/record/sort allocation
    private RenderSnapshot.NoteView[] visNotes = new RenderSnapshot.NoteView[256];
    private double[] visDepth = new double[256];

    private void drawNotes(Graphics2D g, RenderSnapshot s) {
        int count = 0;
        for (RenderSnapshot.NoteView n : s.notes) {
            double headDepth = (n.time() - s.songTime) / s.reactionTime;
            if (n.isHold()) {
                double tail = (n.endTime() - s.songTime) / s.reactionTime;
                if (tail < -0.15 || headDepth > 1.05) continue;     // fully off-screen: never rendered
            } else if (headDepth < -0.15 || headDepth > 1.05) continue;
            if (count == visNotes.length) {
                visNotes = java.util.Arrays.copyOf(visNotes, count * 2);
                visDepth = java.util.Arrays.copyOf(visDepth, count * 2);
            }
            // insertion sort, far (large depth) to near; stable, and the list is short
            int i = count++;
            while (i > 0 && visDepth[i - 1] < headDepth) { visNotes[i] = visNotes[i - 1]; visDepth[i] = visDepth[i - 1]; i--; }
            visNotes[i] = n; visDepth[i] = headDepth;
        }
        for (int i = 0; i < count; i++) {
            RenderSnapshot.NoteView n = visNotes[i];
            if (n.isHold()) drawHoldNote(g, n, s);
            else drawTapLikeNote(g, n, visDepth[i], s.hiddenActive ? hiddenFadeAlpha(visDepth[i]) : 1, s.laneColors);
            visNotes[i] = null;
        }
    }

    private double[] noteBaseSize(double depth) {
        Camera.Projection p = camera.project(0, depth);
        double nw = p.laneWidth * 0.72;
        return new double[]{nw, nw * 0.42};
    }

    private void drawTapLikeNote(Graphics2D g, RenderSnapshot.NoteView n, double depth, double alpha, Lane.LaneColor[] colors) {
        Camera.Projection p = camera.project(n.lane(), depth);
        double[] sz = noteBaseSize(depth);
        drawNoteShape(g, p.x, p.y, sz[0], sz[1], colors[n.lane() % colors.length], n.type() == NoteType.GOLDEN,
                n.type() == NoteType.SLIDE ? n.direction() : null, alpha);
    }

    private record HaloSprite(BufferedImage img, int ox, int oy) {}
    private final Map<GlowKey, HaloSprite> holdHalos = new HashMap<>();
    private final Map<Integer, Paint> holdBodyGradients = new HashMap<>();
    private final AffineTransform scratchTx = new AffineTransform();

    private static final double HOLD_MIN_DEPTH = -0.15, HOLD_MAX_DEPTH = 1.05;

    /** The hold body is a trapezoid: x is linear in y under this projection, so four corners are exact. */
    private Path2D.Double holdQuad(int lane, double cTail, double cHead, Path2D.Double out, double yOrigin, double yScale) {
        Camera.Edges t = camera.laneEdges(lane, Math.max(cTail, HOLD_MIN_DEPTH));
        double tbw = (t.right - t.left) * 0.5, tcx = (t.left + t.right) / 2, ty = (t.y - yOrigin) * yScale;
        Camera.Edges h = camera.laneEdges(lane, Math.max(cHead, HOLD_MIN_DEPTH));
        double hbw = (h.right - h.left) * 0.5, hcx = (h.left + h.right) / 2, hy = (h.y - yOrigin) * yScale;
        out.reset();
        out.moveTo(tcx - tbw / 2, ty);
        out.lineTo(tcx + tbw / 2, ty);
        out.lineTo(hcx + hbw / 2, hy);
        out.lineTo(hcx - hbw / 2, hy);
        out.closePath();
        return out;
    }

    private final Path2D.Double quadScratch = new Path2D.Double();

    /** Halo of the whole lane-long hold body, rasterised once per lane/state/colour and then blitted in slices. */
    private HaloSprite holdHalo(int lane, boolean active, Color glowC) {
        GlowKey key = new GlowKey(3, lane, active ? 1 : 0, 0, 0, glowC.getRGB());
        HaloSprite sp = holdHalos.get(key);
        if (sp != null) return sp;
        int radius = active ? 12 : 5, pad = radius + 4;
        Path2D.Double full = holdQuad(lane, HOLD_MAX_DEPTH, HOLD_MIN_DEPTH, new Path2D.Double(), 0, 1);
        Rectangle2D b = full.getBounds2D();
        int ox = (int) Math.floor(b.getMinX()) - pad, oy = (int) Math.floor(b.getMinY()) - pad;
        int sw = (int) Math.ceil(b.getWidth()) + 2 * pad, sh = (int) Math.ceil(b.getHeight()) + 2 * pad;
        BufferedImage img = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D sg = img.createGraphics();
        Theme.aa(sg);
        sg.translate(-ox, -oy);
        Theme.glow(sg, full, glowC, radius, false);
        sg.dispose();
        sp = new HaloSprite(img, ox, oy);
        if (holdHalos.size() > 64) holdHalos.clear();
        holdHalos.put(key, sp);
        return sp;
    }

    private Paint holdBodyGradient(Color bodyColor, double a) {
        int key = bodyColor.getRGB() * 31 + (int) Math.round(a * 100);
        Paint p = holdBodyGradients.get(key);
        if (p == null) {
            if (holdBodyGradients.size() > 64) holdBodyGradients.clear();
            // unit gradient (y 0..1); stretched onto the hold with a transform so ONE paint serves every hold
            p = new LinearGradientPaint(0, 0, 0, 1, new float[]{0f, 1f},
                    new Color[]{Theme.alpha(bodyColor, a * 0.5), Theme.alpha(bodyColor, a)});
            holdBodyGradients.put(key, p);
        }
        return p;
    }

    private void drawHoldNote(Graphics2D g, RenderSnapshot.NoteView n, RenderSnapshot s) {
        double headDepth = (n.time() - s.songTime) / s.reactionTime;
        double tailDepth = (n.endTime() - s.songTime) / s.reactionTime;
        double cHead = Math.min(Math.max(headDepth, HOLD_MIN_DEPTH), HOLD_MAX_DEPTH), cTail = Math.min(Math.max(tailDepth, HOLD_MIN_DEPTH), HOLD_MAX_DEPTH);
        if (cHead < -0.14 && cTail < -0.14) return;

        Lane.LaneColor lc = s.laneColors[n.lane() % s.laneColors.length];
        Color core = Theme.hex(lc.core());
        Color glowC = glowColor(lc);
        Camera.Projection headP = camera.project(n.lane(), Math.max(cHead, HOLD_MIN_DEPTH), projScratchA);
        Camera.Projection tailP = camera.project(n.lane(), Math.max(cTail, HOLD_MIN_DEPTH), projScratchB);
        Color bodyColor = n.holdBroken() ? BROKEN_HOLD : core;
        double a = n.holdBroken() ? 0.28 : (n.holdActive() ? 0.85 : 0.55);

        int yTail = (int) Math.round(tailP.y), yHead = (int) Math.round(headP.y);
        if (!n.holdBroken() && yHead > yTail) {
            HaloSprite hs = holdHalo(n.lane(), n.holdActive(), glowC);
            int sx0 = 0, sw = hs.img.getWidth();
            int sy0 = Math.max(0, yTail - hs.oy), sy1 = Math.min(hs.img.getHeight(), yHead - hs.oy);
            if (sy1 > sy0) g.drawImage(hs.img, hs.ox, sy0 + hs.oy, hs.ox + sw, sy1 + hs.oy, sx0, sy0, sw, sy1, null);
        }

        double y0 = tailP.y, span = headP.y - tailP.y;
        if (Math.abs(span) < 0.5) span = 0.5;
        AffineTransform saved = g.getTransform();
        g.translate(0, y0);
        g.scale(1, span);
        g.setPaint(holdBodyGradient(bodyColor, a));
        g.fill(holdQuad(n.lane(), cTail, cHead, quadScratch, y0, 1 / span));
        g.setTransform(saved);

        if (cTail >= -0.1 && cTail <= HOLD_MAX_DEPTH) {
            double[] sz = noteBaseSize(cTail);
            if (!n.holdBroken()) glowRoundRect(g, tailP.x, tailP.y, sz[0], sz[1] * 0.44, 0.2 / 0.44, glowC, 5);
            g.setColor(bodyColor);
            g.fill(Theme.round(tailP.x - sz[0] / 2, tailP.y - sz[1] * 0.22, sz[0], sz[1] * 0.44, sz[1] * 0.2));
        }
        if (!n.holdBroken() && cHead >= -0.1 && cHead <= HOLD_MAX_DEPTH) {
            double[] sz = noteBaseSize(cHead);
            double headAlpha = s.hiddenActive && !n.holdActive() ? hiddenFadeAlpha(cHead) : 1;
            drawNoteShape(g, headP.x, headP.y, sz[0], sz[1], lc, false, null, headAlpha);
        }
    }

    private static final Color BROKEN_HOLD = new Color(0x7A7A85);
    private final Camera.Projection projScratchA = new Camera.Projection(), projScratchB = new Camera.Projection();
    private final Map<String, Color> glowColors = new java.util.concurrent.ConcurrentHashMap<>();

    private Color glowColor(Lane.LaneColor c) {
        return glowColors.computeIfAbsent(c.r() + "," + c.g() + "," + c.b(), k -> new Color(c.r(), c.g(), c.b(), 140));
    }

    private record NoteSpriteKey(String core, boolean golden, int dir, int qw) {}
    private final Map<NoteSpriteKey, HaloSprite> noteSprites = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile int warmGeneration;
    private boolean warmStarted;
    private String warmedCore = "";
    private static final java.util.concurrent.ExecutorService WORKER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pulse-render-cache"); t.setDaemon(true); t.setPriority(Thread.NORM_PRIORITY - 1); return t;
    });

    /** Builds every tap/golden sprite size for the lane palette in the background, so no frame pays for it. */
    private void startPrewarm(Lane.LaneColor[] colors) {
        warmStarted = true; warmedCore = colors[0].core();
        final int gen = warmGeneration;
        final double[] widths = new double[211];
        for (int i = 0; i < widths.length; i++) widths[i] = noteBaseSize(-0.15 + 1.2 * i / (widths.length - 1))[0];
        WORKER.execute(() -> {
            java.util.TreeSet<Integer> sizes = new java.util.TreeSet<>();
            for (double wd : widths) sizes.add(Math.max(4, (int) Math.round(wd / 2.0) * 2));
            for (int qw : sizes) {
                if (gen != warmGeneration) return;
                for (Lane.LaneColor c : colors) {
                    NoteSpriteKey k = new NoteSpriteKey(c.core(), false, 0, qw);
                    noteSprites.computeIfAbsent(k, kk -> buildNoteSprite(c, false, 0, qw));
                }
                NoteSpriteKey gk = new NoteSpriteKey("gold", true, 0, qw);
                noteSprites.computeIfAbsent(gk, kk -> buildNoteSprite(colors[0], true, 0, qw));
            }
        });
    }

    /**
     * A finished note (halo + gradient body + outline + slide arrow) is rasterised once per
     * colour/type/size (width quantised to 2 px) and then drawn with a single blit.
     */
    private void drawNoteShape(Graphics2D g, double x, double y, double nw, double nh, Lane.LaneColor c,
                               boolean golden, String slideDir, double alpha) {
        int qw = Math.max(4, (int) Math.round(nw / 2.0) * 2);
        int dir = slideDir == null ? 0 : "right".equals(slideDir) ? 1 : -1;
        NoteSpriteKey key = new NoteSpriteKey(golden ? "gold" : c.core(), golden, dir, qw);
        HaloSprite sp = noteSprites.get(key);
        if (sp == null) { sp = buildNoteSprite(c, golden, dir, qw); noteSprites.put(key, sp); }
        if (noteSprites.size() > 2500) noteSprites.clear();
        Composite old = null;
        if (alpha < 1) { old = g.getComposite(); g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, alpha))); }
        g.drawImage(sp.img, (int) Math.round(x) + sp.ox, (int) Math.round(y) + sp.oy, null);
        if (old != null) g.setComposite(old);
    }

    private HaloSprite buildNoteSprite(Lane.LaneColor c, boolean golden, int dir, int qw) {
        double nw = qw, nh = qw * 0.42;
        int radius = golden ? 14 : 8, pad = radius + 4;
        int sw = qw + 2 * pad, sh = (int) Math.ceil(nh) + 2 * pad;
        BufferedImage img = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        Theme.aa(g);
        g.translate(sw / 2.0, sh / 2.0);
        Shape body = Theme.round(-nw / 2, -nh / 2, nw, nh, nh * 0.4);
        Color glowC = golden ? new Color(255, 215, 94, 140) : glowColor(c);
        Theme.glow(g, body, glowC, radius, false);
        g.setPaint(noteGradient(c, golden, nh));
        g.fill(body);
        g.setColor(new Color(255, 255, 255, 178));
        g.setStroke(new BasicStroke((float) Math.max(1, nh * 0.08)));
        g.draw(body);
        if (dir != 0) {
            Path2D.Double arrow = new Path2D.Double();
            arrow.moveTo(dir * nw * 0.14, -nh * 0.28);
            arrow.lineTo(dir * nw * 0.32, 0);
            arrow.lineTo(dir * nw * 0.14, nh * 0.28);
            arrow.closePath();
            g.setColor(new Color(10, 7, 20, 217));
            g.fill(arrow);
        }
        g.dispose();
        return new HaloSprite(img, -sw / 2, -sh / 2);
    }

    private Paint noteGradient(Lane.LaneColor c, boolean golden, double nh) {
        String key = c.core() + "|" + (golden ? 1 : 0) + "|" + Math.round(nh);
        Paint p = noteGradients.get(key);
        if (p != null) return p;
        float half = (float) Math.max(0.5, nh / 2);
        if (golden) {
            p = new LinearGradientPaint(0, -half, 0, half, new float[]{0f, 0.5f, 1f},
                    new Color[]{new Color(0xFFF4C2), new Color(0xFFD75E), new Color(0xE8A93A)});
        } else {
            Color core = Theme.hex(c.core());
            p = new LinearGradientPaint(0, -half, 0, half, new float[]{0f, 0.35f, 1f},
                    new Color[]{Color.WHITE, core, Theme.shade(core, -0.25)});
        }
        noteGradients.put(key, p);
        return p;
    }

    // ------------------------------------------------------------------ particles
    private void drawParticles(Graphics2D g, RenderSnapshot s) {
        Composite old = g.getComposite();
        for (RenderSnapshot.ParticleView p : s.particles) {
            double alpha = Math.max(0, p.life() / p.maxLife());
            Color col = new Color(p.argb(), true);
            Color solid = new Color(col.getRed(), col.getGreen(), col.getBlue(), (int) (col.getAlpha() * alpha));
            AffineTransform t = g.getTransform();
            g.translate(p.x(), p.y());
            g.rotate(p.rotation());
            double size = Math.max(0.5, p.size());
            switch (p.shape()) {
                case SPARK -> {
                    Line2D.Double l = new Line2D.Double(-size, 0, size, 0);
                    particleGlow(g, 0, size, col, 3, alpha);
                    g.setColor(solid);
                    g.setStroke(new BasicStroke((float) Math.max(1, size * 0.4), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
                    g.draw(l);
                }
                case GLOW -> {
                    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
                    g.setPaint(glowGradient(col, size));
                    g.fill(new Ellipse2D.Double(-size, -size, size * 2, size * 2));
                    g.setComposite(old);
                }
                case TRAIL -> {
                    particleGlow(g, 1, size, col, 3, alpha);
                    g.setColor(solid);
                    g.fill(new Ellipse2D.Double(-size, -size, size * 2, size * 2));
                }
                case CIRCLE -> {
                    g.setColor(solid);
                    g.setStroke(new BasicStroke(2f));
                    g.draw(new Ellipse2D.Double(-size, -size, size * 2, size * 2));
                }
                case DIAMOND -> {
                    Path2D.Double d = new Path2D.Double();
                    d.moveTo(0, -size); d.lineTo(size, 0); d.lineTo(0, size); d.lineTo(-size, 0); d.closePath();
                    particleGlow(g, 2, size, col, 4, alpha);
                    g.setColor(solid);
                    g.fill(d);
                }
                case RIPPLE -> {
                    g.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), (int) (col.getAlpha() * alpha * 0.6)));
                    g.setStroke(new BasicStroke(2.5f));
                    g.draw(new Ellipse2D.Double(-size, -size * 0.4, size * 2, size * 0.8));
                }
            }
            g.setTransform(t);
        }
        g.setComposite(old);
    }

    private final Map<GlowKey, HaloSprite> particleGlows = new HashMap<>();

    /**
     * Glow halo for a particle, from a sprite cached per shape/size(0.5 px)/colour. It is drawn under the
     * particle's own translate+rotate, with the particle's life fade applied as composite alpha.
     */
    private void particleGlow(Graphics2D g, int kind, double size, Color col, int radius, double alpha) {
        int q = Math.max(1, (int) Math.round(size * 2));            // half-pixel steps
        GlowKey key = new GlowKey(10 + kind, q, 0, 0, radius, col.getRGB());
        HaloSprite sp = particleGlows.get(key);
        if (sp == null) {
            double sz = q / 2.0;
            int pad = radius + 3, side = (int) Math.ceil(sz * 2) + 2 * pad;
            BufferedImage img = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
            Graphics2D sg = img.createGraphics();
            Theme.aa(sg);
            sg.translate(side / 2.0, side / 2.0);
            Shape shape;
            if (kind == 0) shape = new Line2D.Double(-sz, 0, sz, 0);
            else if (kind == 1) shape = new Ellipse2D.Double(-sz, -sz, sz * 2, sz * 2);
            else { Path2D.Double d = new Path2D.Double(); d.moveTo(0, -sz); d.lineTo(sz, 0); d.lineTo(0, sz); d.lineTo(-sz, 0); d.closePath(); shape = d; }
            Theme.glow(sg, shape, col, radius, false);
            sg.dispose();
            sp = new HaloSprite(img, -side / 2, -side / 2);
            if (particleGlows.size() > 600) particleGlows.clear();
            particleGlows.put(key, sp);
        }
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, Math.min(1, alpha))));
        g.drawImage(sp.img, sp.ox, sp.oy, null);
        g.setComposite(old);
    }

    private Paint glowGradient(Color c, double size) {
        String key = c.getRGB() + "|" + Math.round(size);
        Paint p = glowGradients.get(key);
        if (p != null) return p;
        if (glowGradients.size() > 400) glowGradients.clear();
        p = new RadialGradientPaint(0, 0, (float) Math.max(1, Math.round(size)), new float[]{0f, 1f},
                new Color[]{c, new Color(0, 0, 0, 0)});
        glowGradients.put(key, p);
        return p;
    }

    private void drawFloatingTexts(Graphics2D g, RenderSnapshot s) {
        Composite old = g.getComposite();
        for (RenderSnapshot.TextView t : s.texts) {
            double alpha = Math.max(0, t.life() / t.maxLife());
            AffineTransform tr = g.getTransform();
            g.translate(t.x(), t.y());
            g.scale(t.scale(), t.scale());
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
            g.setFont(Theme.body(26));
            FontMetrics fm = g.getFontMetrics();
            Color c = new Color(t.argb(), true);
            Theme.glowText(g, t.text(), -fm.stringWidth(t.text()) / 2f, 0, c, c, 6);
            g.setTransform(tr);
        }
        g.setComposite(old);
    }

    private void drawScreenPulse(Graphics2D g, double intensity) {
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, intensity * 0.15)));
        g.setPaint(new RadialGradientPaint(w / 2f, h * 0.85f, h, new float[]{0f, 1f},
                new Color[]{new Color(178, 107, 255, 128), new Color(178, 107, 255, 0)}));
        g.fillRect(0, 0, w, h);
        g.setComposite(old);
    }

    private void drawMilestoneBanner(Graphics2D g, RenderSnapshot.Milestone m, boolean reduced) {
        double progress = 1 - m.life() / m.maxLife();
        double scale = reduced ? 1 : (progress < 0.2 ? 0.6 + (progress / 0.2) * 0.5 : 1.1 - Math.min(0.1, (progress - 0.2) * 0.25));
        double alpha = progress > 0.6 ? Math.max(0, 1 - (progress - 0.6) / 0.4) : 1;
        Composite old = g.getComposite();
        AffineTransform t = g.getTransform();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        g.translate(w - 40, h * 0.26);
        g.scale(scale, scale);
        g.setFont(Theme.display(52));
        FontMetrics fm = g.getFontMetrics();
        String text = m.combo() + " COMBO!";
        Theme.glowText(g, text, -fm.stringWidth(text), (fm.getAscent() - fm.getDescent()) / 2f, Theme.GOLD,
                new Color(255, 215, 94, 217), 14);
        g.setTransform(t);
        g.setComposite(old);
    }

    // ------------------------------------------------------------------ HUD
    private void drawHud(Graphics2D g, RenderSnapshot.Hud hud) {
        if (hud == null) return;
        double sc = hud.largeUI() ? 1.25 : 1;
        Font small = Theme.body((float) Math.round(15 * sc));
        g.setFont(small);
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(255, 255, 255, 140));
        String diff = hud.difficulty() == null ? "" : hud.difficulty();
        g.drawString(diff, 24, (float) (20 * sc + fm.getAscent()));
        if (hud.modsText() != null && !hud.modsText().isEmpty()) {
            g.setColor(Theme.GOLD);
            g.drawString("  ·  " + hud.modsText(), 24 + fm.stringWidth(diff), (float) (20 * sc + fm.getAscent()));
        }

        // title (marquee if too long)
        g.setFont(Theme.display((float) Math.round(22 * sc)));
        fm = g.getFontMetrics();
        String title = hud.songTitle() == null ? "" : hud.songTitle();
        float maxW = (float) (400 * sc);
        float baseline = (float) (38 * sc + fm.getAscent());
        Shape oldClip = g.getClip();
        g.clip(new Rectangle2D.Double(24, 38 * sc - 4, maxW, fm.getHeight() + 8));
        int tw = fm.stringWidth(title);
        g.setColor(Color.WHITE);
        if (tw > maxW) {
            double gap = 100 * sc, loop = tw + gap;
            double offset = (System.currentTimeMillis() * 0.04) % loop;
            g.drawString(title, (float) (24 - offset), baseline);
            g.drawString(title, (float) (24 - offset + loop), baseline);
        } else {
            g.drawString(title, 24, baseline);
        }
        g.setClip(oldClip);

        g.setFont(Theme.display((float) Math.round(26 * sc)));
        fm = g.getFontMetrics();
        g.setColor(Theme.CYAN);
        g.drawString(scoreFormat.format(Math.round(hud.score())), 24, (float) (70 * sc + fm.getAscent()));

        g.setFont(Theme.body((float) Math.round(14 * sc)));
        fm = g.getFontMetrics();
        g.setColor(new Color(255, 255, 255, 191));
        g.drawString(String.format("%.2f%% ACC", hud.accuracy()), 24, (float) (104 * sc + fm.getAscent()));

        double barW = 160 * sc, barH = 8 * sc, barX = 24, barY = 128 * sc;
        g.setColor(new Color(255, 255, 255, 31));
        g.fill(Theme.round(barX, barY, barW, barH, barH / 2));
        double hr = Math.max(0, hud.health()) / 100;
        Color hc = hr > 0.5 ? Theme.GREEN : hr > 0.25 ? Theme.GOLD : Theme.DANGER2;
        Shape hb = Theme.round(barX, barY, barW * hr, barH, barH / 2);
        Theme.glow(g, hb, Theme.alpha(hc, 0.6), 3, false);
        g.setColor(hc);
        g.fill(hb);

        if (hud.combo() > 1) {
            double bounce = hud.comboBounce();
            AffineTransform t = g.getTransform();
            g.translate(w / 2.0, 30 * sc);
            g.scale(1 + bounce * 0.25, 1 + bounce * 0.25);
            g.setFont(Theme.display((float) Math.round(42 * sc)));
            fm = g.getFontMetrics();
            String c = String.valueOf(hud.combo());
            Theme.glowText(g, c, -fm.stringWidth(c) / 2f, fm.getAscent(), Color.WHITE, new Color(255, 95, 209, 150), 6);
            g.setFont(Theme.body((float) Math.round(13 * sc)));
            fm = g.getFontMetrics();
            g.setColor(new Color(255, 255, 255, 178));
            g.drawString("COMBO", -fm.stringWidth("COMBO") / 2f, (float) (46 * sc + fm.getAscent()));
            g.setTransform(t);
        }

        g.setFont(Theme.body((float) Math.round(13 * sc)));
        fm = g.getFontMetrics();
        String right = hud.timeText() + "  ·  ESC to pause";
        g.setColor(new Color(255, 255, 255, 166));
        g.drawString(right, w - 24 - fm.stringWidth(right), (float) (20 * sc + fm.getAscent()));

        double pW = 220 * sc, pH = 6 * sc, pX = w - 24 - pW, pY = 40 * sc;
        g.setColor(new Color(255, 255, 255, 31));
        g.fill(Theme.round(pX, pY, pW, pH, pH / 2));
        Shape pb = Theme.round(pX, pY, pW * Math.min(1, hud.progress()), pH, pH / 2);
        Theme.glow(g, pb, Theme.alpha(Theme.PURPLE, 0.6), 2, false);
        g.setColor(Theme.PURPLE);
        g.fill(pb);

        if (hud.practiceText() != null) {
            g.setFont(Theme.display((float) Math.round(13 * sc)));
            fm = g.getFontMetrics();
            Theme.glowText(g, hud.practiceText(), (float) (w - 24 - fm.stringWidth(hud.practiceText())),
                    (float) (56 * sc + fm.getAscent()), Theme.GOLD, new Color(255, 215, 94, 150), 3);
        }
    }

    // ------------------------------------------------------------------ calibration screen
    public void renderCalibration(Graphics2D g, CalibrationFrame f, int width, int height) {
        resize(width, height);
        Theme.aa(g);
        double scale = f.largeUI() ? 1.2 : 1;
        drawBackground(g, f.time(), w, h);

        double cx = w / 2.0, cy = h * 0.44, targetR = Math.min(w, h) * 0.085, maxR = targetR * 3.0;
        double frac = Math.min(Math.max(f.timeToNextTick() / f.tickInterval(), 0), 1);
        double ringR = targetR + (maxR - targetR) * frac;
        double pulse = f.tickPulse();

        Ellipse2D.Double target = new Ellipse2D.Double(cx - targetR, cy - targetR, targetR * 2, targetR * 2);
        g.setColor(new Color(76, 243, 255, (int) (255 * Math.min(1, 0.06 + pulse * 0.22))));
        g.fill(target);
        Theme.glow(g, target, new Color(76, 243, 255, 204), 7 + pulse * 14, false);
        g.setStroke(new BasicStroke((float) (3 + pulse * 3)));
        g.setColor(new Color(76, 243, 255, (int) (255 * Math.min(1, 0.55 + pulse * 0.45))));
        g.draw(target);

        Ellipse2D.Double ring = new Ellipse2D.Double(cx - ringR, cy - ringR, ringR * 2, ringR * 2);
        Theme.glow(g, ring, new Color(178, 107, 255, 178), 6, false);
        g.setStroke(new BasicStroke(2.5f));
        g.setColor(new Color(178, 107, 255, (int) (255 * (0.25 + (1 - frac) * 0.65))));
        g.draw(ring);

        g.setFont(Theme.display((float) Math.round(26 * scale)));
        FontMetrics fm = g.getFontMetrics();
        String head = "OFFSET CALIBRATION";
        Theme.glowText(g, head, (float) (cx - fm.stringWidth(head) / 2.0), (float) (h * 0.12 + fm.getAscent()), Color.WHITE,
                new Color(76, 243, 255, 153), 6);
        g.setFont(Theme.body((float) Math.round(16 * scale)));
        fm = g.getFontMetrics();
        String sub = f.started() ? "Tap SPACE (or any lane key) on every tick" : "Get ready…";
        g.setColor(new Color(242, 240, 251, 191));
        g.drawString(sub, (float) (cx - fm.stringWidth(sub) / 2.0), (float) (h * 0.12 + 40 * scale + fm.getAscent()));

        double pW = Math.min(360 * scale, w * 0.6), pH = 10 * scale, pX = cx - pW / 2, pY = h * 0.78;
        g.setColor(new Color(255, 255, 255, 31));
        g.fill(Theme.round(pX, pY, pW, pH, pH / 2));
        double ratio = Math.min(1, f.tapsRecorded() / (double) f.tapsRequired());
        if (ratio > 0) {
            Shape pb = Theme.round(pX, pY, pW * ratio, pH, pH / 2);
            Theme.glow(g, pb, Theme.alpha(Theme.GREEN, 0.6), 5, false);
            g.setColor(Theme.GREEN);
            g.fill(pb);
        }
        g.setFont(Theme.body((float) Math.round(13 * scale)));
        fm = g.getFontMetrics();
        String esc = "Esc to cancel";
        g.setColor(new Color(242, 240, 251, 115));
        g.drawString(esc, (float) (cx - fm.stringWidth(esc) / 2.0), (float) (pY + pH + 14 * scale + fm.getAscent()));
    }
}
