package com.runemagic.engine;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SynergyTest {

    static RuneRegistry reg;
    static Reactions reactions;

    @BeforeAll
    static void load() throws IOException {
        reg = RegistryJson.loadDataDirectory(M2EngineTest.DATA);
        Map<String, Reactions.Def> defs = new HashMap<>();
        try (var files = Files.list(M2EngineTest.DATA.resolve("runemagic/reaction"))) {
            for (var f : files.toList()) {
                String id = f.getFileName().toString().replace(".json", "");
                try (var r = Files.newBufferedReader(f)) {
                    defs.put(id, Reactions.parse(id, r));
                }
            }
        }
        reactions = new Reactions(defs);
    }

    /** A straight spine down the middle of a 1-wide wand of this capacity. */
    private static CompileResult compile(int capacity, String... runes) {
        WandSpec w = RegistryJson.parseWand("t:w", new java.io.StringReader("{\"name\":\"W\",\"width\":1,\"height\":" + (runes.length + 1)
                + ",\"core\":{\"row\":0,\"col\":0},\"rpm\":32,\"capacity\":" + capacity + ",\"mana_capacity\":1000}"));
        Grid g = Grid.empty(1, runes.length + 1);
        for (int i = 0; i < runes.length; i++) g = g.with(new Cell(i + 1, 0), "runemagic:" + runes[i]);
        CompileResult r = new SpellCompiler(reg).compile(g, w);
        assertTrue(r.ok(), () -> r.errors().toString());
        return r;
    }

    private static List<String> names(CompileResult r, boolean friendlyFire) {
        return Synergies.links(r.spell(), reactions, friendlyFire).stream().map(Synergies.Link::name).toList();
    }

    @Test
    void runesOfOneShapeHelpEachOther() {
        CompileResult cone = compile(1000, "cone", "fire"), point = compile(1000, "point", "fire");
        double with = cone.spell().effects().get(0).elements().get(0).stats().get("burn_seconds");
        double without = point.spell().effects().get(0).elements().get(0).stats().get("burn_seconds");
        assertEquals(without * 1.35, with, 1e-9);
        assertEquals(List.of("Bellows"), names(cone, true));
        assertEquals(List.of(), names(point, true));
    }

    @Test
    void aSynergyWithNothingToRaiseIsNotShown() {
        // counter-clockwise fire burns nobody: the bellows have nothing to fan
        CompileResult r = compile(1000, "shaft", "cone", "shaft", "shaft", "fire");
        Spell.ElementEffect fire = r.spell().effects().get(0).elements().get(0);
        if (fire.polarity() == Direction.CW) r = compile(1000, "cone", "shaft", "fire");
        assertEquals(Direction.CCW, r.spell().effects().get(0).elements().get(0).polarity());
        assertEquals(List.of(), names(r, true));
    }

    @Test
    void elementsOfOneSpellReactInTheOrderTheyHit() {
        assertEquals(List.of("Blinding Steam"), names(compile(1000, "point", "fire", "frost"), true));
        // through a trigger too: the mark waits for the second hit
        assertEquals(List.of("Blinding Steam"), names(compile(1000, "point", "fire", "on_hit", "point", "frost"), true));
        // the first pair uses the mark up, the third element only leaves a new one
        assertEquals(1, names(compile(1000, "point", "fire", "frost", "storm"), true).size());
    }

    private static Spell.Effect effect(int col, String shape, Map<String, Double> stats, String element, Spell.Trigger... triggers) {
        Cell c = new Cell(0, col);
        return new Spell.Effect(c, "runemagic:" + shape, 32, stats, List.of(new Spell.ElementEffect("runemagic:" + element,
                Direction.CW, 1, 1, Map.of("damage", 1.0), List.of(c), 32)), List.of(triggers), List.of());
    }

    private static List<String> reactionsOf(Spell.Effect... effects) {
        return Synergies.links(new Spell.Stage(new Cell(0, 0), List.of(effects)), reactions, true).stream().map(Synergies.Link::name).toList();
    }

    private static Spell.Trigger delayed(double ticks, Spell.Effect then) {
        Cell c = new Cell(1, 0);
        return new Spell.Trigger(c, "runemagic:after_delay", "after_delay", new Spell.Stage(c, List.of(then)), Map.of("delay_ticks", ticks));
    }

    @Test
    void reactionsFollowTheTimeHitsLand() {
        Spell.Effect frost = effect(2, "point", Map.of(), "frost"), storm = effect(3, "point", Map.of(), "storm");
        String fireStorm = reactions.lookup("runemagic:fire", "runemagic:storm").name();
        // the delayed frost comes after the second point's storm
        assertEquals(List.of(fireStorm), reactionsOf(effect(1, "point", Map.of(), "fire", delayed(20, frost)), storm));
        // a pillar and a strike from above land late
        String frostStorm = reactions.lookup("runemagic:frost", "runemagic:storm").name();
        assertEquals(List.of(frostStorm), reactionsOf(effect(1, "pillar", Map.of("telegraph_ticks", 10.0), "fire"), frost, storm));
        assertEquals(List.of(frostStorm), reactionsOf(effect(1, "line", Map.of("zenith_height", 12.0, "zenith_delay_ticks", 8.0), "fire"), frost, storm));
        // a mark is gone after four seconds
        assertEquals(List.of(), reactionsOf(effect(1, "point", Map.of(), "fire", delayed(80, frost))));
        assertEquals(1, reactionsOf(effect(1, "point", Map.of(), "fire", delayed(79, frost))).size());
        // nobody knows when a trap goes off, but its own hits come together
        assertEquals(List.of(), reactionsOf(effect(1, "trap", Map.of(), "fire"), frost));
        assertEquals(List.of("Blinding Steam"), names(compile(1000, "trap", "fire", "frost"), true));
    }

    /** A spine on a shipped wand, its capacity replaced; a rune past the last row stands beside the one before it. */
    private static CompileResult on(String wand, int capacity, String... runes) throws IOException {
        com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(
                Files.readString(M2EngineTest.DATA.resolve("runemagic/wand/" + wand + ".json"))).getAsJsonObject();
        o.addProperty("capacity", capacity);
        WandSpec w = RegistryJson.parseWand("runemagic:" + wand, new java.io.StringReader(o.toString()));
        Grid g = Grid.empty(w.width(), w.height());
        for (int i = 0; i < runes.length; i++) {
            int row = w.core().row() + 1 + i, past = Math.max(0, row - w.height() + 1);
            g = g.with(new Cell(row - past, w.core().col() + past), "runemagic:" + runes[i]);
        }
        CompileResult r = new SpellCompiler(reg).compile(g, w);
        assertTrue(r.ok(), () -> r.errors().toString());
        return r;
    }

    @Test
    void rangeBonusesReachTheDeliveryStatsOfCoreStageWands() throws IOException {
        for (String[] c : new String[][]{{"artillery", "throw_range"}, {"sentinel", "seek_range"}}) {
            String[] runes = {"line", "frost", "on_hit", "line", "frost"};
            CompileResult loose = on(c[0], 5000, runes), full = on(c[0], loose.stress(), runes);
            Spell.Effect a = loose.spell().effects().get(0), b = full.spell().effects().get(0);
            assertEquals(a.stat(c[1], 0) * 1.05, b.stat(c[1], 0), 1e-9);
            double plain = on(c[0], 5000, "line", "fire").spell().effects().get(0).stat(c[1], 0);
            assertEquals(plain * 1.1, a.stat(c[1], 0), 1e-9, "Piercing Cold");
            // a triggered stage is read as on a plain wand, overcharged once
            Spell.Effect ta = a.triggers().get(0).stage().effects().get(0), tb = b.triggers().get(0).stage().effects().get(0);
            assertEquals(ta.stat("range", 0) * 1.05, tb.stat("range", 0), 1e-9);
            assertEquals(0, tb.stat(c[1], 0));
            assertEquals(1, ta.synergies().size());
        }
    }

    @Test
    void aSynergyTheGameWouldNotSeeIsNotShown() throws IOException {
        // Parry has no trigger radius to widen
        assertEquals(List.of(), names(on("blade", 5000, "trap", "void"), true));
        assertTrue(names(compile(1000, "trap", "shaft", "void"), true).contains("Event Horizon")
                || names(compile(1000, "trap", "void"), true).contains("Event Horizon"));
        // one more jump at any speed
        Map<String, Double> forked = on("artillery", 5000, "point", "storm", "split").spell().effects().get(0).elements().get(0).stats();
        Map<String, Double> alone = on("artillery", 5000, "point", "storm").spell().effects().get(0).elements().get(0).stats();
        assertTrue(forked.containsKey("chain_targets"), forked.toString());
        assertEquals(Math.round(alone.get("chain_targets")) + 1, Math.round(forked.get("chain_targets")));
    }

    /** Longer burns must pay: fire deals 1 HP per full second, so they have to reach the next one at the common 32 RPM. */
    @Test
    void longerBurnsBurnForMore() {
        double cone = compile(1000, "cone", "fire").spell().effects().get(0).elements().get(0).stats().get("burn_seconds");
        assertTrue(Math.floor(cone) >= 4, "burns " + cone);
    }

    @Test
    void healingMeetsNoHarmWithoutFriendlyFire() {
        CompileResult r = compile(1000, "point", "life", "shaft", "shaft", "shaft", "fire");
        assertEquals("heal", r.spell().effects().get(0).elements().get(0).stats().containsKey("heal") ? "heal" : "drain");
        assertTrue(names(r, true).contains("Cauterise"));
        assertFalse(names(r, false).contains("Cauterise"));
    }

    @Test
    void aFullyLoadedWandIsOvercharged() {
        CompileResult plain = compile(1000, "point", "storm");
        int stress = plain.stress();
        int least = (int) Math.ceil(stress / 0.95) - 1;
        CompileResult full = compile(stress, "point", "storm"), loose = compile(least + 1, "point", "storm");
        assertTrue(reg.rules().isOvercharged(stress, stress));
        double base = plain.spell().effects().get(0).elements().get(0).stats().get("damage");
        assertEquals(base * 1.15, full.spell().effects().get(0).elements().get(0).stats().get("damage"), 1e-9);
        boolean over = stress >= 0.95 * (least + 1);
        assertEquals(over ? base * 1.15 : base, loose.spell().effects().get(0).elements().get(0).stats().get("damage"), 1e-9);
        assertFalse(reg.rules().isOvercharged(94, 100));
        assertTrue(reg.rules().isOvercharged(95, 100));
        assertFalse(reg.rules().isOvercharged(101, 100));
    }

    @Test
    void anOverchargedSpellIsSlowerToCastAndToCastAgain() {
        var rules = reg.rules();
        var wand = reg.wand("runemagic:andesite");
        for (int stress : new int[]{95, 100, 400}) {
            var full = new CompileResult(List.of(), Map.of(), stress, stress, null, 0, null);
            // massive on both, so only the overcharge differs
            var loose = new CompileResult(List.of(), Map.of(), stress, (int) (stress / 0.85), null, 0, null);
            assertEquals(loose.castTicks(rules, wand, false) * 1.15, full.castTicks(rules, wand, false), 1);
            assertTrue(full.castTicks(rules, wand, false) > loose.castTicks(rules, wand, false));
            assertEquals(20, full.cooldownTicks(rules, 10));
            assertEquals(10, loose.cooldownTicks(rules, 10));
            assertEquals(0, full.cooldownTicks(rules, 0));
        }
    }

    @Test
    void partnersNameEveryRuneThatWorksWithOne() {
        Map<String, String> fire = Synergies.partners("runemagic:fire", reg, reactions);
        assertEquals("Bellows", fire.get("runemagic:cone"));
        assertEquals("Blinding Steam", fire.get("runemagic:frost"));
        assertEquals(Map.of(), Synergies.partners("runemagic:shaft", reg, reactions));
    }

    /** A synergy must be able to work: each must raise a stat that one of its runes, or its shape, can have. */
    @Test
    void everySynergyRaisesSomething() {
        for (Synergy s : reg.synergies().values()) {
            boolean any = false;
            for (String id : List.of(s.a(), s.b())) {
                PieceDef d = reg.piece(id);
                for (String stat : java.util.stream.Stream.concat(s.multiply().keySet().stream(), s.add().keySet().stream()).toList())
                    any |= d.stats().containsKey(stat) || d.cw().containsKey(stat) || d.ccw().containsKey(stat) || d.add().containsKey(stat);
            }
            assertTrue(any, s.id());
        }
    }
}
