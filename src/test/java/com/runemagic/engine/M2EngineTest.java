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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Milestone 2: the design folder's runes, wands, reactions and templates in the mod's data, and the engine changes. */
class M2EngineTest {

    static final Path DATA = Path.of("src/main/resources/data");
    static RuneRegistry reg;

    @BeforeAll
    static void load() throws IOException {
        reg = RegistryJson.loadDataDirectory(DATA);
    }

    static CompileResult compile(String grid, String wand) {
        return new SpellCompiler(reg).compile(Grid.parse(grid, "runemagic"), reg.wand(wand));
    }

    static List<Path> files(String folder) throws IOException {
        try (Stream<Path> s = Files.list(DATA.resolve("runemagic").resolve(folder))) {
            return s.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
    }

    @Test
    void approvedNumbers() {
        assertEquals(16, reg.rules().minRpm());
        assertEquals(90, reg.wand("runemagic:andesite").damageCap());
        assertEquals(240, reg.wand("runemagic:brass").damageCap());
        assertEquals(30, reg.pieces().size(), "12 M1 pieces + 12 design runes + Pillar, Uplift, Zenith, Gravity Well, Ricochet and Escapement");
        assertEquals(9, reg.wands().size());
        for (WandSpec w : reg.wands().values()) assertTrue(w.damageCap() > 0, w.id() + " has a damage cap");
    }

    @Test
    void missingRunesCountWhatTheSavedGridAndInventoryDoNotCover() {
        Grid saved = Grid.parse("core point fire\n. . .\n. . .", "runemagic");
        Grid wanted = Grid.parse("core point fire\nfire fire .\n. . .", "runemagic");
        String fire = wanted.get(new Cell(0, 2));
        assertEquals(java.util.Map.of(), GridDiff.missing(saved, wanted, k -> 2));
        assertEquals(java.util.Map.of(fire, 1), GridDiff.missing(saved, wanted, k -> 1));
        assertEquals(java.util.Map.of(), GridDiff.missing(wanted, saved, k -> 0));
    }

    @Test
    void everyPieceHasItsPictures() {
        Path assets = DATA.resolveSibling("assets").resolve("runemagic");
        for (String id : reg.pieces().keySet()) {
            if (id.equals(Grid.CORE_ID)) continue;
            String name = id.substring(id.indexOf(':') + 1);
            String item = reg.piece(id).kind() == PieceDef.Kind.RUNE ? name + "_rune" : name;
            for (String f : List.of("textures/item/" + item, "textures/gui/ui/rune/" + item))
                assertTrue(Files.exists(assets.resolve(f + ".png")), f);
            assertTrue(Files.exists(assets.resolve("models/item/" + item + ".json")), item);
        }
    }

    @Test
    void everyTemplateCompilesCleanOnItsWand() throws IOException {
        int n = 0;
        Set<String> used = new HashSet<>();
        for (Path p : files("template")) {
            JsonObject t;
            try (Reader r = Files.newBufferedReader(p)) {
                t = JsonParser.parseReader(r).getAsJsonObject();
            }
            StringBuilder text = new StringBuilder();
            for (JsonElement row : t.getAsJsonArray("grid")) text.append(row.getAsString()).append('\n');
            CompileResult r = compile(text.toString(), t.get("wand").getAsString());
            assertTrue(r.ok(), p.getFileName() + ": " + r.errors());
            assertTrue(r.stress() <= reg.wand(t.get("wand").getAsString()).capacity(), p.getFileName() + ": over its wand's capacity");
            for (String k : List.of("name", "lore", "role")) {
                assertTrue(t.has(k) && !t.get(k).getAsString().isBlank(), p.getFileName() + ": no " + k);
            }
            r.rotations().values().forEach(x -> used.add(x.pieceId()));
            n++;
        }
        assertEquals(79, n);
        used.remove(Grid.CORE_ID);
        assertEquals(reg.pieces().keySet(), used, "every piece appears in some template");
    }

    @Test
    void afterDelayTicksWithDuration() {
        // Implosion-like: Sphere + Void, AfterDelay then Sphere + Storm. Without Duration: 20 ticks.
        CompileResult plain = compile(". . core . .\n. . sphere . .\n. . shaft . .\n. . void . .\n. . after_delay . .\n. . sphere power .\n. . storm . .", "runemagic:brass");
        assertTrue(plain.ok(), plain.errors()::toString);
        Spell.Trigger t = plain.spell().effects().get(0).triggers().get(0);
        assertEquals("after_delay", t.type());
        assertEquals(20, t.stat("delay_ticks", 0), 1e-9);
        CompileResult longer = compile(". . core . .\n. . sphere . .\n. . duration . .\n. . void . .\n. . after_delay . .\n. . sphere power .\n. . storm . .", "runemagic:brass");
        assertTrue(longer.ok(), longer.errors()::toString);
        assertEquals(28, longer.spell().effects().get(0).triggers().get(0).stat("delay_ticks", 0), 1e-9,
                "one Duration in the same effect makes it 28");
    }

    @Test
    void echoCarriesItsDelayAndIsLimitedToFullStrength() {
        CompileResult one = compile(". . core . .\n. . point . .\n. . fire . .\n. . echo . .\n. . . . .\n. . . . .\n. . . . .", "runemagic:brass");
        assertTrue(one.ok(), one.errors()::toString);
        Spell.Effect e = one.spell().effects().get(0);
        assertEquals(15, e.stat("echo_delay_ticks", 0), 1e-9);
        assertEquals(0.6, e.stat("echo_strength", 0), 1e-9);
        CompileResult three = compile(". . core . .\n. . point . .\n. . fire . .\n. . echo . .\n. . echo . .\n. . echo . .\n. . . . .", "runemagic:brass");
        assertTrue(three.ok(), three.errors()::toString);
        assertEquals(1.0, three.spell().effects().get(0).stat("echo_strength", 0), 1e-9, "echo_strength <= 1");
    }

    @Test
    void limitsAndFactorFloor() {
        SpellRules r = reg.rules();
        assertEquals(0.9, r.limit("slow", 1.4));
        assertEquals(4, r.limit("root_seconds", 9));
        assertEquals(2.5, r.limit("damage", 2.5));
        assertEquals(0.1, r.modifierFactor(-0.15, 13 * 1.0), 1e-9);
    }

    @Test
    void wandReadingsApplyToTheCoreStageOnly() {
        // Field Mortar on the Artillery Wand: shell stats on the core's Sphere.
        CompileResult r = compile(". . core . .\n. . large_cog_half . .\n. . sphere . .\n. . shaft . .\n. . fire . .\n. . range . .\n. . fire . .\n. . . . .", "runemagic:artillery");
        assertTrue(r.ok(), r.errors()::toString);
        Spell.Effect sphere = r.spell().effects().get(0);
        assertTrue(sphere.stats().containsKey("throw_range"), sphere.stats().toString());
        assertEquals(32, sphere.rpm(), 1e-9, "64 RPM core through a x0.5 cog");
        assertEquals(3 * 1.25 * 1.2, sphere.stat("radius", 0), 1e-9, "mortar shell x1.25, Range x1.2");
        // Mender: element factor 0.6 on damage.
        CompileResult m = compile(". core .\n. point .\n. fire .\n. . .\n. . .\n. . .\n. . .", "runemagic:mender");
        assertTrue(m.ok(), m.errors()::toString);
        assertEquals(8 * 0.6 * reg.rules().growth(34), m.spell().effects().get(0).elements().get(0).stats().get("damage"), 1e-9);
    }

    @Test
    void reactionsLoadAndFollowTheMarkRule() throws IOException {
        Map<String, Reactions.Def> defs = new HashMap<>();
        for (Path p : files("reaction")) {
            try (Reader r = Files.newBufferedReader(p)) {
                String id = "runemagic:" + p.getFileName().toString().replace(".json", "");
                defs.put(id, Reactions.parse(id, r));
            }
        }
        Reactions rx = new Reactions(defs);
        assertEquals(21, rx.size(), "15 pairs + 6 same-element reactions");
        SpellRules rules = reg.rules();
        UUID t = UUID.randomUUID();
        assertNull(rx.hit(t, "runemagic:fire", Direction.CW, 32, 0, rules), "first hit marks");
        assertNull(rx.hit(t, "runemagic:fire", Direction.CW, 32, 10, rules), "same element, same direction renews");
        Reactions.Fired f = rx.hit(t, "runemagic:frost", Direction.CW, 32, 20, rules);
        assertNotNull(f);
        assertEquals("Blinding Steam", f.def().name());
        assertNull(rx.markOn(t, 20), "neither element leaves a mark after reacting");
        assertNull(rx.hit(t, "runemagic:fire", Direction.CW, 32, 30, rules));
        Reactions.Fired shock = rx.hit(t, "runemagic:fire", Direction.CCW, 16, 40, rules);
        assertEquals("Thermal Shock", shock.def().name(), "opposite directions of one element react");
        assertEquals(5 * Math.pow(24 / 32.0, -0.7), shock.stats().get("damage"), 1e-9, "at the average RPM");
        assertNull(rx.hit(t, "runemagic:storm", Direction.CW, 32, 100, rules));
        assertNull(rx.hit(t, "runemagic:life", Direction.CW, 32, 100 + 81, rules), "mark gone after 4 s");
    }
}
