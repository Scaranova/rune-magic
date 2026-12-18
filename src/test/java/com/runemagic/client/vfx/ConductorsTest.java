package com.runemagic.client.vfx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConductorsTest {
    @Test
    void windingFitsBothTerminalsAndNarrowsOnShortBounces() {
        for (double length : new double[]{0.5, 6, 12, 25, 80}) {
            assertEquals(0, FxMath.windingRadius(length, 0));
            assertEquals(0, FxMath.windingRadius(length, 1));
            assertTrue(FxMath.windingRadius(length, 0.25) < FxMath.windingRadius(length, 0.5));
            assertTrue(FxMath.windingRadius(length, 0.5) <= 0.38);
        }
        assertTrue(FxMath.windingRadius(0.5, 0.5) < 0.1);
    }

    @Test
    void bothWiresFitTheSmallPoolAtAnyRange() {
        for (double length : new double[]{0.5, 6, 12, 25, 80}) {
            int steps = FxMath.windingSteps(length);
            assertTrue(steps >= 6);
            assertTrue(new FxPools(0).takeRibbon(steps * 2 + 8));
        }
    }
}
