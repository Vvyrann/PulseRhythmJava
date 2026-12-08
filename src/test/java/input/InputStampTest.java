package input;

import org.junit.Test;

import java.awt.Component;
import java.awt.event.KeyEvent;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class InputStampTest {
    private static KeyEvent ev(long when) {
        return new KeyEvent(new javax.swing.JPanel(), KeyEvent.KEY_PRESSED, when, 0, KeyEvent.VK_D, 'd');
    }

    @Test public void stampSubtractsDeliveryDelay() {
        long when = System.currentTimeMillis() - 40;
        long before = System.nanoTime();
        long stamp = InputManager.stamp(ev(when));
        long after = System.nanoTime();
        // stamp is ~40 ms in the past relative to "now" (allow 1 ms of ms-rounding slack each way)
        assertTrue(before - stamp >= 38_000_000L && after - stamp <= 45_000_000L);
    }

    @Test public void unusableTimestampsFallBackToArrivalTime() {
        long before = System.nanoTime();
        long future = InputManager.stamp(ev(System.currentTimeMillis() + 5_000));
        long ancient = InputManager.stamp(ev(0));
        long after = System.nanoTime();
        assertTrue(future >= before && future <= after);
        assertTrue(ancient >= before && ancient <= after);
    }
}
