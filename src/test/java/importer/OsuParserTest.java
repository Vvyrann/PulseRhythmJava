package importer;

import org.junit.Test;
import static org.junit.Assert.*;

public class OsuParserTest {
    static final String VALID = String.join("\n",
        "osu file format v14", "",
        "[General]", "AudioFilename: song.mp3", "PreviewTime: 12500", "Mode: 3", "",
        "[Metadata]", "Title:My Song", "Artist:Some Band", "Creator:Mapper", "Version:Hard", "Tags:a b  c", "",
        "[Difficulty]", "CircleSize:4", "",
        "[Events]", "//Background and Video events", "0,0,\"bg.jpg\",0,0", "",
        "[TimingPoints]", "1000,500,4,2,0,60,1,0", "5000,-50,4,2,0,60,0,0", "",
        "[HitObjects]",
        "64,192,1000,1,0,0:0:0:0:",       // lane 1 tap
        "192,192,1500,1,0,0:0:0:0:",      // lane 2 tap
        "320,192,2000,128,0,3000:0:0:0:0:", // lane 3 hold 1s
        "448,192,2500,1,0,0:0:0:0:",      // lane 4 tap
        "garbage line",
        "256,192,3000,2,0,L|300:200,1,100", // slider -> skipped
        "");

    @Test public void parsesValidManiaChartIntoPulseUnits() {
        OsuParser.Result r = OsuParser.parse(VALID);
        assertTrue(r.message, r.ok);
        OsuParser.Parsed d = r.data;
        assertEquals("song.mp3", d.audioFilename);
        assertEquals(Integer.valueOf(12500), d.previewTimeMs);
        assertEquals("My Song", d.title);
        assertEquals("Some Band", d.artist);
        assertEquals("Hard", d.version);
        assertEquals(java.util.List.of("a", "b", "c"), d.tags);
        assertEquals("bg.jpg", d.background);
        assertEquals(120.0, d.bpm, 1e-9);
        assertEquals(4, d.noteCount());
        assertEquals(1.0, d.notes.get(0).time, 1e-9);          // ms -> seconds
        assertEquals(1, d.notes.get(0).lane);                  // 0-indexed column -> 1-indexed lane
        assertEquals("hold", d.notes.get(2).type);
        assertEquals(1.0, d.notes.get(2).duration, 1e-9);
        assertEquals(3, d.notes.get(2).lane);
        assertEquals(4, d.notes.get(3).lane);
        assertEquals(3.0, d.lastNoteEndTime, 1e-9);
    }

    @Test public void rejectsNonManiaAndWrongKeyCount() {
        OsuParser.Result std = OsuParser.parse(VALID.replace("Mode: 3", "Mode: 0"));
        assertFalse(std.ok);
        assertEquals("unsupported-mode", std.reason);
        OsuParser.Result k5 = OsuParser.parse(VALID.replace("CircleSize:4", "CircleSize:5"));
        assertFalse(k5.ok);
        assertEquals("unsupported-key-count", k5.reason);
        assertEquals(Integer.valueOf(5), k5.keyCount);
    }

    @Test public void modeDefaultsToStandardWhenOmitted() {
        assertEquals("unsupported-mode", OsuParser.parse(VALID.replace("Mode: 3\n", "")).reason);
    }

    @Test public void emptyAndGarbageFailGracefully() {
        assertEquals("invalid-format", OsuParser.parse("").reason);
        assertEquals("invalid-format", OsuParser.parse("   \n ").reason);
        assertFalse(OsuParser.parse("this is not an osu file at all").ok);
        assertFalse(OsuParser.parse(null).ok);
    }

    @Test public void noHitObjectsIsReported() {
        String s = VALID.substring(0, VALID.indexOf("[HitObjects]")) + "[HitObjects]\n";
        assertEquals("no-hit-objects", OsuParser.parse(s).reason);
    }

    @Test public void toleratesCrlfAndBom() {
        assertTrue(OsuParser.parse("﻿" + VALID.replace("\n", "\r\n")).ok);
    }
}
