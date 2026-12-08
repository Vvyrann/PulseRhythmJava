package audio;

import game.Beatmap;
import game.Judgement;
import models.Settings;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * High-level audio API (port of AudioManager.js) on top of {@link AudioEngine}.
 * songTime() is the single source of truth for "what second of the song is it" and may be
 * negative during the lead-in. Nothing positions notes from frame counts or sleeps.
 */
public final class AudioManager {
    /** Minimum scheduling gap before a song starts (strictly above the 3.0 s "3" countdown step). */
    public static final double MIN_PREROLL_SECONDS = 3.5;
    private static final double PREVIEW_FADE_IN = 0.8;
    private static final double PREVIEW_FADE_OUT = 0.45;
    private static final double MENU_THEME_FADE = 1.2;

    private final Settings settings;
    private final AudioEngine engine;

    // song state
    private volatile boolean paused = true;
    private volatile double pauseRaw;            // raw song position (before hit offset) while paused
    private volatile double playbackRate = 1;
    private PcmBuffer currentPcm;
    private AudioEngine.Track songTrack;
    private volatile SongClock clock;            // immutable snapshot used by the clock math

    private final Map<String, PcmBuffer> songCache = new ConcurrentHashMap<>();

    // sfx
    private final PcmBuffer[] hitSfx = new PcmBuffer[Judgement.values().length];
    private final PcmBuffer missSfx = Synth.miss();
    private final PcmBuffer menuSfx = Synth.menu();
    private final PcmBuffer comboSfx = Synth.comboMilestone();
    private final PcmBuffer comboBigSfx = Synth.comboMilestoneBig();
    private final PcmBuffer beepSfx = Synth.countdown(false);
    private final PcmBuffer beepGoSfx = Synth.countdown(true);
    private final PcmBuffer tickSfx = Synth.metronome();

    // preview / theme
    private final Object previewLock = new Object();
    private AudioEngine.Track preview;
    private volatile boolean previewPaused;
    private volatile double previewPausedPos;
    private PcmBuffer previewPcm;
    private AudioEngine.Track menuTheme;
    public volatile Runnable onPreviewEnded;

    private record SongClock(long startFrame, double resumeAt, double rate, boolean holdBeforeStart) {}

    public AudioManager(Settings settings) { this(settings, AudioEngine.create()); }

    public AudioManager(Settings settings, AudioEngine engine) {
        this.settings = settings;
        this.engine = engine;
        for (Judgement j : Judgement.values()) {
            if (j != Judgement.MISS) hitSfx[j.ordinal()] = Synth.hit(j);
        }
        applyVolumes();
    }

    public AudioEngine engine() { return engine; }

    /** Opens the audio device and starts the mixer thread (idempotent). */
    public void init() {
        engine.start();
        applyVolumes();
    }

    public void shutdown() { engine.shutdown(); }

    public boolean hardwareClock() { return engine.hardwareClock(); }

    public String status() { return engine.status(); }

    public void applyVolumes() {
        engine.setVolumes(settings.masterVolume, settings.musicVolume, settings.sfxVolume);
    }

    // ------------------------------------------------------------------ clocks
    /** Raw audio clock in seconds (no hit offset) - used by the calibration test. */
    public double nowAtNano(long nano) { return engine.outSecondsAtNano(nano); }

    public double now() { return nowAtNano(System.nanoTime()); }

    private double rawSongPosition(double outSeconds) {
        SongClock c = clock;
        if (c == null) return 0;
        double outFrames = outSeconds * AudioEngine.RATE;
        if (c.holdBeforeStart && outFrames < c.startFrame) return c.resumeAt;
        return c.resumeAt + (outFrames - c.startFrame) / AudioEngine.RATE * c.rate;
    }

    /** Song time at a System.nanoTime() instant: seconds since song start, minus the hit offset. */
    public double songTimeAtNano(long nano) {
        double raw = paused ? pauseRaw : rawSongPosition(engine.outSecondsAtNano(nano));
        return raw - settings.hitOffsetMs / 1000.0;
    }

    public double songTime() { return songTimeAtNano(System.nanoTime()); }

    public boolean isPaused() { return paused; }

    // ------------------------------------------------------------------ song playback
    public void setPlaybackRate(double rate) { playbackRate = rate > 0 ? rate : 1; }

    private PcmBuffer pcmFor(Beatmap bm) {
        if (bm.audio != null) return bm.audio;
        return songCache.computeIfAbsent(bm.id == null ? bm.title : bm.id, k -> Synth.renderSong(bm));
    }

    /** Pre-renders a built-in song so starting it is instant. */
    public PcmBuffer prepare(Beatmap bm) { return pcmFor(bm); }

    /**
     * Starts the song's audio. songTime() starts at (resumeAt - leadIn) and counts up to
     * resumeAt exactly when sound begins.
     */
    public void scheduleSong(Beatmap bm, double leadInSeconds, double resumeAt) {
        init();
        stopPreview(0);
        double rate = playbackRate;
        double lead = resumeAt > 0 ? leadInSeconds : Math.max(MIN_PREROLL_SECONDS, leadInSeconds);
        PcmBuffer pcm = pcmFor(bm);
        currentPcm = pcm;
        startSong(pcm, resumeAt, lead, rate, false);
        pauseRaw = 0;
        paused = false;
    }

    private void startSong(PcmBuffer pcm, double resumeAt, double leadSeconds, double rate, boolean hold) {
        engine.postAndWait(() -> {
            if (songTrack != null) engine.removeTrack(songTrack);
            long start = engine.frameNow() + Math.round(leadSeconds / rate * AudioEngine.RATE);
            AudioEngine.Track t = engine.newTrack(pcm, AudioEngine.Bus.MUSIC);
            t.rate = rate;
            t.pos = Math.max(0, resumeAt) * AudioEngine.RATE;
            t.startFrame = start;
            songTrack = t;
            engine.addTrack(t);
            clock = new SongClock(start, resumeAt, rate, hold);
        });
    }

    public void stopSong() {
        engine.postAndWait(() -> {
            if (songTrack != null) engine.removeTrack(songTrack);
            songTrack = null;
        });
        paused = true;
        playbackRate = 1; // never leak a sped-up rate into the next song
    }

    /** Freezes songTime() at an arbitrary time with nothing playing (Practice rewind). */
    public void freezeAt(double time) {
        engine.postAndWait(() -> {
            if (songTrack != null) engine.removeTrack(songTrack);
            songTrack = null;
        });
        pauseRaw = time + settings.hitOffsetMs / 1000.0;
        paused = true;
    }

    public void pause() { pause(System.nanoTime()); }

    /** Pauses at the song position the clock reads for the given nanoTime. */
    public void pause(long nano) {
        if (paused) return;
        pauseRaw = rawSongPosition(engine.outSecondsAtNano(nano));
        paused = true;
        engine.postAndWait(() -> {
            if (songTrack != null) engine.removeTrack(songTrack);
            songTrack = null;
        });
    }

    public void resumeSong() {
        if (!paused || currentPcm == null) { paused = false; return; }
        double from = pauseRaw;
        startSong(currentPcm, from, 0, playbackRate, true);
        paused = false;
    }

    // ------------------------------------------------------------------ SFX
    private void sfx(PcmBuffer b) { if (b != null && engine.isStarted()) engine.playOneShot(b, AudioEngine.Bus.SFX, Long.MIN_VALUE); }

    public void playHitSfx(Judgement j) { sfx(hitSfx[(j == Judgement.MISS ? Judgement.GOOD : j).ordinal()]); }
    public void playMissSfx() { sfx(missSfx); }
    public void playMenuSfx() { sfx(menuSfx); }
    public void playComboMilestoneSfx() { sfx(comboSfx); }
    public void playComboMilestoneBigSfx() { sfx(comboBigSfx); }
    public void playCountdownBeep(boolean go) { sfx(go ? beepGoSfx : beepSfx); }

    // ------------------------------------------------------------------ calibration metronome
    /** Schedules a tick at an exact audio-clock time (seconds on the output timeline). */
    public void scheduleMetronomeTick(double whenOutSeconds) {
        long frame = Math.round(whenOutSeconds * AudioEngine.RATE);
        engine.playOneShot(tickSfx, AudioEngine.Bus.MASTER, frame);
    }

    // ------------------------------------------------------------------ previews
    public void startPreview(PcmBuffer pcm, double previewStart) {
        init();
        stopPreview(PREVIEW_FADE_OUT);
        double dur = pcm.duration();
        double start = Math.min(Math.max(previewStart, 0), Math.max(0, dur - 0.05));
        synchronized (previewLock) {
            previewPcm = pcm;
            previewPaused = false;
            previewPausedPos = 0;
        }
        launchPreview(pcm, start, true);
    }

    private void launchPreview(PcmBuffer pcm, double fromSeconds, boolean fadeIn) {
        engine.postAndWait(() -> {
            AudioEngine.Track t = engine.newTrack(pcm, AudioEngine.Bus.MUSIC);
            t.pos = fromSeconds * AudioEngine.RATE;
            if (fadeIn) { t.gain = 0f; engine.fadeTo(t, 1f, PREVIEW_FADE_IN, false); }
            Runnable ended = () -> {
                boolean fire;
                synchronized (previewLock) {
                    fire = preview == t && !previewPaused;
                    if (fire) { preview = null; previewPcm = null; }
                }
                Runnable cb = onPreviewEnded;
                if (fire && cb != null) cb.run();
            };
            t.onEnded = ended;
            synchronized (previewLock) { preview = t; }
            engine.addTrack(t);
        });
    }

    public double previewPosition() {
        synchronized (previewLock) {
            if (preview == null && previewPcm == null) return -1;
            if (previewPaused) return previewPausedPos;
            return preview == null ? -1 : preview.positionSeconds();
        }
    }

    public boolean isPreviewPlaying() { synchronized (previewLock) { return preview != null && !previewPaused; } }
    public boolean isPreviewPaused() { synchronized (previewLock) { return previewPcm != null && previewPaused; } }
    public boolean hasPreview() { synchronized (previewLock) { return previewPcm != null; } }

    public void pausePreview() {
        AudioEngine.Track t;
        synchronized (previewLock) {
            if (preview == null || previewPaused) return;
            previewPausedPos = preview.positionSeconds();
            previewPaused = true;
            t = preview;
            preview = null;
        }
        engine.post(() -> engine.removeTrack(t));
    }

    public void resumePreview() {
        PcmBuffer pcm;
        double at;
        synchronized (previewLock) {
            if (!previewPaused || previewPcm == null) return;
            pcm = previewPcm;
            at = previewPausedPos;
            previewPaused = false;
        }
        if (at >= pcm.duration() - 0.02) {
            synchronized (previewLock) { previewPcm = null; }
            Runnable cb = onPreviewEnded;
            if (cb != null) cb.run();
            return;
        }
        launchPreview(pcm, at, false);
    }

    /** Fades the preview out (0 = immediate) and tears it down. */
    public void stopPreview(double fadeSeconds) {
        AudioEngine.Track t;
        synchronized (previewLock) {
            t = preview;
            preview = null;
            previewPcm = null;
            previewPaused = false;
        }
        if (t == null) return;
        engine.post(() -> {
            t.onEnded = null;
            if (fadeSeconds <= 0) engine.removeTrack(t);
            else engine.fadeTo(t, 0f, fadeSeconds, true);
        });
    }

    public void stopPreview() { stopPreview(PREVIEW_FADE_OUT); }

    // ------------------------------------------------------------------ ambient menu theme
    public void startMenuTheme(PcmBuffer theme) {
        if (theme == null) return;
        init();
        engine.postAndWait(() -> {
            if (menuTheme != null) return;
            AudioEngine.Track t = engine.newTrack(theme, AudioEngine.Bus.MUSIC);
            t.loop = true;
            t.gain = 0f;
            engine.fadeTo(t, 1f, MENU_THEME_FADE, false);
            menuTheme = t;
            engine.addTrack(t);
        });
    }

    public void stopMenuTheme(double fadeSeconds) {
        if (!engine.isStarted()) return;
        engine.post(() -> {
            if (menuTheme == null) return;
            AudioEngine.Track t = menuTheme;
            menuTheme = null;
            engine.fadeTo(t, 0f, fadeSeconds, true);
        });
    }

    public void stopMenuTheme() { stopMenuTheme(MENU_THEME_FADE); }
}
