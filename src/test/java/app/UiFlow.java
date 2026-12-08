package app;

import game.*;
import models.SongGroup;

import javax.sound.sampled.*;
import javax.swing.*;
import java.awt.event.KeyEvent;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Manual end-to-end harness (not JUnit): real Application, real key events, silent audio device. */
public final class UiFlow {
    static Application app;

    /** Like a real key press: the OS timestamp is taken NOW on this thread, delivery happens later on the EDT. */
    static void key(int code, boolean down) throws Exception {
        KeyEvent ev = new KeyEvent(app.frame(), down ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED);
        SwingUtilities.invokeLater(() -> java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().dispatchEvent(ev));
    }

    static void check(boolean ok, String what) { System.out.println((ok ? "PASS " : "FAIL ") + what); if (!ok) failures++; }
    static int failures;

    public static void main(String[] a) throws Exception {
        Path data = Files.createTempDirectory("pulse-flow");
        System.setProperty("pulse.data", data.toString());
        SwingUtilities.invokeAndWait(() -> { try { app = new Application(); app.start(); } catch (Exception e) { throw new RuntimeException(e); } });
        Thread.sleep(800);

        // ---- 1. import a generated WAV via the same path drag-and-drop uses
        File wav = new File(data.toFile(), "My Test Tone.wav");
        int sr = 22050; byte[] pcm = new byte[sr * 12 * 2];
        for (int i = 0; i < sr * 12; i++) {
            double beat = (i / (double) sr) % 0.5;
            double env = Math.exp(-beat * 14);
            short v = (short) (Math.sin(i * 2 * Math.PI * (beat < 0.01 ? 120 : 220) / sr) * 12000 * env);
            pcm[2 * i] = (byte) v; pcm[2 * i + 1] = (byte) (v >> 8);
        }
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(pcm), new AudioFormat(sr, 16, 1, true, false), sr * 12L), AudioFileFormat.Type.WAVE, wav);
        long before = wav.length();
        SwingUtilities.invokeAndWait(() -> app.importPaths(List.of(wav.toPath())));
        long t0 = System.currentTimeMillis();
        while (app.library.getGroups().stream().noneMatch(g -> g.imported) && System.currentTimeMillis() - t0 < 60000) Thread.sleep(200);
        check(app.library.getGroups().stream().anyMatch(g -> g.imported), "dropped WAV imported and auto-mapped");
        check(wav.length() == before && wav.exists(), "original file untouched");
        Thread.sleep(500);
        check(app.isCurrent(Application.SONGS), "import jumps to song select");
        UiSmoke.app = app; UiSmoke.shot("10-songs-after-import");

        // ---- 2. key remapping through the global key dispatcher
        SwingUtilities.invokeAndWait(() -> app.openSettings(() -> app.show(Application.TITLE)));
        SwingUtilities.invokeAndWait(() -> app.input.beginRemap(0, c -> {}));
        key(KeyEvent.VK_Q, true); key(KeyEvent.VK_Q, false); Thread.sleep(200);
        check(app.settings.keys[0] == KeyEvent.VK_Q, "remap lane 1 to Q");
        SwingUtilities.invokeAndWait(app.settings::resetKeys);
        check(app.settings.keys[0] == KeyEvent.VK_D, "keys reset");
        key(KeyEvent.VK_ESCAPE, true); key(KeyEvent.VK_ESCAPE, false); Thread.sleep(300);
        check(app.isCurrent(Application.TITLE), "Esc leaves settings");

        // ---- 3. calibration with synthetic +40ms tapper
        SwingUtilities.invokeAndWait(() -> app.startCalibration());
        Thread.sleep(300);
        double anchor = -1;
        // anchor is private; derive from first frame: tick times are 0.5s multiples after anchor -> read via frame()
        var f = app.calibration.frame();
        double now = app.audio.now();
        anchor = now + f.timeToNextTick();   // next tick (before start: first tick)
        for (int k = 0; k < CalibrationController.REQUIRED_TAPS + 2 && app.calibration.isActive(); k++) {
            double target = anchor + k * 0.5 + 0.040;
            while (app.audio.now() < target) Thread.sleep(1);
            key(KeyEvent.VK_SPACE, true); key(KeyEvent.VK_SPACE, false);
        }
        Thread.sleep(300);
        System.out.println("calibrated offset = " + app.settings.hitOffsetMs);
        check(!app.calibration.isActive(), "calibration finished after 8 taps");
        check(Math.abs(app.settings.hitOffsetMs - 40) <= 15, "calibration measured ~+40ms");
        SwingUtilities.invokeAndWait(() -> app.settings.setHitOffsetMs(0));

        // ---- 4. full perfect-play run with real key events, results overlay, replay
        SongGroup g = app.library.getGroups().stream().filter(x -> x.title.equals("Neon Pulse")).findFirst().orElseThrow();
        SwingUtilities.invokeAndWait(() -> app.play(new Application.PlayRequest(g, g.difficulties.get(0), "normal", new Mods(), false)));
        t0 = System.currentTimeMillis();
        while (app.game.state() != Game.State.PLAYING && System.currentTimeMillis() - t0 < 20000) Thread.sleep(50);
        check(app.game.state() == Game.State.PLAYING, "song started");
        List<Note> notes = app.game.beatmap().notes;
        record Ev(double t, int lane, boolean down) {}
        List<Ev> script = new ArrayList<>();
        for (Note n : notes) { script.add(new Ev(n.time, n.lane, true)); script.add(new Ev(n.isHold() ? n.endTime() : n.time + 0.05, n.lane, false)); }
        script.sort(Comparator.comparingDouble(Ev::t));
        int[] keys = app.settings.keys;
        int i = 0;
        boolean pausedTested = false;
        while (app.game.state() != Game.State.FINISHED && System.currentTimeMillis() - t0 < 120000) {
            double st = app.audio.songTime();
            while (i < script.size() && script.get(i).t <= st + 0.001) { Ev e = script.get(i++); key(keys[e.lane], e.down); }
            if (!pausedTested && st > 6 && System.getProperty("nopause") == null) {
                pausedTested = true;
                UiSmoke.shot("11-playing"); 
                key(KeyEvent.VK_ESCAPE, true); key(KeyEvent.VK_ESCAPE, false); Thread.sleep(400);
                check(app.game.state() == Game.State.PAUSED, "Esc pauses");
                key(KeyEvent.VK_ESCAPE, true); key(KeyEvent.VK_ESCAPE, false);
                Thread.sleep(5000);
                check(app.game.state() == Game.State.PLAYING, "Esc resumes after countdown");
            }
            Thread.sleep(1);
        }
        check(app.game.state() == Game.State.FINISHED, "song finished");
        Thread.sleep(600);
        UiSmoke.shot("12-results");
        var rec = app.storage.record(app.game.beatmap().id);
        check(rec != null && rec.bestScore > 0, "result saved: score " + (rec == null ? 0 : rec.bestScore) + " acc " + (rec == null ? 0 : rec.bestAccuracy));
        check(app.storage.hasReplay(app.game.beatmap().id), "replay saved");
        var res = app.game.score().buildResult(0);
        System.out.println("counts=" + res.counts + " maxCombo=" + res.maxCombo);
        Map<NoteType, Integer> types = new EnumMap<>(NoteType.class);
        for (Note n : app.game.beatmap().notes) types.merge(n.type, 1, Integer::sum);
        for (Note n : app.game.beatmap().notes) if (n.judgement == Judgement.MISS || n.missed) System.out.println("MISSED note t=" + n.time + " lane=" + n.lane + " type=" + n.type + " dur=" + n.duration + " dir=" + n.direction);
        int idx = 0; for (Note n : app.game.beatmap().notes) { if (idx >= 13 && idx <= 18) System.out.println(idx + ": t=" + n.time + " lane=" + n.lane + " " + n.type + " dur=" + n.duration + " dir=" + n.direction + " j=" + n.judgement); idx++; }
        System.out.println("note types=" + types);
        System.out.println("achievements=" + app.storage.getUnlockedAchievements());
        System.out.println("failures=" + failures);
        app.quit();
    }
}
