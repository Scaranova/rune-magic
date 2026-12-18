package com.runemagic.vfx;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BlastForceTest {

    private static float hit(String element, String shape, String... runes) {
        return BlastForce.ofHit(BlastForce.ofRunes(List.of(runes), element), element, shape);
    }

    @Test
    void powerAndExplosionsEarnIt() {
        assertTrue(hit("fire", "sphere") >= BlastForce.THRESHOLD, "a fire burst explodes on its own");
        assertTrue(hit("storm", "point", "runemagic:power", "runemagic:power") >= BlastForce.THRESHOLD, "a bolt built on Power");
        assertTrue(hit("earth", "sphere", "runemagic:power") >= BlastForce.THRESHOLD);
        assertTrue(hit("fire", "sphere", "runemagic:polished_power", "runemagic:polished_power") >= BlastForce.HEAVY);
    }

    @Test
    void ordinaryAndHealingSpellsDoNot() {
        assertTrue(hit("fire", "point") < BlastForce.THRESHOLD);
        assertTrue(hit("frost", "sphere") < BlastForce.THRESHOLD);
        assertTrue(hit("storm", "chain", "runemagic:power") < BlastForce.THRESHOLD);
        assertEquals(0, hit("life", "sphere", "runemagic:power", "runemagic:power", "runemagic:power"));
    }

    @Test
    void morePowerIsNeverLessAndNeverPastFull() {
        float last = 0;
        for (int n = 0; n < 8; n++) {
            float f = hit("fire", "sphere", java.util.Collections.nCopies(n, "runemagic:power").toArray(String[]::new));
            assertTrue(f >= last && f <= 1);
            last = f;
        }
    }
}
