package input;

import models.Settings;

import java.awt.Component;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;

/**
 * Keyboard/mouse input (port of InputManager.js). Every event is stamped on the System.nanoTime()
 * timeline at the moment the key was physically pressed (OS event time, see {@link #stamp}), and
 * that stamp - not the time the EDT or some later frame happens to process it - is what the Game
 * converts to song time.
 */
public final class InputManager {
    /** (lane, isDown, nanoTime) */
    public interface LaneSink { void lane(int lane, boolean down, long nano); }

    private final Settings settings;
    private final boolean[] down = new boolean[4];       // key auto-repeat filter
    private volatile LaneSink laneSink;
    private volatile Runnable onEscape;
    private volatile Runnable onToggleFps;
    private volatile Runnable onToggleFullscreen;
    private volatile LongConsumer calibrationTap;        // receives the nano stamp
    private volatile RemapRequest remap;
    private volatile boolean enabled = true;

    private record RemapRequest(int lane, IntConsumer onDone) {}

    public InputManager(Settings settings) { this.settings = settings; }

    public void setLaneSink(LaneSink s) { laneSink = s; }
    public void setOnEscape(Runnable r) { onEscape = r; }
    public void setOnToggleFps(Runnable r) { onToggleFps = r; }
    public void setOnToggleFullscreen(Runnable r) { onToggleFullscreen = r; }

    /** While false the manager ignores everything (e.g. a text field has focus elsewhere). */
    public void setEnabled(boolean on) { enabled = on; }

    /** Next pressed key becomes the binding for this lane; onDone gets the key code, or -1 if cancelled. */
    public void beginRemap(int lane, IntConsumer onDone) { remap = new RemapRequest(lane, onDone); }
    public void cancelRemap() { RemapRequest r = remap; remap = null; if (r != null) r.onDone.accept(-1); }
    public boolean isRemapping() { return remap != null; }

    public void beginCalibrationCapture(LongConsumer onTap) { calibrationTap = onTap; }
    public void endCalibrationCapture() { calibrationTap = null; }

    /** Releases all held-key state, e.g. when focus is lost, so no key stays stuck "down". */
    public void releaseAll() {
        LaneSink s = laneSink;
        long now = System.nanoTime();
        for (int i = 0; i < down.length; i++) {
            if (down[i]) { down[i] = false; if (s != null) s.lane(i, false, now); }
        }
    }

    /**
     * Installs ONE application-wide key dispatcher (replaces per-component key listeners, so
     * lane keys, Escape, key remapping and calibration taps work wherever focus happens to be).
     * Keys typed into a text field (the song search box) are left alone, except Escape.
     */
    public void installGlobalKeyDispatch() {
        java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED && e.getID() != KeyEvent.KEY_RELEASED) return false;
            boolean typing = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner()
                    instanceof javax.swing.text.JTextComponent;
            if (typing && e.getKeyCode() != KeyEvent.VK_ESCAPE && e.getKeyCode() != KeyEvent.VK_F11 && e.getKeyCode() != KeyEvent.VK_F3) return false;
            if (typing && remap == null) {
                // Escape inside the search box: let the app handle it like anywhere else
            }
            handleKey(e, e.getID() == KeyEvent.KEY_PRESSED, stamp(e));
            return e.isConsumed();
        });
    }

    /** Mouse/tap input on the gameplay surface: pressing in a lane acts like that lane's key. */
    public void attachMouse(Component c, java.util.function.DoubleToIntFunction laneAtScreenX) {
        c.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusLost(java.awt.event.FocusEvent e) { releaseAll(); }
        });
        MouseAdapter m = new MouseAdapter() {
            private int heldLane = -1;
            @Override public void mousePressed(MouseEvent e) {
                if (!enabled || e.getButton() != MouseEvent.BUTTON1) return;
                long nano = stamp(e);
                LongConsumer cal = calibrationTap;
                if (cal != null) { cal.accept(nano); return; }
                heldLane = laneAtScreenX.applyAsInt(e.getX());
                LaneSink s = laneSink;
                if (s != null && heldLane >= 0) s.lane(heldLane, true, nano);
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (heldLane < 0) return;
                LaneSink s = laneSink;
                int lane = heldLane;
                heldLane = -1;
                if (s != null) s.lane(lane, false, stamp(e));
            }
        };
        c.addMouseListener(m);
    }

    /**
     * Converts an AWT event's OS timestamp into the System.nanoTime() timeline. AWT delivers input
     * on the EDT, so a busy EDT delays *delivery* but not the event's `getWhen()`; subtracting the
     * event's age keeps the stamp at the real moment of the key press instead of the moment the EDT
     * got round to it. Falls back to arrival time if the timestamp looks unusable.
     */
    public static long stamp(java.awt.event.InputEvent e) {
        long nowNano = System.nanoTime();
        long ageMs = System.currentTimeMillis() - e.getWhen();
        if (ageMs < 0 || ageMs > 250) ageMs = 0;
        return nowNano - ageMs * 1_000_000L;
    }

    /** Package-visible for tests: feeds a key event as the listener would. */
    public void handleKey(KeyEvent e, boolean pressed, long nano) {
        if (!enabled) return;
        int code = e.getKeyCode();
        if (!pressed) calHeld.remove(code);

        if (pressed) {
            RemapRequest r = remap;
            if (r != null) {
                e.consume();
                remap = null;
                if (code == KeyEvent.VK_ESCAPE) { r.onDone.accept(-1); return; }
                settings.setKey(r.lane, code);
                r.onDone.accept(code);
                return;
            }
            if (code == KeyEvent.VK_F11) {
                Runnable f = onToggleFullscreen;
                if (f != null && !isRepeat(code)) f.run();
                e.consume();
                return;
            }
            if (code == KeyEvent.VK_F3) {
                Runnable f = onToggleFps;
                if (f != null && !isRepeat(code)) f.run();
                return;
            }
            if (code == KeyEvent.VK_ESCAPE) {
                Runnable esc = onEscape;
                if (esc != null) esc.run();
                return;
            }
            LongConsumer cal = calibrationTap;
            if (cal != null) {
                if (code == KeyEvent.VK_SPACE || settings.laneForKey(code) >= 0) {
                    if (!isRepeat(code)) cal.accept(nano);
                    e.consume();
                }
                return;
            }
        }

        int lane = settings.laneForKey(code);
        if (lane < 0) return;
        e.consume();
        LaneSink s = laneSink;
        if (pressed) {
            if (down[lane]) return; // OS auto-repeat
            down[lane] = true;
            if (s != null) s.lane(lane, true, nano);
        } else {
            if (!down[lane]) return;
            down[lane] = false;
            if (s != null) s.lane(lane, false, nano);
        }
    }

    private final java.util.Set<Integer> calHeld = new java.util.HashSet<>();

    private boolean isRepeat(int code) {
        return !calHeld.add(code);
    }

    /** Human-readable key name for the HUD and settings screen. */
    public static String keyLabel(int keyCode) {
        if (keyCode <= 0) return "?";
        if (keyCode >= KeyEvent.VK_A && keyCode <= KeyEvent.VK_Z) return String.valueOf((char) keyCode);
        if (keyCode >= KeyEvent.VK_0 && keyCode <= KeyEvent.VK_9) return String.valueOf((char) keyCode);
        return switch (keyCode) {
            case KeyEvent.VK_SPACE -> "Space";
            case KeyEvent.VK_SEMICOLON -> ";";
            case KeyEvent.VK_COMMA -> ",";
            case KeyEvent.VK_PERIOD -> ".";
            case KeyEvent.VK_SLASH -> "/";
            case KeyEvent.VK_QUOTE -> "'";
            default -> KeyEvent.getKeyText(keyCode);
        };
    }
}
