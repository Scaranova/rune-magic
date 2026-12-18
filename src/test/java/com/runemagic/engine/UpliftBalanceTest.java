package com.runemagic.engine;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Uplift launches harder, a massive cast twice as high, and Uplift as the main rune is a damage spell of its
 * own. The numbers of the Uplift templates, as the server deals them to one target (impact, element damage, Echo).
 */
class UpliftBalanceTest {

    static RuneRegistry reg;

    @BeforeAll
    static void load() throws IOException {
        reg = RegistryJson.loadDataDirectory(M2EngineTest.DATA);
    }

    /** A template's compiled spell and wand. */
    record T(Spell.Effect effect, WandSpec wand, boolean massive) {
    }

    static T template(String name) throws IOException {
        JsonObject t;
        try (Reader r = Files.newBufferedReader(M2EngineTest.DATA.resolve("runemagic/template/" + name + ".json"))) {
            t = JsonParser.parseReader(r).getAsJsonObject();
        }
        StringBuilder text = new StringBuilder();
        for (JsonElement row : t.getAsJsonArray("grid")) text.append(row.getAsString()).append('\n');
        WandSpec w = reg.wand(t.get("wand").getAsString());
        CompileResult r = new SpellCompiler(reg).compile(Grid.parse(text.toString(), "runemagic"), w);
        assertTrue(r.ok(), name + ": " + r.errors());
        boolean massive = t.get("massive").getAsBoolean() || reg.rules().isMassive(r.stress(), r.capacity());
        return new T(r.spell().effects().get(0), w, massive);
    }

    /** Height a body launched at {@code v} reaches (as Uplift.heightOf: gravity 0.08, drag 0.98). */
    static double height(double v) {
        double y = 0;
        for (double vel = v; vel > 0; vel = (vel - 0.08) * 0.98) y += vel;
        return y;
    }

    static double launch(T t) {
        double up = t.effect.stat("uplift", 0);
        return t.massive ? reg.rules().limit("uplift", up * t.effect.stat("massive_lift", 1)) : up;
    }

    /** Raw damage one hit deals to one target (no mob bonus): Uplift's impact plus the elements' damage. */
    static double hit(T t) {
        double d = t.effect.stat("impact", 0) * (t.massive ? t.effect.stat("massive_impact", 1) : 1);
        for (Spell.ElementEffect el : t.effect.elements()) d += el.stats().getOrDefault("damage", 0.0);
        return d;
    }

    /** What one target takes from the cast: the hit and its Echo, within the wand's cap. */
    static double dealt(T t) {
        return Math.min(t.wand.damageCap(), hit(t) * (1 + Math.min(1, t.effect.stat("echo_strength", 0))));
    }

    @Test
    void risingLanceHitsHarderThanAnySpellOfItsSize() throws IOException {
        T lance = template("rising_lance");
        assertTrue(lance.effect.stat(SpellCompiler.UPLIFT_MAIN, 0) > 0, "Uplift is its main rune");
        assertFalse(lance.massive);
        for (DamageModel.Row r : DamageModel.templates(reg, M2EngineTest.DATA)) {
            if (!r.wand().equals("andesite") || r.stress() > 88 || r.name().equals("rising_lance") || r.name().equals("updraft")) continue;
            assertTrue(dealt(lance) >= 1.4 * r.dealt(), "Rising Lance " + dealt(lance) + " vs " + r);
        }
    }

    @Test
    void colossalLanceIsMassiveTwiceAsHighAndNearTheBrassCap() throws IOException {
        T lance = template("rising_lance"), colossal = template("colossal_lance");
        assertTrue(colossal.massive && colossal.effect.stat(SpellCompiler.UPLIFT_MAIN, 0) > 0);
        double low = height(launch(lance)), high = height(launch(colossal));
        assertTrue(high >= 2 * low, "Colossal Lance " + high + " blocks vs Rising Lance " + low);
        // the multiplier, not the stack alone: the same spell cast not massive goes clearly less high
        double plain = height(colossal.effect.stat("uplift", 0));
        assertTrue(high > plain * 1.3, "massive " + high + " vs not " + plain);
        assertTrue(dealt(colossal) >= 4 * dealt(lance) && dealt(colossal) >= 0.6 * colossal.wand.damageCap(),
                "Colossal Lance deals " + dealt(colossal) + " of " + colossal.wand.damageCap());
    }

    @Test
    void launchIsStrong() throws IOException {
        // 0.8 blocks per tick at the reference RPM, x1.5
        assertEquals(1.2, template("rising_lance").effect.stat("uplift", 0), 1e-9);
    }

    @Test
    void upliftBesideMoreElementsIsOnlyASupport() {
        CompileResult main = new SpellCompiler(reg).compile(Grid.parse(". core .\n. sphere uplift\n. earth .\n. . .\n. . .\n. . .", "runemagic"),
                reg.wand("runemagic:andesite"));
        CompileResult side = new SpellCompiler(reg).compile(Grid.parse(". core .\nfire sphere uplift\n. earth .\n. . .\n. . .\n. . .", "runemagic"),
                reg.wand("runemagic:andesite"));
        assertTrue(main.ok() && side.ok(), main.errors() + " " + side.errors());
        Spell.Effect m = main.spell().effects().get(0), s = side.spell().effects().get(0);
        assertTrue(m.stat(SpellCompiler.UPLIFT_MAIN, 0) > 0);
        assertEquals(0, s.stat(SpellCompiler.UPLIFT_MAIN, 0), "two element runes against one Uplift");
        // the second Fire makes the spell bigger, and so all of it a little stronger
        assertEquals(m.stat("impact", 0) / growth(m) * 0.25, s.stat("impact", 0) / growth(s), 1e-6, "a supporting Uplift hits for a quarter");
        assertFalse(s.stats().containsKey("support_impact"), "the factor is spent at compile time");
    }

    private static double growth(Spell.Effect e) {
        return e.elements().get(0).stats().getOrDefault(SpellCompiler.GROWTH, 1.0);
    }

    @Test
    void numbers() throws IOException {
        for (String n : new String[]{"rising_lance", "colossal_lance", "updraft", "juggler"}) {
            T t = template(n);
            System.out.printf("%s: impact %.1f hit %.1f dealt %.1f/%d launch %.2f height %.1f massive %s%n", n,
                    t.effect.stat("impact", 0), hit(t), dealt(t), (int) t.wand.damageCap(), launch(t), height(launch(t)), t.massive);
        }
    }
}
