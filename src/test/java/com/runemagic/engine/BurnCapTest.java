package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BurnCapTest {

    private final UUID target = UUID.randomUUID();

    private DamageLedger ledger(double wandCap) {
        return new DamageLedger(new CastLimits(0.6, 12), wandCap, 2);
    }

    @Test
    void burnTakesOnlyWhatDirectDamageLeft() {
        DamageLedger l = ledger(65);
        assertEquals(63, l.add(target, 63, false));
        assertEquals(2, l.reserveBurn(target, 5, false));
        assertEquals(0, l.reserveBurn(target, 5, false));
    }

    @Test
    void laterDamageLeavesRoomForReservedBurn() {
        DamageLedger l = ledger(65);
        assertEquals(3, l.reserveBurn(target, 3, false));
        assertEquals(62, l.add(target, 100, false));
    }

    @Test
    void refusedPvpBatchIsForgottenWhole() {
        DamageLedger l = ledger(65);
        double dealt = l.add(target, 10, true);
        l.refused(target, 10, dealt);
        assertEquals(3, l.add(target, 5, true), 1e-9);
    }

    @Test
    void refusedCappedBatchIsForgottenWhole() {
        DamageLedger l = ledger(8);
        double dealt = l.add(target, 20, false);
        l.refused(target, 20, dealt);
        assertEquals(5, l.add(target, 5, false), 1e-9);
    }

    @Test
    void pvpCapHoldsAndBurnIsNotMultipliedAgain() {
        DamageLedger l = ledger(65);
        assertEquals(6, l.add(target, 10, true), 1e-9);
        assertEquals(6, l.reserveBurn(target, 9, true));
        assertEquals(0, l.add(target, 50, true), 1e-9);
    }
}
