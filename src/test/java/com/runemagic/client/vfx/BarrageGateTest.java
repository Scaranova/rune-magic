package com.runemagic.client.vfx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BarrageGateTest {

    @Test
    void fifthBarrageKeepsItsLandingTells() {
        int[] tells = {0}, shows = {0};
        for (int i = 0; i < 5; i++) BarrageGate.route(false, shows[0], () -> tells[0]++, () -> shows[0]++);
        assertEquals(5, tells[0]);
        assertEquals(BarrageGate.MAX_OTHERS, shows[0]);
        BarrageGate.route(true, shows[0], () -> tells[0]++, () -> shows[0]++);
        assertEquals(6, tells[0]);
        assertEquals(5, shows[0], "the player's own barrage is never capped");
    }
}
