package com.runemagic;

import com.runemagic.client.post.ShakeModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The trauma model of the camera shake (docs/VFX-PASS2.md section 8). */
class ShakeModelTest {

    static double size(double[] o) {
        return Math.max(Math.abs(o[0]), Math.max(Math.abs(o[1]), Math.abs(o[2])));
    }

    @Test
    void stillUntilSomethingHappensAndStillAgainAfter() {
        ShakeModel m = new ShakeModel();
        assertEquals(0, size(m.offset(0.5)), 1e-12);
        m.rumble(0.8);
        double peak = 0;
        for (int t = 0; t < 10; t++) {
            peak = Math.max(peak, size(m.offset(0.5)));
            m.tick();
        }
        assertTrue(peak > 0.2, "a heavy hit is felt: " + peak);
        for (int t = 0; t < 40; t++) m.tick();
        assertEquals(0, size(m.offset(0)), 1e-12);
    }

    @Test
    void eventsAccumulateUpToOneAndDecay() {
        ShakeModel m = new ShakeModel();
        m.rumble(0.25);
        m.rumble(0.25);
        assertEquals(0.5, m.trauma(), 1e-9);
        for (int i = 0; i < 9; i++) m.rumble(0.5);
        assertEquals(1, m.trauma(), 1e-9);
        ShakeModel small = new ShakeModel(), big = new ShakeModel();
        small.rumble(0.25);
        big.rumble(0.5);
        for (int i = 0; i < 4; i++) {
            small.tick();
            big.tick();
        }
        assertEquals(0.25 - 1.5 * 4 / 20, small.trauma(), 0.06);
        assertEquals(0.5 - 0.8 * 4 / 20, big.trauma(), 1e-9, "a massive hit settles more slowly");
    }

    @Test
    void neverPastTheLimits() {
        ShakeModel m = new ShakeModel();
        for (int t = 0; t < 2000; t++) {
            if (t % 7 == 0) m.rumble(1);
            if (t % 11 == 0) m.kick(9);
            m.tremble(1);
            m.handheld(true);
            m.sway(60);
            double[] o = m.offset((t % 4) / 4.0);
            assertTrue(Math.abs(o[0]) <= 2.5 && Math.abs(o[1]) <= 2.5 && Math.abs(o[2]) <= 3);
            m.tick();
        }
    }

    @Test
    void theChargeNeverSpoilsTheAim() {
        ShakeModel m = new ShakeModel();
        double most = 0;
        for (int t = 0; t < 400; t++) {
            m.tremble(0.35);
            m.tick();
            for (double p = 0; p < 1; p += 0.1) most = Math.max(most, size(m.offset(p)));
        }
        assertTrue(most <= 0.2 + 1e-9 && most > 0.05, "" + most);
    }

    /** No jump between frames or across ticks, whatever the frame rate. */
    @Test
    void theMotionIsContinuous() {
        ShakeModel m = new ShakeModel();
        m.rumble(1);
        double[] last = m.offset(0);
        for (int t = 0; t < 60; t++) {
            for (int f = 0; f < 20; f++) {
                double[] o = m.offset(f / 20.0);
                for (int k = 0; k < 3; k++) assertEquals(last[k], o[k], 0.12, "tick " + t + " frame " + f);
                last = o;
            }
            m.tick();
        }
    }

    @Test
    void aKickLiftsTheViewAndComesBack() {
        ShakeModel m = new ShakeModel();
        m.kick(1.5);
        m.tick();
        assertTrue(m.offset(0.5)[1] < -0.6, "up is a negative pitch");
        for (int i = 0; i < 20; i++) m.tick();
        assertEquals(0, size(m.offset(0)), 1e-12);
    }

    @Test
    void aPunchJumpsInAndComesToRest() {
        ShakeModel m = new ShakeModel();
        m.punchIn(9);
        double most = 0;
        for (double t = 0; t < 1; t += 0.05) most = Math.max(most, m.punch(t * 3));
        assertTrue(most > ShakeModel.MAX_PUNCH * 0.5 && most <= ShakeModel.MAX_PUNCH, "in at once, within the limit: " + most);
        m.punchIn(0.01);
        assertTrue(m.punch(1.5) > 0.04, "a weaker one does not cut it short");
        for (int i = 0; i < 20; i++) m.tick();
        assertEquals(0, m.punch(0), 1e-12);
    }

    @Test
    void distanceDampsIt() {
        assertEquals(1, ShakeModel.falloff(0, 32), 1e-9);
        assertEquals(0.25, ShakeModel.falloff(16, 32), 1e-9);
        assertEquals(0, ShakeModel.falloff(32, 32), 1e-9);
        assertEquals(0, ShakeModel.falloff(5, 0), 1e-9);
    }
}
