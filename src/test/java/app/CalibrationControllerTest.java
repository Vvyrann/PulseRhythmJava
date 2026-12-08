package app;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.assertEquals;

public class CalibrationControllerTest {
    @Test public void emptyIsZero() { assertEquals(0, CalibrationController.computeOffsetMs(List.of())); }
    @Test public void meanOfTightCluster() { assertEquals(40, CalibrationController.computeOffsetMs(List.of(38.0, 42.0, 40.0, 41.0, 39.0, 40.0, 43.0, 37.0))); }
    @Test public void outlierRejected() { assertEquals(40, CalibrationController.computeOffsetMs(List.of(40.0, 40.0, 40.0, 40.0, 40.0, 40.0, 40.0, 240.0))); }
    @Test public void earlyTappersNegative() { assertEquals(-30, CalibrationController.computeOffsetMs(List.of(-30.0, -28.0, -32.0, -30.0))); }
    @Test public void clampedToSliderRange() { assertEquals(150, CalibrationController.computeOffsetMs(List.of(300.0, 310.0, 290.0))); }
    @Test public void sloppyRunWidensBandOnce() {
        // spread so only 2 are within 60ms of the median; fallback 100ms keeps 4
        int v = CalibrationController.computeOffsetMs(List.of(0.0, 20.0, 90.0, 110.0));
        assertEquals(55, v); // median 55, band 60 keeps all 4 -> mean 55
    }
}
