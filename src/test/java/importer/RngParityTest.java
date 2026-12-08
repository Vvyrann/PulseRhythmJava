package importer;

import org.junit.Test;
import static org.junit.Assert.*;

public class RngParityTest {
    private static String run(String seed) {
        AutoMapper.Rng r = AutoMapper.createSeededRng(seed);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) sb.append(i > 0 ? " " : "").append(String.format("%.12f", r.next()));
        return sb.toString();
    }

    /** Expected values produced by running the ORIGINAL JS (xmur3 + mulberry32) under node. */
    @Test public void matchesOriginalJavascriptSequence() {
        assertEquals("0.570236798376 0.143659485504 0.377179735573 0.384237569291", run("song-1:normal"));
        assertEquals("0.754774068715 0.316658338998 0.399572994327 0.924366500461", run("neon-pulse:hard"));
        assertEquals("0.591182969045 0.592788509093 0.221633074339 0.617369083688", run("x"));
    }
}
