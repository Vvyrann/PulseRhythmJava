package game;

import java.util.EnumMap;
import java.util.Map;

/**
 * Pure scoring bookkeeping (port of ScoreManager.js): classify a timing delta,
 * then update score / combo / accuracy / health. Knows nothing of audio or rendering.
 */
public final class ScoreManager {
    // Timing windows (ms)
    public static double window(Judgement j) {
        switch (j) {
            case PERFECT: return 60;
            case GREAT: return 100;
            case GOOD: return 150;
            case BAD: return 200;
            default: return 0;
        }
    }

    // Hold-tail release windows (ms): only two tiers.
    public static final double RELEASE_PERFECT_MS = 100;
    public static final double RELEASE_GOOD_MS = 150;

    private static double basePoints(Judgement j) {
        switch (j) {
            case PERFECT: return 1000;
            case GREAT: return 700;
            case GOOD: return 400;
            case BAD: return 100;
            default: return 0;
        }
    }

    private static double healthDelta(Judgement j) {
        switch (j) {
            case PERFECT: return 1.2;
            case GREAT: return 0.8;
            case GOOD: return 0.2;
            case BAD: return -3;
            default: return -6;
        }
    }

    public static final double GOLDEN_MULTIPLIER = 3;
    public static final double GOLDEN_FLAT_BONUS = 500;

    /** Result-screen letter grade thresholds by accuracy. */
    public static String gradeFor(double accuracy) {
        if (accuracy >= 99.5) return "SS";
        if (accuracy >= 95) return "S";
        if (accuracy >= 90) return "A";
        if (accuracy >= 80) return "B";
        if (accuracy >= 70) return "C";
        return "D";
    }

    public double score;
    public int combo;
    public int maxCombo;
    public double health = 100;
    public final Map<Judgement, Integer> counts = new EnumMap<>(Judgement.class);
    public int totalJudged;
    private double accuracySum;

    public ScoreManager() { reset(); }

    public void reset() {
        score = 0;
        combo = 0;
        maxCombo = 0;
        health = 100;
        for (Judgement j : Judgement.values()) counts.put(j, 0);
        totalJudged = 0;
        accuracySum = 0;
    }

    /** Judgement for an absolute timing delta (ms), or null if outside all windows. */
    public static Judgement classify(double absDeltaMs, double mult) {
        if (absDeltaMs <= window(Judgement.PERFECT) * mult) return Judgement.PERFECT;
        if (absDeltaMs <= window(Judgement.GREAT) * mult) return Judgement.GREAT;
        if (absDeltaMs <= window(Judgement.GOOD) * mult) return Judgement.GOOD;
        if (absDeltaMs <= window(Judgement.BAD) * mult) return Judgement.BAD;
        return null;
    }

    /** Release-timing judgement: PERFECT, GOOD, or null (= dropped hold). */
    public static Judgement classifyRelease(double absDeltaMs, double mult) {
        if (absDeltaMs <= RELEASE_PERFECT_MS * mult) return Judgement.PERFECT;
        if (absDeltaMs <= RELEASE_GOOD_MS * mult) return Judgement.GOOD;
        return null;
    }

    public static double scaledWindow(Judgement j, double mult) { return window(j) * mult; }

    /** Applies a judgement for a normal/golden note; returns the score delta awarded. */
    public int applyJudgement(Judgement j, boolean golden) {
        counts.merge(j, 1, Integer::sum);
        totalJudged++;

        if (j == Judgement.MISS) {
            combo = 0;
        } else {
            combo++;
            maxCombo = Math.max(maxCombo, combo);
        }

        double comboMultiplier = 1 + Math.min(combo / 50.0, 1.5); // up to 2.5x at 75+ combo
        double points = basePoints(j) * comboMultiplier;
        if (golden && j != Judgement.MISS) points = points * GOLDEN_MULTIPLIER + GOLDEN_FLAT_BONUS;
        int rounded = (int) jsRound(points);
        score += rounded;

        health = Math.max(0, Math.min(100, health + healthDelta(j) * (golden ? 1.5 : 1)));
        accuracySum += j.weight;
        return rounded;
    }

    public int applyJudgement(Judgement j) { return applyJudgement(j, false); }

    /** JS Math.round semantics (round half up). */
    static double jsRound(double v) { return Math.floor(v + 0.5); }

    public double accuracy() {
        if (totalJudged == 0) return 100;
        return (accuracySum / totalJudged) * 100;
    }

    /** Combo bump for a successful hold-tail release (no counts/accuracy/health change). */
    public void bumpComboForHoldTail() {
        combo++;
        maxCombo = Math.max(maxCombo, combo);
    }

    public boolean isAlive() { return health > 0; }

    /** Final run summary (ScoreManager.buildResult). */
    public static final class Result {
        public double score, accuracy;
        public int maxCombo, notesHit, perfectCount;
        public Map<Judgement, Integer> counts = new EnumMap<>(Judgement.class);
        public boolean cleared, fullCombo, allPerfect;
        public String grade;
        public double playTimeSeconds;
    }

    public Result buildResult(double playTimeSeconds) {
        Result r = new Result();
        boolean fullCombo = totalJudged > 0 && counts.get(Judgement.MISS) == 0;
        boolean allPerfect = fullCombo && counts.get(Judgement.PERFECT) == totalJudged;
        r.score = score;
        r.accuracy = accuracy();
        r.maxCombo = maxCombo;
        r.counts.putAll(counts);
        r.notesHit = totalJudged - counts.get(Judgement.MISS);
        r.perfectCount = counts.get(Judgement.PERFECT);
        r.cleared = isAlive();
        r.grade = isAlive() ? gradeFor(r.accuracy) : "F"; // a failed run always grades F
        r.fullCombo = fullCombo;
        r.allPerfect = allPerfect;
        r.playTimeSeconds = playTimeSeconds;
        return r;
    }
}
