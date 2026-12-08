package game;

import java.util.List;

/**
 * Immutable picture of one frame, built on the game thread and handed to the Swing painter.
 * The EDT never touches live game objects, so painting can't race with judging.
 */
public final class RenderSnapshot {
    public record NoteView(int lane, NoteType type, double time, double endTime, double duration,
                           String direction, int pairLane, boolean judged, boolean missed,
                           boolean holdActive, boolean holdComplete, boolean holdBroken,
                           Judgement judgement, double visualHitAt) {
        public boolean isHold() { return type == NoteType.HOLD; }
    }

    public record ParticleView(double x, double y, double size, double startSize, double rotation,
                               double life, double maxLife, int argb, ParticleSystem.Shape shape) {}

    public record TextView(double x, double y, double scale, double life, double maxLife, String text, int argb) {}

    public record Hud(String songTitle, String difficulty, double score, double accuracy, double health,
                      int combo, double comboBounce, double progress, String timeText, boolean largeUI,
                      String modsText, String practiceText) {}

    public record Milestone(int combo, double life, double maxLife) {}

    public final double songTime;
    public final double reactionTime;
    public final Lane.LaneColor[] laneColors;
    public final double[] pressGlow;
    public final boolean[] pressed;
    public final String[] laneLabels;
    public final List<NoteView> notes;
    public final List<ParticleView> particles;
    public final List<TextView> texts;
    public final double judgementPulse;
    public final double comboFlash;
    public final Milestone milestone;      // null when nothing is celebrating
    public final boolean hiddenActive;
    public final boolean reducedMotion;
    public final boolean colorblind;
    public final Hud hud;

    public RenderSnapshot(double songTime, double reactionTime, Lane.LaneColor[] laneColors, double[] pressGlow,
                          boolean[] pressed, String[] laneLabels, List<NoteView> notes, List<ParticleView> particles,
                          List<TextView> texts, double judgementPulse, double comboFlash, Milestone milestone,
                          boolean hiddenActive, boolean reducedMotion, boolean colorblind, Hud hud) {
        this.songTime = songTime;
        this.reactionTime = reactionTime;
        this.laneColors = laneColors;
        this.pressGlow = pressGlow;
        this.pressed = pressed;
        this.laneLabels = laneLabels;
        this.notes = notes;
        this.particles = particles;
        this.texts = texts;
        this.judgementPulse = judgementPulse;
        this.comboFlash = comboFlash;
        this.milestone = milestone;
        this.hiddenActive = hiddenActive;
        this.reducedMotion = reducedMotion;
        this.colorblind = colorblind;
        this.hud = hud;
    }
}
