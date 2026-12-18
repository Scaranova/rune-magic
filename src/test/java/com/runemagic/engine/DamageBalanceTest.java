package com.runemagic.engine;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Damage follows the size of the spell: a small spell never outdoes one that costs far more. */
class DamageBalanceTest {

    /** Massive spells made to hold, silence or heal: their damage is an extra. */
    private static final Set<String> NOT_FOR_DAMAGE = Set.of("amber_prison", "whiteout", "mercy_and_malice", "gravewell",
            "great_communion", "bulwark_hymn");

    static RuneRegistry reg;
    static List<DamageModel.Row> rows;

    @BeforeAll
    static void load() throws IOException {
        reg = RegistryJson.loadDataDirectory(M2EngineTest.DATA);
        rows = DamageModel.templates(reg, M2EngineTest.DATA);
        rows.stream().sorted(java.util.Comparator.comparing(DamageModel.Row::stress)).forEach(r -> System.out.printf(
                "%-20s %-9s stress %d: %.0f of %.0f HP%n", r.name(), r.wand(), r.stress(), r.dealt(), r.cap()));
    }

    @Test
    void aMassiveSpellHitsHarderThanAnythingAThirdOfItsCost() {
        for (DamageModel.Row big : rows) {
            if (!big.massive() || NOT_FOR_DAMAGE.contains(big.name())) continue;
            for (DamageModel.Row small : rows) {
                if (small.stress() * 3 <= big.stress())
                    assertTrue(small.dealt() < big.dealt(), small + " outdoes " + big);
            }
        }
    }

    @Test
    void theCapsLeaveRoomForEveryTemplate() {
        for (DamageModel.Row r : rows) assertTrue(r.raw() <= 1.1 * r.cap(), "the wand's cap swallows " + r);
    }

    @Test
    void anotherAttackRuneAlwaysAddsDamage() {
        double one = damage("point fire . .", false), two = damage("point fire shaft fire", false);
        assertTrue(two > one * 1.5, two + " vs " + one);
        assertTrue(damage("point fire power .", false) > one * 1.25);
    }

    @Test
    void polishingNeverWeakensASpell() {
        assertEquals(damage("point fire shaft fire", false), damage("point fire shaft fire", true), 1e-9);
    }

    @Test
    void growthStartsAtOneAndNeverFalls() {
        SpellRules r = reg.rules();
        assertEquals(1, r.growth(0));
        assertEquals(1, r.growth(r.growthFrom()));
        for (int s = 40; s < 900; s += 10) assertTrue(r.growth(s) > r.growth(s - 10));
        assertEquals(1, SpellRules.DEFAULT.growth(900), "without the data nothing grows");
    }

    /** Damage of a row of runes under the core of a plain 5x2 wand. */
    private static double damage(String runes, boolean polished) {
        Grid g = Grid.parse("core " + runes, "runemagic");
        if (polished) for (int c = 1; c < g.width(); c++) if (g.get(new Cell(0, c)) != null) g = g.with(new Cell(0, c), g.get(new Cell(0, c)), true);
        CompileResult r = new SpellCompiler(reg).compile(g, new WandSpec("t:t", "t", g.width(), 1, new Cell(0, 0), 32, 512, 1000));
        assertTrue(r.ok(), r.errors().toString());
        return DamageModel.stage(r.spell(), false);
    }
}
