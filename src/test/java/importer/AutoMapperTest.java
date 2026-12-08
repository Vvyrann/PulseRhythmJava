package importer;

import audio.PcmBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public class AutoMapperTest {
    /** 20s of 60Hz kick bursts every 0.5s. */
    static PcmBuffer kickTrack(double seconds, double interval) {
        int n = (int) (seconds * PcmBuffer.RATE);
        float[] mono = new float[n];
        for (double t = 0.25; t < seconds - 0.2; t += interval) {
            int s = (int) (t * PcmBuffer.RATE);
            for (int i = 0; i < 0.12 * PcmBuffer.RATE && s + i < n; i++) {
                double env = Math.exp(-i / (0.03 * PcmBuffer.RATE));
                mono[s + i] += (float) (0.9 * env * Math.sin(2 * Math.PI * 60 * i / PcmBuffer.RATE));
            }
        }
        return PcmBuffer.fromMono(mono);
    }

    @Test public void findsTheKicksAndProducesValidChart() {
        OsuParser.Result r = AutoMapper.generate(kickTrack(20, 0.5), "kick_loop-test.wav", 1, "normal", "seed");
        assertTrue(r.message, r.ok);
        OsuParser.Parsed d = r.data;
        assertTrue("notes: " + d.noteCount(), d.noteCount() >= 25);
        assertEquals("kick loop test", d.title);
        assertEquals("Auto-Generated (Normal)", d.version);
        int onBeat = 0;
        for (models.ChartData.RawNote n : d.notes) {
            assertTrue(n.lane >= 1 && n.lane <= 4);
            double off = Math.abs(((n.time - 0.25) / 0.5) - Math.round((n.time - 0.25) / 0.5)) * 0.5;
            if (off < 0.04) onBeat++;
        }
        assertTrue("most notes should land on kicks: " + onBeat + "/" + d.noteCount(), onBeat >= d.noteCount() * 0.8);
        assertTrue(d.bpm >= 80 && d.bpm <= 180);
    }

    @Test public void noOverlapsAndAtMostTwoSimultaneous() {
        OsuParser.Result r = AutoMapper.generate(kickTrack(30, 0.4), "k.wav", 1, "hard", "s");
        assertTrue(r.ok);
        java.util.Map<Integer, Integer> perTime = new java.util.HashMap<>();
        double[] busy = new double[5];
        for (models.ChartData.RawNote n : r.data.notes) {
            assertTrue("lane overlap at " + n.time, n.time >= busy[n.lane] - 1e-9);
            busy[n.lane] = n.time + (n.duration == null ? 0 : n.duration);
            perTime.merge((int) Math.round(n.time * 1000), 1, Integer::sum);
        }
        for (int c : perTime.values()) assertTrue(c <= 2);
    }

    @Test public void deterministicPerSeedAndDifferentAcrossSeeds() {
        PcmBuffer p = kickTrack(20, 0.5);
        OsuParser.Result a = AutoMapper.generate(p, "x.wav", 1, "normal", "song:normal");
        OsuParser.Result b = AutoMapper.generate(p, "x.wav", 1, "normal", "song:normal");
        OsuParser.Result c = AutoMapper.generate(p, "x.wav", 1, "normal", "other:normal");
        assertEquals(a.data.noteCount(), b.data.noteCount());
        for (int i = 0; i < a.data.noteCount(); i++) {
            assertEquals(a.data.notes.get(i).time, b.data.notes.get(i).time, 0);
            assertEquals(a.data.notes.get(i).lane, b.data.notes.get(i).lane);
        }
        boolean differs = false;
        for (int i = 0; i < Math.min(a.data.noteCount(), c.data.noteCount()); i++) {
            if (a.data.notes.get(i).lane != c.data.notes.get(i).lane) { differs = true; break; }
        }
        assertTrue("lane choice should depend on the seed", differs);
    }

    @Test public void silenceIsRejectedFriendly() {
        OsuParser.Result r = AutoMapper.generate(new PcmBuffer(new short[44100 * 2 * 10]), "silent.wav", 1, "normal", "s");
        assertFalse(r.ok);
        assertEquals("no-rhythm-detected", r.reason);
    }

    @Test public void emptyAudioIsRejected() {
        assertFalse(AutoMapper.generate(null, "a.wav", 0, "normal", null).ok);
    }

    @Test public void easySkipsVocalPassAndHasNoMoreNotesThanNormal() {
        PcmBuffer p = kickTrack(25, 0.3);
        int easy = AutoMapper.generate(p, "x.wav", 1, "easy", "s").data.noteCount();
        int normal = AutoMapper.generate(p, "x.wav", 1, "normal", "s").data.noteCount();
        assertTrue("easy " + easy + " normal " + normal, easy <= normal);
    }

    @Test public void titleCleanup() {
        assertEquals("My Cool_Song".replace('_', ' '), AutoMapper.titleFromFilename("My Cool_Song.mp3"));
        assertEquals("Auto-Generated Track", AutoMapper.titleFromFilename(""));
    }
}
