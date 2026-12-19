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
    void aRepeatedCrackNeverShrinksToAStub() {
        FxPools pool = new FxPools(0);
        assertEquals(9, pool.chipStrips(9));
        assertTrue(pool.takeDecal(9));
        assertEquals(0, pool.chipStrips(9), "the first crack stays");

        FxPools nearlySpent = new FxPools(0);
        assertTrue(nearlySpent.takeDecal(9));
        assertEquals(3, nearlySpent.chipStrips(9), "a cast's first crack always shows");
    }

    @Test
    void everyLegOfARicochetKeepsItsWires() {
        for (double length : new double[]{0.5, 6, 12, 25, 80}) {
            FxPools pool = new FxPools(0);
            for (int leg = 0; leg < 5; leg++) {
                int steps = FxMath.windingSteps(length, pool.ribbonRoom());
                assertTrue(steps >= 3, "leg " + leg + " of " + length);
                assertTrue(pool.takeRibbon(steps) && pool.takeRibbon(steps));
            }
        }
        assertEquals(0, FxMath.windingSteps(12, 5));
    }
}
