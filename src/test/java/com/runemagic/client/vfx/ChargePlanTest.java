package com.runemagic.client.vfx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A charge keeps growing until it is ready, then locks. */
class ChargePlanTest {

    @Test
    void tiersFollowTheServersPower() {
        assertEquals(ChargePlan.SMALL, ChargePlan.tier(0.1f, false));
        assertEquals(ChargePlan.MEDIUM, ChargePlan.tier(0.25f, false));
        assertEquals(ChargePlan.LARGE, ChargePlan.tier(0.45f, false));
        assertEquals(ChargePlan.MASSIVE, ChargePlan.tier(0.6f, true));
    }

    @Test
    void nothingLevelsOffBeforeReady() {
        for (int i = 1; i <= 100; i++) {
            double a = (i - 1) / 100.0, b = i / 100.0;
            assertTrue(ChargePlan.grow(b) > ChargePlan.grow(a));
            assertTrue(ChargePlan.pitch(b) > ChargePlan.pitch(a));
            assertTrue(ChargePlan.interval(b) <= ChargePlan.interval(a));
            for (int tier = 0; tier < 4; tier++) {
                assertTrue(ChargePlan.rate(tier, b, false) > ChargePlan.rate(tier, a, false));
                assertTrue(ChargePlan.tremble(tier, b, false) >= ChargePlan.tremble(tier, a, false));
            }
        }
    }

    @Test
    void circlesSpinUp() {
        double last = 0;
        for (int i = 1; i <= 80; i++) {
            double step = ChargePlan.turned(i / 80.0, 80, 4, 26) - ChargePlan.turned((i - 1) / 80.0, 80, 4, 26);
            assertTrue(step > last);
            assertTrue(step >= 4 && step <= 26);
            last = step;
        }
    }

    @Test
    void circlesLockOnAMarkAndStayThere() {
        for (double angle : new double[]{0, 13, 44.9, 45, 317}) {
            assertEquals(angle, ChargePlan.locked(angle, 0), 1e-6);
            double end = ChargePlan.locked(angle, ChargePlan.LOCK);
            assertEquals(0, Math.IEEEremainder(end, 45), 1e-6);
            assertTrue(end > angle);
            assertEquals(end, ChargePlan.locked(angle, 500), 1e-9);
        }
        assertTrue(ChargePlan.jolt(0) > 1.2);
        assertEquals(1, ChargePlan.jolt(100), 1e-9);
    }

    @Test
    void particlesAliveStayWithinTheSpellsBudget() {
        int[] budget = {FxMath.BUDGET[0], FxMath.BUDGET[1], FxMath.BUDGET[1], FxMath.BUDGET[2]};
        for (int tier = 0; tier < 4; tier++) {
            assertTrue(ChargePlan.rate(tier, 1, false) * ChargePlan.MOTE_LIFE <= budget[tier]);
            assertTrue(ChargePlan.rate(tier, 1, true) < ChargePlan.rate(tier, 1, false));
        }
    }

    @Test
    void circlesNeverCoverTheAim() {
        for (double off = 0.1; off < 2; off += 0.1) assertTrue(ChargePlan.clear(5, off) * 1.25 <= off + 1e-9);
        assertEquals(0.2, ChargePlan.clear(0.2, 1), 1e-9);
    }
}
