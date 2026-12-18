package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shipped cast time curve. */
class CastTimeCurveTest {

    @Test
    void biggerSpellsNeverChargeFaster() throws IOException {
        RuneRegistry reg = RegistryJson.loadDataDirectory(M2EngineTest.DATA);
        CastTimeCurve curve = reg.rules().castTime();
        for (WandSpec w : reg.wands().values()) {
            double mult = w.traits().castTimeMult(), small = 0, massive = 0;
            for (int stress = 1; stress <= 900; stress++) {
                double s = curve.seconds(stress, false, mult), m = curve.seconds(stress, true, mult);
                assertTrue(s >= small && m >= massive && m >= s, w.id() + " at " + stress + ": " + s + ", massive " + m);
                assertTrue(m >= 2.5 && m <= 4, w.id() + " massive at " + stress + ": " + m);
                small = s;
                massive = m;
            }
        }
    }

    @Test
    void targetsAndWandSpeeds() throws IOException {
        RuneRegistry reg = RegistryJson.loadDataDirectory(M2EngineTest.DATA);
        CastTimeCurve curve = reg.rules().castTime();
        assertEquals(0.4, curve.seconds(50, false, 1), 1e-9);
        assertEquals(1.0, curve.seconds(128, false, 1), 1e-9);
        assertEquals(1.8, curve.seconds(200, false, 1), 1e-9);
        assertEquals(2.5, curve.seconds(200, true, 1), 1e-9);
        assertEquals(4.0, curve.seconds(640, true, 1), 1e-9);
        assertEquals(0, curve.seconds(0, false, 1));
        assertTrue(reg.wand("runemagic:blade").traits().castTimeMult() < 1, "the Blade is quick");
        assertTrue(reg.wand("runemagic:artillery").traits().castTimeMult() > 1, "the Artillery is slow");
        assertTrue(reg.wand("runemagic:colossus").traits().castTimeMult() > 1, "the Colossus is slow");
        assertThrows(IllegalArgumentException.class, () -> new CastTimeCurve(
                java.util.List.of(new CastTimeCurve.Point(10, 2), new CastTimeCurve.Point(20, 1)), curve.massive()));
    }
}
