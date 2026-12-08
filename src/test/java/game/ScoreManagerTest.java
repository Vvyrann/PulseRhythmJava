package game;

import org.junit.Test;
import static org.junit.Assert.*;

public class ScoreManagerTest {
    @Test public void classifiesAgainstSpecWindows() {
        assertEquals(Judgement.PERFECT, ScoreManager.classify(0, 1));
        assertEquals(Judgement.PERFECT, ScoreManager.classify(60, 1));
        assertEquals(Judgement.GREAT, ScoreManager.classify(61, 1));
        assertEquals(Judgement.GREAT, ScoreManager.classify(100, 1));
        assertEquals(Judgement.GOOD, ScoreManager.classify(150, 1));
        assertEquals(Judgement.BAD, ScoreManager.classify(200, 1));
        assertNull(ScoreManager.classify(201, 1));
    }

    @Test public void difficultyScalesWindows() {
        assertEquals(Judgement.PERFECT, ScoreManager.classify(70, 1.25));   // Easy: 75ms
        assertEquals(Judgement.GREAT, ScoreManager.classify(70, 0.85));     // Hard: 51ms perfect
        assertNull(ScoreManager.classify(150, 0.65));                        // Expert: 130ms bad window
    }

    @Test public void comboAndScoreAccumulate() {
        ScoreManager s = new ScoreManager();
        int p1 = s.applyJudgement(Judgement.PERFECT);
        int p2 = s.applyJudgement(Judgement.PERFECT);
        assertTrue(p2 >= p1);
        assertEquals(2, s.combo);
        s.applyJudgement(Judgement.MISS);
        assertEquals(0, s.combo);
        assertEquals(2, s.maxCombo);
        assertEquals(100 - 0, s.accuracy() > 0 ? 100 : 0);
    }

    @Test public void goldenIsWorthMore() {
        ScoreManager a = new ScoreManager(), b = new ScoreManager();
        assertTrue(a.applyJudgement(Judgement.PERFECT, true) > b.applyJudgement(Judgement.PERFECT, false));
    }

    @Test public void missesDrainHealthAndFailTheRun() {
        ScoreManager s = new ScoreManager();
        int n = 0;
        while (s.isAlive() && n++ < 1000) s.applyJudgement(Judgement.MISS);
        assertFalse(s.isAlive());
        ScoreManager.Result r = s.buildResult(10);
        assertFalse(r.cleared);
        assertEquals("F", r.grade);
    }

    @Test public void fullComboAndAllPerfectFlags() {
        ScoreManager s = new ScoreManager();
        for (int i = 0; i < 10; i++) s.applyJudgement(Judgement.PERFECT);
        ScoreManager.Result r = s.buildResult(5);
        assertTrue(r.fullCombo && r.allPerfect && r.cleared);
        assertEquals(100, r.accuracy, 1e-9);
        assertEquals(10, r.notesHit);

        ScoreManager t = new ScoreManager();
        t.applyJudgement(Judgement.PERFECT);
        t.applyJudgement(Judgement.GREAT);
        ScoreManager.Result r2 = t.buildResult(5);
        assertTrue(r2.fullCombo);
        assertFalse(r2.allPerfect);
    }

    @Test public void releaseWindows() {
        assertEquals(Judgement.PERFECT, ScoreManager.classifyRelease(100, 1));
        assertEquals(Judgement.GOOD, ScoreManager.classifyRelease(150, 1));
        assertNull(ScoreManager.classifyRelease(151, 1));
    }

    @Test public void gradeThresholdsAreMonotonic() {
        String order = "FDCBAS";
        int last = -1;
        for (double acc = 0; acc <= 100; acc += 0.5) {
            int idx = order.indexOf(ScoreManager.gradeFor(acc).charAt(0));
            assertTrue("grade at " + acc, idx >= last);
            last = idx;
        }
    }
}
