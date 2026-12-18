package com.runemagic.client.vfx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** A spectacle cast keeps its impact show however many casts come after it, until it is old. */
class CastLedgerTest {

    @Test
    void theNinthCastKeepsItsDelayedImpact() {
        CastLedger<String> ledger = new CastLedger<>();
        for (int i = 1; i <= 9; i++) {
            ledger.put(i, "cast " + i, i);
            ledger.expire(i);
        }
        // the ninth is an Artillery Strike: its shells land 30 to 58 ticks later
        for (long t = 10; t <= 9 + 58; t++) ledger.expire(t);
        assertEquals("cast 9", ledger.get(9), "the newest cast still has its show when its shells land");
        assertEquals(1, ledger.shown(9), "its first impact gets the full show");
        assertEquals(2, ledger.shown(9), "later shells the smaller one");
        assertEquals("cast 1", ledger.get(1), "an older cast is not dropped for a newer one");
    }

    @Test
    void entriesExpireByAgeOneByOne() {
        CastLedger<String> ledger = new CastLedger<>();
        ledger.put(1, "old", 0);
        ledger.put(2, "new", 600);
        ledger.expire(CastLedger.MAX_AGE);
        assertNotNull(ledger.get(1), "not yet");
        ledger.expire(CastLedger.MAX_AGE + 1);
        assertNull(ledger.get(1), "the old one is gone");
        assertEquals("new", ledger.get(2), "the newer one stays");
        assertEquals(0, ledger.shown(1), "an unknown cast shows nothing");
    }

    @Test
    void tooManyDropTheOldestNeverTheNewest() {
        CastLedger<Integer> ledger = new CastLedger<>();
        for (int i = 0; i < CastLedger.MAX_ENTRIES + 5; i++) ledger.put(i, i, 0);
        assertEquals(CastLedger.MAX_ENTRIES, ledger.size());
        assertNull(ledger.get(0), "the oldest went");
        assertEquals(CastLedger.MAX_ENTRIES + 4, ledger.get(CastLedger.MAX_ENTRIES + 4), "the newest stays");
    }
}
