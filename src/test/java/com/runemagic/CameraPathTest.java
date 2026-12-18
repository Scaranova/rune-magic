package com.runemagic;

import com.runemagic.client.cinematic.CameraPath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CameraPathTest {

    @Test
    void startsAndEndsInThePlayersView() {
        assertEquals(0, CameraPath.weight(0), 1e-9);
        assertEquals(1, CameraPath.weight(0.5), 1e-9);
        assertEquals(0, CameraPath.weight(1), 1e-9);
    }

    @Test
    void weightAndOffsetAreContinuous() {
        for (int i = 0; i < 1000; i++) {
            double a = i / 1000.0, b = (i + 1) / 1000.0;
            assertEquals(CameraPath.weight(a), CameraPath.weight(b), 0.02);
            double[] p = CameraPath.offset(a, 37), q = CameraPath.offset(b, 37);
            for (int k = 0; k < 3; k++) assertEquals(p[k], q[k], 0.05);
        }
    }

    @Test
    void durationStaysBetweenTwoAndFourSeconds() {
        for (int n = 0; n <= 16; n++) {
            int d = CameraPath.durationTicks(n);
            assertTrue(d >= 40 && d <= 80);
        }
    }

    @Test
    void startsBehindThePlayer() {
        double[] south = CameraPath.offset(0, 0); // yaw 0 faces +z
        assertEquals(0, south[0], 1e-9);
        assertTrue(south[2] < 0);
    }

    @Test
    void anglesTakeTheShortWay() {
        assertEquals(180, CameraPath.lerpDegrees(0.5, 170, -170), 1e-9);
        assertEquals(-180, CameraPath.lerpDegrees(0.5, -170, 170), 1e-9);
    }

    @Test
    void releaseReturnsToZero() {
        assertEquals(1, CameraPath.release(0, 8), 1e-9);
        assertEquals(0, CameraPath.release(8, 8), 1e-9);
    }

    @Test
    void focusIndexStaysInRange() {
        for (double t = 0; t <= 1; t += 0.01) {
            int i = CameraPath.focusIndex(t, 3);
            assertTrue(i >= 0 && i < 3);
        }
    }
}
