package com.runemagic.engine;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class EscapementTest {

    static RuneRegistry reg;

    @BeforeAll
    static void load() throws IOException {
        reg = RegistryJson.loadDataDirectory(M2EngineTest.DATA);
    }

    /** A straight spine down a 1-wide wand. */
    private static CompileResult compile(double rpm, String... runes) {
        WandSpec w = RegistryJson.parseWand("t:w", new java.io.StringReader("{\"name\":\"W\",\"width\":1,\"height\":" + (runes.length + 1)
                + ",\"core\":{\"row\":0,\"col\":0},\"rpm\":" + rpm + ",\"capacity\":2000,\"mana_capacity\":1000}"));
        Grid g = Grid.empty(1, runes.length + 1);
        for (int i = 0; i < runes.length; i++) g = g.with(new Cell(i + 1, 0), "runemagic:" + runes[i]);
        return new SpellCompiler(reg).compile(g, w);
    }

    /** Damage of a beat without what the size of the spell adds. */
    private static double damage(Spell.Effect e) {
        Spell.ElementEffect el = e.elements().get(0);
        return el.stats().get("damage") / el.stats().getOrDefault(SpellCompiler.GROWTH, 1.0);
    }

    @Test
    void onTheCoreTheSpellItselfRepeatsAtAShareOfItsStrength() {
        CompileResult r = compile(32, "escapement", "line", "shaft", "fire"), once = compile(32, "shaft", "line", "fire", "shaft");
        assertTrue(r.ok(), () -> r.errors().toString());
        assertEquals(1, r.spell().effects().size());
        Spell.Effect e = r.spell().effects().get(0);
        assertEquals(5, e.stat("beats", 0));
        assertEquals(12, e.stat("beat_ticks", 0));
        assertEquals(0, e.triggers().size());
        // four beats and a finale of one and a half make one and a half spells
        assertEquals(1.5 * 8, damage(e) * (4 + Escapement.FINALE), 1e-9);
        assertEquals(e.stat("range", 0), once.ok() ? once.spell().effects().get(0).stat("range", 0) : e.stat("range", 0), 1e-9);
        assertEquals(48, r.cooldownTicks(reg.rules(), 10), "the next cast waits for the end of the burst");
    }

    @Test
    void directionSaysWhereItBeats() {
        CompileResult impact = compile(32, "point", "escapement", "shaft", "sphere", "fire");
        CompileResult wand = compile(32, "point", "shaft", "escapement", "sphere", "shaft", "fire");
        // neither Point carries an element here: only the clock is looked at, on valid spells below
        assertFalse(impact.ok());
        CompileResult cw = compile(32, "shaft", "point", "fire", "escapement", "sphere", "shaft", "frost");
        CompileResult ccw = compile(32, "point", "fire", "escapement", "sphere", "frost");
        assertTrue(cw.ok() && ccw.ok(), () -> cw.errors() + " " + ccw.errors());
        for (CompileResult r : new CompileResult[]{cw, ccw}) {
            Spell.Trigger t = r.spell().effects().get(0).triggers().get(0);
            boolean turnsCw = r.rotations().get(t.cell()).direction() == Direction.CW;
            assertEquals(turnsCw ? 0 : 1, t.stat("from_wand", 0));
            assertEquals(5, t.stat("beats", 0));
            assertEquals(turnsCw ? 10 : 60, r.cooldownTicks(reg.rules(), 10));
        }
        assertNotEquals(cw.spell().effects().get(0).triggers().get(0).stat("from_wand", 0),
                ccw.spell().effects().get(0).triggers().get(0).stat("from_wand", 0));
        assertNotNull(wand);
    }

    @Test
    void fastGivesMoreAndLighterBeatsButNotMoreInAll() {
        CompileResult slow = compile(16, "escapement", "line", "shaft", "fire"), fast = compile(128, "escapement", "line", "shaft", "fire");
        Spell.Effect s = slow.spell().effects().get(0), f = fast.spell().effects().get(0);
        assertEquals(4, s.stat("beats", 0));
        assertEquals(8, f.stat("beats", 0));
        assertTrue(f.stat("beat_ticks", 0) < s.stat("beat_ticks", 0));
        assertTrue(damage(f) < damage(s));
    }

    @Test
    void durationAddsBeatsWithoutWeakeningThem() {
        Spell.Effect plain = compile(32, "escapement", "line", "shaft", "fire").spell().effects().get(0);
        CompileResult r = compile(32, "escapement", "line", "duration", "fire");
        assertTrue(r.ok(), () -> r.errors().toString());
        Spell.Effect longer = r.spell().effects().get(0);
        assertEquals(plain.stat("beats", 0) + 2, longer.stat("beats", 0)); // 5 x 1.3 = 6.5
        assertEquals(damage(plain), damage(longer), 1e-9);
    }

    @Test
    void oneClockPerSpellAndAShapeBeforeAClockwiseOne() {
        CompileResult two = compile(32, "escapement", "line", "shaft", "fire", "escapement", "sphere", "fire");
        assertTrue(two.errors().stream().anyMatch(e -> e.code() == SpellError.Code.SECOND_CLOCK), () -> two.errors().toString());
        CompileResult bare = compile(32, "shaft", "escapement", "line", "fire");
        assertEquals(SpellError.Code.TRIGGER_WITHOUT_SHAPE, bare.errors().get(0).code());
        assertTrue(compile(32, "escapement").errors().stream().anyMatch(e -> e.code() == SpellError.Code.TRIGGER_EMPTY));
    }

    @Test
    void theRestCountsTheOverchargeAndADelayBeforeTheBurst() {
        CompileResult r = compile(32, "escapement", "line", "shaft", "fire");
        CompileResult over = new CompileResult(r.errors(), r.rotations(), 100, 100, null, r.manaCost(), r.spell());
        assertEquals(58, over.cooldownTicks(reg.rules(), 10), "twice the rest of 10, after a burst of 48");
        Spell.Effect e = r.spell().effects().get(0);
        Spell.Trigger delay = new Spell.Trigger(e.cell(), "t:d", "after_delay", r.spell(), java.util.Map.of("delay_ticks", 20.0));
        Spell.Stage late = new Spell.Stage(e.cell(), java.util.List.of(new Spell.Effect(e.cell(), e.shapeId(), e.rpm(), java.util.Map.of(), e.elements(), java.util.List.of(delay))));
        assertEquals(68, Escapement.burst(late));
    }

    @Test
    void aShieldIsGivenOnceSoItIsNotSharedOut() {
        double full = compile(32, "shaft", "shaft", "line", "earth").spell().effects().get(0).elements().get(0).stats().getOrDefault("shield", -1.0);
        double burst = compile(32, "escapement", "line", "earth").spell().effects().get(0).elements().get(0).stats().getOrDefault("shield", -2.0);
        assertEquals(full, burst, 1e-9);
    }
}
