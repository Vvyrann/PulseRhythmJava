package game;

import java.util.Random;

/**
 * Pooled particle engine (port of ParticleSystem.js). Particles are allocated once
 * and recycled - nothing is created or destroyed per frame.
 */
public final class ParticleSystem {
    public enum Shape { SPARK, GLOW, TRAIL, CIRCLE, DIAMOND, RIPPLE }

    public static final int POOL_SIZE = 400;
    public static final int TEXT_POOL_SIZE = 24;

    public static final class Particle {
        public boolean active;
        public double x, y, vx, vy, size, startSize, rotation, rotationSpeed, life, maxLife;
        /** Packed ARGB base color; alpha channel carries the particle's own base alpha. */
        public int argb = 0xFFFFFFFF;
        public Shape shape = Shape.SPARK;
    }

    public static final class FloatingText {
        public boolean active;
        public double x, y, scale = 1, life, maxLife;
        public String text = "";
        public int argb = 0xFFFFFFFF;
    }

    public final Particle[] pool = new Particle[POOL_SIZE];
    public final FloatingText[] textPool = new FloatingText[TEXT_POOL_SIZE];
    private int cursor, textCursor;
    private final Random rnd = new Random();

    public ParticleSystem() {
        for (int i = 0; i < pool.length; i++) pool[i] = new Particle();
        for (int i = 0; i < textPool.length; i++) textPool[i] = new FloatingText();
    }

    /** Parses "#RRGGBB" into packed opaque ARGB. */
    public static int hex(String hex) {
        return 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
    }

    private Particle next() {
        Particle p = pool[cursor];
        cursor = (cursor + 1) % pool.length; // steal the oldest if the pool wraps
        return p;
    }

    private FloatingText nextText() {
        FloatingText t = textPool[textCursor];
        textCursor = (textCursor + 1) % textPool.length;
        return t;
    }

    private void init(Particle p, double x, double y, double vx, double vy, double size, double rot, double rotSpeed,
                      int argb, Shape shape, double life) {
        p.active = true;
        p.x = x; p.y = y; p.vx = vx; p.vy = vy;
        p.size = p.startSize = size;
        p.rotation = rot; p.rotationSpeed = rotSpeed;
        p.argb = argb;
        p.shape = shape;
        p.life = p.maxLife = life;
    }

    /** Burst of sparks + a glow + a ripple at a hit location. */
    public void emitHitBurst(double x, double y, int argb, double intensity) {
        int sparkCount = (int) Math.round(10 * intensity);
        for (int i = 0; i < sparkCount; i++) {
            double angle = (Math.PI * 2 * i) / sparkCount + rnd.nextDouble() * 0.3;
            double speed = 120 + rnd.nextDouble() * 180;
            init(next(), x, y, Math.cos(angle) * speed, Math.sin(angle) * speed,
                    (3 + rnd.nextDouble() * 3) * intensity, angle, (rnd.nextDouble() - 0.5) * 6,
                    argb, Shape.SPARK, 0.45 + rnd.nextDouble() * 0.2);
        }
        init(next(), x, y, 0, 0, 40 * intensity, 0, 0, argb, Shape.GLOW, 0.3);
        init(next(), x, y, 0, 0, 12, 0, 0, argb, Shape.RIPPLE, 0.4 * intensity);
    }

    /** Small red flash puff for misses (rgba(255,70,70,0.8)). */
    public void emitMissFlash(double x, double y) {
        init(next(), x, y, 0, -30, 26, 0, 0, 0xCCFF4646, Shape.GLOW, 0.35);
    }

    public void emitHoldTrail(double x, double y, int argb) {
        init(next(), x + (rnd.nextDouble() - 0.5) * 10, y, (rnd.nextDouble() - 0.5) * 20,
                -40 - rnd.nextDouble() * 20, 4 + rnd.nextDouble() * 3, 0, 0, argb, Shape.TRAIL, 0.35);
    }

    public void emitGoldenSparkle(double x, double y) {
        init(next(), x + (rnd.nextDouble() - 0.5) * 20, y + (rnd.nextDouble() - 0.5) * 20,
                (rnd.nextDouble() - 0.5) * 40, (rnd.nextDouble() - 0.5) * 40, 5 + rnd.nextDouble() * 3,
                rnd.nextDouble() * Math.PI, (rnd.nextDouble() - 0.5) * 4, 0xFFFFD75E, Shape.DIAMOND, 0.5);
    }

    public void emitJudgementText(double x, double y, String text, int argb) {
        FloatingText t = nextText();
        t.active = true;
        t.x = x; t.y = y;
        t.text = text;
        t.argb = argb;
        t.scale = 1;
        t.life = t.maxLife = 0.6;
    }

    public void update(double dt) {
        for (Particle p : pool) {
            if (!p.active) continue;
            p.life -= dt;
            if (p.life <= 0) { p.active = false; continue; }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.rotation += p.rotationSpeed * dt;
            if (p.shape == Shape.RIPPLE) {
                p.size = p.startSize + (1 - p.life / p.maxLife) * 70;
            } else {
                p.vx *= 0.92;
                p.vy *= 0.92;
                p.size = p.startSize * (p.life / p.maxLife);
            }
        }
        for (FloatingText t : textPool) {
            if (!t.active) continue;
            t.life -= dt;
            if (t.life <= 0) { t.active = false; continue; }
            t.y -= 40 * dt;
            double progress = 1 - t.life / t.maxLife;
            t.scale = progress < 0.15 ? 1 + (0.15 - progress) * 2 : 1;
        }
    }

    public void clear() {
        for (Particle p : pool) p.active = false;
        for (FloatingText t : textPool) t.active = false;
    }
}
