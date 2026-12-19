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
    void everyLegOfARicochetKeepsItsWires() {
        for (double length : new double[]{0.5, 6, 12, 25, 80}) {
            FxPools pool = new FxPools(0);
            for (int leg = 0; leg < 3; leg++) {
                int steps = FxMath.windingSteps(length, pool.ribbonRoom());
                assertTrue(steps >= 4, "leg " + leg + " of " + length);
                assertTrue(pool.takeRibbon(steps) && pool.takeRibbon(steps));
            }
        }
        assertEquals(0, FxMath.windingSteps(12, 7));
    }
}
