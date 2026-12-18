package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ManaDrawTest {

    @Test
    void reserveFirstThenStock() {
        assertEquals(new ManaDraw(10, 0), ManaDraw.plan(50, 0, 10));
        assertEquals(new ManaDraw(4, 6), ManaDraw.plan(4, 100, 10));
        assertEquals(new ManaDraw(0, 10), ManaDraw.plan(0, 10, 10));
    }

    @Test
    void shortfallCastsNothing() {
        assertNull(ManaDraw.plan(4, 5, 10));
        assertNull(ManaDraw.plan(0, 0, 1));
    }

    @Test
    void freeSpellsAndBadInput() {
        assertEquals(new ManaDraw(0, 0), ManaDraw.plan(0, 0, 0));
        assertEquals(new ManaDraw(0, 3), ManaDraw.plan(-5, 3, 3));
    }
}
