package com.runemagic.client.vfx;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pure parts of the pass-2 primitives. */
class PrimitivesTest {

    @AfterEach
    void reset() {
        VfxClock.reset();
    }

    @Test
    void closeFlashKeepsItsCoreAndRecoversWithCameraDistance() {
        assertEquals(1f, FxMath.flashGain(0, 0));
        assertEquals(0.08f, FxMath.flashGain(0, 3));
        assertEquals(1f, FxMath.flashGain(9, 2));
        assertEquals(1f, FxMath.flashGain(100, 2));
        assertEquals(FxMath.flashGain(1, 2), FxMath.flashGain(4, 4));
        float last = 0;
        for (int i = 0; i <= 160; i++) {
            float gain = FxMath.flashGain(i / 10f, 2);
            assertTrue(gain >= last && gain <= 1);
            last = gain;
        }
    }

    @Test
    void clockAtRealSpeedStepsEveryTickAndKeepsThePartial() {
        for (int i = 0; i < 5; i++) {
            assertTrue(VfxClock.tick());
            assertEquals(0.4f, VfxClock.partial(0.4f), 1e-6);
        }
    }

    @Test
    void slowBeatStepsAtItsRateThenReturnsToRealTime() {
        VfxClock.scale(0.3, 20);
        int steps = 0;
        float shown = 0;
        for (int i = 0; i < 20; i++) {
            boolean step = VfxClock.tick();
            if (step) steps++;
            // what is drawn never runs backwards: each step starts a new interval at or above 0
            float now = VfxClock.partial(0);
            if (!step) assertTrue(now >= shown);
            shown = VfxClock.partial(1);
        }
        assertEquals(6, steps);
        assertTrue(VfxClock.tick());
        assertEquals(0.4f, VfxClock.partial(0.4f), 1e-6);
    }

    @Test
    void hitStopFreezesAndIsCapped() {
        VfxClock.hitStop(100);
        for (int i = 0; i < VfxClock.MAX_STOP; i++) {
            assertFalse(VfxClock.tick());
            assertEquals(1f, VfxClock.partial(0.2f), 1e-6);
        }
        assertTrue(VfxClock.tick());
    }

    @Test
    void terrainTilesCoverTheSquareOnTheirOwnGround() {
        double[][] tiles = TileMath.tiles(0.5, 0.5, 1.5, (x, z) -> x < 0 ? 64 : 65, 100);
        assertEquals(9, tiles.length);
        double area = 0;
        for (double[] t : tiles) {
            area += (t[2] - t[0]) * (t[3] - t[1]);
            assertEquals(t[2] <= 0 ? 64 : 65, t[4], 1e-9);
        }
        assertEquals(9, area, 1e-9);
        // the cap keeps the middle, and ground that is missing is left out
        assertEquals(4, TileMath.tiles(0.5, 0.5, 8, (x, z) -> 0, 4).length);
        assertEquals(0, TileMath.tiles(0.5, 0.5, 2, (x, z) -> Double.NaN, 100).length);
    }

    @Test
    void meshesHaveTheirQuadsOnTheUnitShape() {
        float[] dome = MeshGeom.build(VfxMesh.Shape.DOME, 12, 4, 0);
        assertEquals(12 * 4 * MeshGeom.QUAD, dome.length);
        for (int i = 0; i < dome.length; i += MeshGeom.STRIDE) {
            assertEquals(1, Math.sqrt(dome[i] * dome[i] + dome[i + 1] * dome[i + 1] + dome[i + 2] * dome[i + 2]), 1e-5);
        }
        assertEquals(16 * MeshGeom.QUAD, MeshGeom.build(VfxMesh.Shape.CYLINDER, 16, 5, 0).length);
        assertEquals(16 * 6 * MeshGeom.QUAD, MeshGeom.build(VfxMesh.Shape.TORUS, 16, 6, 0.2).length);
    }

    @Test
    void poolsRefuseWhatTheyCannotCover() {
        FxPools small = new FxPools(0);
        assertTrue(small.takeRibbon(48));
        assertFalse(small.takeRibbon(1));
        assertFalse(small.takeMesh(1));
        assertTrue(new FxPools(3).takeMesh(1500));
    }

    @Test
    void particlesBounceAndOrbit() {
        VfxParticle p = new VfxParticle(0, 0.5, 0, 20).bounce(0, 0.5);
        p.vy = -1;
        p.tick();
        assertEquals(0, p.y, 1e-9);
        assertEquals(0.5, p.vy, 1e-9);
        VfxParticle o = new VfxParticle(0, 0, 0, 40).orbit(10, 5, 10, 2, 0.3, 0, 0.1);
        for (int i = 0; i < 10; i++) o.tick();
        assertEquals(2, Math.hypot(o.x - 10, o.z - 10), 1e-9);
        assertEquals(6, o.y, 1e-9);
    }

    @Test
    void sculptsAreWholeAndLitWithinRange() {
        float[] lit = new float[3];
        for (float[] q : new float[][]{com.runemagic.client.vfx.setpiece.Sculpts.axe(), com.runemagic.client.vfx.setpiece.Sculpts.dragon(),
                com.runemagic.client.vfx.setpiece.Sculpts.jaw()}) {
            assertEquals(0, q.length % (4 * SculptGeom.STRIDE));
            // drawn every frame: kept within what a frame can carry
            assertTrue(q.length / (4 * SculptGeom.STRIDE) < 16000);
            for (int i = 0; i < q.length; i += SculptGeom.STRIDE) {
                for (int k = 0; k < SculptGeom.STRIDE; k++) assertTrue(Float.isFinite(q[i + k]));
                assertEquals(1, Math.sqrt(q[i + 3] * q[i + 3] + q[i + 4] * q[i + 4] + q[i + 5] * q[i + 5]), 1e-4);
                SculptLight.shade(q, i, q[i + 3], q[i + 4], q[i + 5], q[i], q[i + 1], q[i + 2] + 20, 0xFF7A20, 1, 0xFFB060, 1, 0xFFC060, 0.5f, lit);
                for (float c : lit) assertTrue(c >= 0 && c <= 1);
            }
        }
    }
}
