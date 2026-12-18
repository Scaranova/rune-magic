package com.runemagic;

import com.runemagic.client.vfx.FxMath;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.*;

/** The VFX maths of docs/VFX.md sections 3, 6, 9 and 12 (the Vec3 parts and the packets are in FxGameTests). */
class FxMathTest {

    @Test
    void curvesStartAndEndWhereTheDocSays() {
        assertEquals(0, FxMath.burst(0), 1e-9);
        assertEquals(1, FxMath.burst(1), 1e-9);
        assertEquals(0, FxMath.collapse(0), 1e-9);
        assertEquals(1, FxMath.collapse(1), 1e-9);
        assertEquals(1, FxMath.pop(1), 1e-9);
        assertTrue(FxMath.pop(0.7) > 1, "pop overshoots before settling");
        assertEquals(1, FxMath.fade(0.29), 1e-9);
        assertEquals(0, FxMath.fade(1), 1e-9);
        assertEquals(0.6, FxMath.grow(0, 1.4), 1e-9);
        assertEquals(1, FxMath.grow(0.2, 1.4), 1e-9);
        assertEquals(1.4, FxMath.grow(1, 1.4), 1e-9);
        for (int t = 0; t < 100; t++) {
            double f = FxMath.flicker(7, t);
            assertTrue(f >= 0.85 && f <= 1.0);
        }
    }

    @Test
    void coneParticlesReachTheRangeInEightTicks() {
        for (double range : new double[]{2, 6, 12}) {
            double speed = FxMath.coneSpeed(range);
            assertEquals(range, FxMath.coneTravel(speed, FxMath.CONE_TICKS), 1e-9);
        }
    }

    @Test
    void budgetsFollowScaleAndDepth() {
        assertEquals(100, FxMath.take(new int[]{100}, 0, 0));
        assertEquals(320, FxMath.take(new int[]{320}, 1, 0));
        assertEquals(400, FxMath.take(new int[]{800}, 2, 1), "a triggered stage gets half its parent's cap");
        // FxClient's path: five massive effects of one cast share 800 in all, then get nothing
        int[] left = {FxMath.BUDGET[2]};
        int total = 0;
        for (int i = 0; i < 5; i++) total += FxMath.take(left, 2, 0);
        assertEquals(800, total, "the cast budget is a hard cap");
        assertEquals(0, FxMath.take(left, 2, 0), "no floor once spent");
        assertEquals(0, left[0]);
        int[] fit = FxMath.fit(100, 1, 120, 40, 40);
        assertTrue(fit[0] + fit[1] + fit[2] <= 100);
        assertEquals(3, fit[0] / Math.max(1, fit[1]), "ratios kept");
        assertArrayEquals(new int[]{10, 5}, FxMath.fit(100, 1, 10, 5), "under budget: unchanged");
    }

    @Test
    void stacksGrowSizeAndCountByTheDocExponents() {
        assertEquals(Math.pow(4, 0.375), FxMath.stackSize(4), 1e-9);
        assertEquals(Math.pow(4, 0.75), FxMath.stackCount(4), 1e-9);
        assertEquals(FxMath.stackCount(4), FxMath.stackSize(4) * FxMath.stackSize(4), 1e-9);
    }

    @Test
    void lodAndGlyphSpeedAndPitch() {
        assertEquals(1, FxMath.lod(10));
        assertEquals(0.5, FxMath.lod(30));
        assertEquals(0.25, FxMath.lod(60));
        assertEquals(0, FxMath.lod(100));
        assertEquals(192, FxMath.glyphDegPerSecond(32), 1e-9);
        assertEquals(384, FxMath.glyphDegPerSecond(64), 1e-9);
        assertEquals(768, FxMath.glyphDegPerSecond(256), 1e-9);
        assertEquals(1, FxMath.pitch(32, true), 1e-9);
        assertEquals(0.9, FxMath.pitch(32, false), 1e-9);
        assertEquals(1.4, FxMath.pitch(10000, true), 1e-9);
        assertEquals(0.7, FxMath.pitch(1, true), 1e-9);
    }

    @Test
    void arcJitterFollowsRuneSpeed() {
        assertEquals(0.15, FxMath.arcJitter(8), 1e-9);
        assertEquals(0.08, FxMath.arcJitter(256), 1e-9);
    }

    @Test
    void eachBarrageShellOwnsItsBurst() {
        for (int shell = 0; shell < 10; shell++) {
            int[] left = {FxMath.SHELL_BUDGET};
            assertEquals(240, FxMath.takeShell(left, true), "a late shell gets as much as the first");
            assertEquals(120, FxMath.takeShell(left, false), "its echo gets the rest");
            assertEquals(0, FxMath.takeShell(left, false));
        }
    }
}
