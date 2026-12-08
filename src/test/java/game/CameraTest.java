package game;

import org.junit.Test;
import static org.junit.Assert.*;

public class CameraTest {
    @Test public void perspectiveShrinksTowardTheVanishingPoint() {
        Camera c = new Camera();
        c.resize(1280, 720);
        Camera.Projection near = c.project(1, 0), far = c.project(1, 1);
        assertTrue(far.y < near.y);
        assertTrue(far.scale < near.scale);
        assertEquals(1.0, near.scale, 1e-9);
        assertEquals(c.minScale, far.scale, 1e-9);
    }

    @Test public void lanesAreOrderedAndSymmetric() {
        Camera c = new Camera();
        c.resize(1280, 720);
        double prev = -1;
        for (int i = 0; i < 4; i++) {
            Camera.Edges e = c.laneEdges(i, 0);
            assertTrue(e.left >= prev - 1e-9);
            assertTrue(e.right > e.left);
            prev = e.right;
        }
        assertEquals(c.centerX - c.laneEdges(0, 0).left, c.laneEdges(3, 0).right - c.centerX, 1e-6);
    }

    @Test public void screenXMapsBackToLane() {
        Camera c = new Camera();
        c.resize(1280, 720);
        for (int i = 0; i < 4; i++) {
            Camera.Edges e = c.laneEdges(i, 0);
            assertEquals(i, c.laneAtScreenX((e.left + e.right) / 2));
        }
    }
}
