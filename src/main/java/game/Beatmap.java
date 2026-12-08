package game;

import audio.PcmBuffer;
import models.ChartData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Wraps a parsed chart into Note instances (port of Beatmap.js). */
public final class Beatmap {
    public static final int LANES = 4;

    public final String id;
    public final String title;
    public final String artist;
    public final String difficulty;
    public final double bpm;
    public final double offset;
    public final double length;
    public final Double previewStart;
    public final Double previewTime;
    public final List<Note> notes;
    private final List<List<Note>> byLane;

    /** Player-chosen Easy/Normal/... modifiers allowed? False for hand-charted imports. */
    public boolean allowsDifficultyModifiers = true;
    /** Real decoded track for imported songs; null means "synthesize the built-in soundtrack". */
    public PcmBuffer audio;
    public boolean imported;

    public Beatmap(ChartData raw) {
        this.id = raw.id;
        this.title = raw.title == null ? "Untitled" : raw.title;
        this.artist = raw.artist == null ? "" : raw.artist;
        this.difficulty = raw.difficulty;
        this.bpm = raw.bpm > 0 ? raw.bpm : 120;
        this.offset = raw.offset;
        this.length = raw.length;
        this.previewStart = raw.previewStart;
        this.previewTime = raw.previewTime;

        List<Note> built = new ArrayList<>();
        if (raw.notes != null) {
            for (ChartData.RawNote d : raw.notes) {
                built.add(new Note(d));
                // A 'double' spawns a paired twin in another lane, judged independently.
                if ("double".equalsIgnoreCase(d.type) && d.pairLane != null) {
                    ChartData.RawNote twin = new ChartData.RawNote(d.time, d.pairLane, "tap");
                    built.add(new Note(twin));
                }
            }
        }
        built.sort(Comparator.comparingDouble(n -> n.time)); // stable, like Array.sort
        this.notes = built;

        this.byLane = new ArrayList<>();
        for (int i = 0; i < LANES; i++) byLane.add(new ArrayList<>());
        for (Note n : notes) {
            if (n.lane >= 0 && n.lane < LANES) byLane.get(n.lane).add(n);
        }
    }

    public int noteCount() { return notes.size(); }

    public List<Note> notesInLane(int lane) {
        return lane >= 0 && lane < LANES ? byLane.get(lane) : List.of();
    }
}
