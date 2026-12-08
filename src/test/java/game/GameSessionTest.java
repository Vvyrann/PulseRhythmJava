
package game;

import java.util.ArrayList;
import java.util.List;

public class GameSessionTest {

    public static void main(String[] args) throws InterruptedException {
        List<Note> notes = new ArrayList<>();

        notes.add(new Note(1, 0, NoteType.HOLD, 1000, 1000));
        notes.add(new Note(2, 1, NoteType.TAP, 1200, 0));

        Beatmap beatmap = new Beatmap(
            "Test Map",
            "test.mp3",
            Difficulty.get("normal"),
            4,
            120,
            notes
        );

        GameSession session = new GameSession(beatmap);
        session.start();

        Thread.sleep(1000);

        Judgement hold = session.startHoldNote(0);

        Thread.sleep(200);

        Judgement tap = session.hitTapNote(1);

        System.out.println("Hold: " + hold);
        System.out.println("Tap: " + tap);
        System.out.println("Score: " + session.getScoreManager().getScore());
        System.out.println("Combo: " + session.getScoreManager().getCombo());

        session.stop();
    }
}
