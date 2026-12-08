package models;

import java.awt.event.KeyEvent;
import java.util.Arrays;

/**
 * All player-configurable options (port of Settings.js). Plain data so Gson can
 * (de)serialize it; StorageManager wires {@link #onChange} to a debounced disk write.
 */
public class Settings {
    public static final int[] DEFAULT_KEYS = {KeyEvent.VK_D, KeyEvent.VK_F, KeyEvent.VK_J, KeyEvent.VK_K};

    public double masterVolume = 0.8;
    public double sfxVolume = 0.9;
    public double musicVolume = 0.8;
    /** Same range as the original's #setting-note-speed slider (min 0.6, max 10, step 0.05). */
    public static final double MIN_NOTE_SPEED = 0.6, MAX_NOTE_SPEED = 10, NOTE_SPEED_STEP = 0.05;
    public double noteSpeed = 1.0;      // multiplier -> highway travel speed
    public int hitOffsetMs = 0;         // positive = notes judged later relative to audio
    public int[] keys = DEFAULT_KEYS.clone();   // AWT key codes, one per lane
    public boolean colorblindMode = false;
    public boolean largeUI = false;
    public boolean reducedMotion = false;
    public boolean screenShake = true;

    /** Invoked after every mutation so the owner can persist. Never serialized. */
    public transient Runnable onChange;

    private void changed() {
        Runnable r = onChange;
        if (r != null) r.run();
    }

    /** Repairs values that a hand-edited or corrupted file could leave invalid. */
    public Settings sanitize() {
        masterVolume = clamp(masterVolume, 0, 1);
        sfxVolume = clamp(sfxVolume, 0, 1);
        musicVolume = clamp(musicVolume, 0, 1);
        noteSpeed = clamp(noteSpeed, MIN_NOTE_SPEED, MAX_NOTE_SPEED);
        hitOffsetMs = (int) clamp(hitOffsetMs, -150, 150);
        if (keys == null || keys.length != 4 || Arrays.stream(keys).distinct().count() != 4
                || Arrays.stream(keys).anyMatch(k -> k <= 0)) {
            keys = DEFAULT_KEYS.clone();
        }
        return this;
    }

    private static double clamp(double v, double lo, double hi) {
        if (Double.isNaN(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    public void setMasterVolume(double v) { masterVolume = clamp(v, 0, 1); changed(); }
    public void setMusicVolume(double v) { musicVolume = clamp(v, 0, 1); changed(); }
    public void setSfxVolume(double v) { sfxVolume = clamp(v, 0, 1); changed(); }
    public void setNoteSpeed(double v) { noteSpeed = clamp(v, MIN_NOTE_SPEED, MAX_NOTE_SPEED); changed(); }
    public void setHitOffsetMs(int v) { hitOffsetMs = (int) clamp(v, -150, 150); changed(); }
    public void setColorblindMode(boolean v) { colorblindMode = v; changed(); }
    public void setLargeUI(boolean v) { largeUI = v; changed(); }
    public void setReducedMotion(boolean v) { reducedMotion = v; changed(); }
    public void setScreenShake(boolean v) { screenShake = v; changed(); }

    /**
     * Binds a key to a lane. If another lane already owns the key the two bindings are
     * swapped instead of creating a duplicate.
     */
    public void setKey(int lane, int keyCode) {
        for (int i = 0; i < keys.length; i++) {
            if (i != lane && keys[i] == keyCode) keys[i] = keys[lane];
        }
        keys[lane] = keyCode;
        changed();
    }

    public void resetKeys() {
        keys = DEFAULT_KEYS.clone();
        changed();
    }

    public int laneForKey(int keyCode) {
        for (int i = 0; i < keys.length; i++) if (keys[i] == keyCode) return i;
        return -1;
    }
}
