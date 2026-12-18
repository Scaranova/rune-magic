package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SafeguardsTest {

    @Test
    void diminishingRoots() {
        CrowdControl cc = new CrowdControl(200);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertEquals(40, cc.root(a, 40, 0));
        assertEquals(20, cc.root(a, 40, 100), "second within 10 s lasts half");
        assertEquals(0, cc.root(a, 40, 150), "third within 10 s is cancelled");
        assertEquals(40, cc.root(b, 40, 150), "per target");
        assertEquals(20, cc.root(a, 40, 200), "first root expired; the one at 100 still counts");
        assertEquals(40, cc.root(a, 40, 500), "window passed");
        cc.prune(10_000);
    }

    @Test
    void entriesFromALaterGameTimeAreForgotten() {
        CrowdControl cc = new CrowdControl(200);
        UUID a = UUID.randomUUID();
        cc.root(a, 40, 50_000);
        cc.root(a, 40, 50_010);
        assertEquals(40, cc.root(a, 40, 100), "a root from another world's later clock does not count");
    }

    @Test
    void wandCapThenPvpMultiplierThenPvpCap() {
        CastLimits limits = new CastLimits(0.6, 12);
        assertEquals(30, limits.finalDamage(30, false, 65));
        assertEquals(65, limits.finalDamage(100, false, 65), "wand cap");
        assertEquals(6, limits.finalDamage(10, true, 65), 1e-9, "PvP x0.6");
        assertEquals(12, limits.finalDamage(30, true, 65), "PvP cap 12 HP");
        assertEquals(0, limits.finalDamage(-3, false, 65));
    }

    @Test
    void pvpEffectsFollowTheServerAndTheMultiplier() {
        CastLimits on = new CastLimits(0.5, 12), off = new CastLimits(0, 12);
        assertTrue(on.pvpEffectsAllowed(true));
        assertFalse(on.pvpEffectsAllowed(false), "PvP off, teammates or creative");
        assertFalse(off.pvpEffectsAllowed(true), "multiplier 0 disables every PvP effect");
        assertEquals(1.5, on.pvpDuration(3, true));
        assertEquals(3, on.pvpDuration(3, false));
        assertEquals(3, new CastLimits(2, 12).pvpDuration(3, true), "never longer than in PvE");
        assertEquals(1, CastLimits.slowAmplifier(4, true), "Slowness II at most on players");
        assertEquals(4, CastLimits.slowAmplifier(4, false));
    }

    @Test
    void aFurtherVolleyIsFreshForCreaturesButNotForPlayers() {
        DamageLedger one = new DamageLedger(new CastLimits(0.6, 12), 65, 2), two = one.nextVolley();
        UUID mob = UUID.randomUUID(), player = UUID.randomUUID();
        assertEquals(65, one.add(mob, 80, false));
        assertEquals(65, two.add(mob, 80, false), "each volley is paid like a cast");
        assertEquals(9, one.add(player, 15, true), 1e-9);
        assertEquals(3, two.add(player, 15, true), 1e-9, "one PvP cap over every volley");
        assertEquals(0, two.nextVolley().add(player, 15, true), 1e-9);
        assertEquals(0, one.reserveBurn(player, 5, true));
        assertEquals(12, two.dealt(player), 1e-9);
        assertTrue(one.firstHit("e1", mob) && two.firstHit("e1", mob));
    }

    @Test
    void ledgerCapsTheRunningTotalOverSeveralBatches() {
        DamageLedger l = new DamageLedger(new CastLimits(0.6, 12), 65, 2);
        UUID mob = UUID.randomUUID(), player = UUID.randomUUID();
        assertEquals(40, l.add(mob, 40, false));
        assertEquals(25, l.add(mob, 40, false), "a later batch (echo) only fills up to the cap");
        assertEquals(0, l.add(mob, 10, false));
        assertEquals(9, l.add(player, 15, true), 1e-9);
        assertEquals(3, l.add(player, 15, true), 1e-9, "12 HP per cast against players, over all batches");
        assertTrue(l.firstHit("e1", mob));
        assertFalse(l.firstHit("e1", mob), "one effect hits a target once per cast");
        assertTrue(l.firstHit("e2", mob));
        assertTrue(l.reactionDamage(mob));
        assertTrue(l.reactionDamage(mob));
        assertFalse(l.reactionDamage(mob), "damage from at most 2 reactions per target per cast");
    }

    @Test
    void gridDiffCountsPiecesToTakeAndReturn() {
        Grid from = Grid.parse("core fire fire\n. point .", "runemagic");
        Grid to = Grid.parse("core fire frost\n. point frost", "runemagic");
        assertEquals(Map.of("runemagic:fire", -1, "runemagic:frost", 2), GridDiff.delta(from, to));
        assertTrue(GridDiff.delta(to, to).isEmpty());
    }
}
