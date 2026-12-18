package com.runemagic.engine;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.runemagic.engine.Direction.CCW;
import static com.runemagic.engine.Direction.CW;
import static org.junit.jupiter.api.Assertions.*;

class SpellCompilerTest {

    static RuneRegistry registry;
    static SpellCompiler compiler;

    @BeforeAll
    static void load() throws IOException {
        registry = RegistryJson.loadDataDirectory(Path.of("src/main/resources/data"));
        compiler = new SpellCompiler(registry);
    }

    static Grid grid(String text) {
        return Grid.parse(text, "runemagic");
    }

    static WandSpec wand(int width, int height, double rpm, int capacity) {
        return new WandSpec("test:wand", "Test Wand", width, height, new Cell(0, 0), rpm, capacity, 1000);
    }

    /** The brief's brass wand, 4x4 with the core in the corner (before the spine masks). */
    static WandSpec brief() {
        return wand(4, 4, 32, 512);
    }

    static Cell at(int row1, int col1) {
        return new Cell(row1 - 1, col1 - 1);
    }

    static List<SpellError.Code> codes(CompileResult r) {
        return r.errors().stream().map(SpellError::code).toList();
    }

    static final String WORKED = """
            core cone   fire   shaft
            .    .      .      fire
            .    frost  sphere on_hit
            .    .      .      .
            """;

    @Test
    void workedExampleFromTheBrief() {
        CompileResult r = compiler.compile(grid(WORKED), brief());
        assertTrue(r.ok(), () -> r.errors().toString());

        // Directions exactly as in the brief.
        Map<Cell, Direction> expected = Map.of(at(1, 1), CW, at(1, 2), CCW, at(1, 3), CW, at(1, 4), CW,
                at(2, 4), CW, at(3, 2), CCW, at(3, 3), CW, at(3, 4), CCW);
        expected.forEach((cell, dir) -> assertEquals(dir, r.rotations().get(cell).direction(), cell.toString()));
        r.rotations().values().forEach(rot -> assertEquals(32, rot.rpm(), 1e-9));

        // A cone of fire with two Fire runes (x1.68), both burning.
        Spell.Stage root = r.spell();
        assertEquals(1, root.effects().size());
        Spell.Effect cone = root.effects().get(0);
        assertEquals("runemagic:cone", cone.shapeId());
        assertEquals(1, cone.elements().size());
        Spell.ElementEffect fire = cone.elements().get(0);
        assertEquals("runemagic:fire", fire.elementId());
        assertEquals(CW, fire.polarity());
        assertEquals(2, fire.count());
        assertEquals(1.68, fire.strength(), 0.005);
        assertEquals(8 * Math.pow(2, 0.75) * fire.stats().getOrDefault(SpellCompiler.GROWTH, 1.0), fire.stats().get("damage"), 1e-9);
        assertEquals(List.of(at(1, 3), at(2, 4)), fire.cells());

        // On hit, a frost sphere that roots (Frost turning counter-clockwise = hold).
        assertEquals(1, cone.triggers().size());
        Spell.Trigger onHit = cone.triggers().get(0);
        assertEquals("on_hit", onHit.type());
        assertEquals(at(3, 4), onHit.stage().origin());
        Spell.Effect sphere = onHit.stage().effects().get(0);
        assertEquals("runemagic:sphere", sphere.shapeId());
        Spell.ElementEffect frost = sphere.elements().get(0);
        assertEquals("runemagic:frost", frost.elementId());
        assertEquals(CCW, frost.polarity());
        assertTrue(frost.stats().containsKey("root_seconds"));

        // Stress 16 + 24 + 0 (shafts are free) + 24*(2^1.3 - 1) + 12 + 20 + 22 = 129.1 -> 130; mana ceil(130 / 4) = 33.
        assertEquals(130, r.stress());
        assertNull(r.breakingCell());
        assertEquals(33, r.manaCost());
    }

    @Test
    void adjacentFiresWithoutTheShaftTurnOppositeWays() {
        CompileResult r = compiler.compile(grid("""
                core cone fire .
                .    .    fire .
                .    .    .    .
                .    .    .    .
                """), brief());
        assertTrue(r.ok(), () -> r.errors().toString());
        List<Spell.ElementEffect> elements = r.spell().effects().get(0).elements();
        assertEquals(2, elements.size(), "opposite directions do not stack");
        assertEquals(CW, elements.get(0).polarity());
        assertEquals(CCW, elements.get(1).polarity());
        assertEquals(1, elements.get(0).count());
    }

    @Test
    void speedCurveMatchesTheBrief() {
        // Fire at 64 RPM: 5 damage, 32 RPM: 8, 16 RPM: 13 (rounded), and longer burn when slower.
        double[] rpms = {64, 32, 16};
        long[] damage = {5, 8, 13};
        double lastBurn = 0;
        for (int i = 0; i < rpms.length; i++) {
            CompileResult r = compiler.compile(grid("core point fire"), wand(3, 1, rpms[i], 256));
            assertTrue(r.ok(), () -> r.errors().toString());
            Map<String, Double> stats = r.spell().effects().get(0).elements().get(0).stats();
            assertEquals(damage[i], Math.round(stats.get("damage")), "damage at " + rpms[i]);
            assertTrue(stats.get("burn_seconds") > lastBurn);
            lastBurn = stats.get("burn_seconds");
        }
        // Range rises with speed.
        double fast = compiler.compile(grid("core point fire"), wand(3, 1, 64, 256)).spell().effects().get(0).stats().get("range");
        double slow = compiler.compile(grid("core point fire"), wand(3, 1, 16, 256)).spell().effects().get(0).stats().get("range");
        assertTrue(fast > slow);
    }

    @Test
    void largeCogsChangeSpeedDownstream() {
        CompileResult r = compiler.compile(grid("core large_cog_double point fire"), wand(4, 1, 32, 256));
        assertTrue(r.ok(), () -> r.errors().toString());
        assertEquals(32, r.rotations().get(at(1, 2)).rpm(), 1e-9);
        assertEquals(64, r.rotations().get(at(1, 3)).rpm(), 1e-9);
        assertEquals(64, r.rotations().get(at(1, 4)).rpm(), 1e-9);
        assertEquals(64, r.spell().effects().get(0).rpm(), 1e-9);

        CompileResult half = compiler.compile(grid("core large_cog_half point fire"), wand(4, 1, 32, 256));
        assertEquals(16, half.rotations().get(at(1, 4)).rpm(), 1e-9);
    }

    @Test
    void stackingStrengthAndCost() {
        SpellRules rules = registry.rules();
        assertEquals(1.0, rules.stackStrength(1), 1e-9);
        assertEquals(1.68, rules.stackStrength(2), 0.005);
        assertEquals(2.28, rules.stackStrength(3), 0.005);
        assertEquals(Math.pow(3, 1.3), rules.stackCost(3), 1e-9);

        // Three Power runes on one Point (a shaft keeps Fire clockwise): 10 + 24 + 0 + 20 * 3^1.3 = 117.4 -> 118.
        CompileResult r = compiler.compile(grid("core point power power power shaft fire"), wand(7, 1, 32, 256));
        assertTrue(r.ok(), () -> r.errors().toString());
        assertEquals(118, r.stress());
        Spell.ElementEffect fire = r.spell().effects().get(0).elements().get(0);
        assertEquals(8 * (1 + 0.25 * Math.pow(3, 0.75)) * registry.rules().growth(34 + 20 * Math.pow(3, 1.3)), fire.stats().get("damage"), 1e-9);
    }

    @Test
    void overCapacityReportsTheBreakingCell() {
        // Cumulative stress in traversal order: Cone 16, Fire 40, Shaft 40, Fire 75.1, OnHit 87.1, Sphere 107.1.
        WandSpec weak = new WandSpec("test:weak", "Weak Wand", 4, 4, new Cell(0, 0), 32, 100, 1000);
        CompileResult r = compiler.compile(grid(WORKED), weak);
        assertFalse(r.ok());
        assertEquals(List.of(SpellError.Code.OVER_CAPACITY), codes(r));
        assertEquals(at(3, 3), r.breakingCell());
        assertEquals("stress 130/100: breaks at Sphere (row 3, col 3)", r.errors().get(0).message());
        assertNull(r.spell());
        assertFalse(r.rotations().isEmpty(), "the preview still gets rotations");
    }

    @Test
    void directionJam() {
        CompileResult r = compiler.compile(grid("""
                core  fire
                shaft shaft
                """), wand(2, 2, 32, 256));
        assertTrue(codes(r).contains(SpellError.Code.JAM_DIRECTION), () -> r.errors().toString());
        SpellError jam = r.errors().stream().filter(e -> e.code() == SpellError.Code.JAM_DIRECTION).findFirst().orElseThrow();
        assertEquals(at(2, 2), jam.cell());
        assertTrue(jam.message().startsWith("Jam at row 2, col 2"), jam.message());
    }

    @Test
    void speedJam() {
        CompileResult r = compiler.compile(grid("""
                core  large_cog_double
                shaft point
                """), wand(2, 2, 32, 256));
        SpellError jam = r.errors().stream().filter(e -> e.code() == SpellError.Code.JAM_SPEED).findFirst().orElseThrow();
        assertEquals(at(2, 2), jam.cell());
        assertTrue(jam.message().contains("64 RPM") && jam.message().contains("32 RPM"), jam.message());
    }

    @Test
    void consistentLoopIsLegal() {
        CompileResult r = compiler.compile(grid("""
                core  point
                shaft fire
                """), wand(2, 2, 32, 256));
        assertTrue(r.ok(), () -> r.errors().toString());
    }

    @Test
    void overSpeed() {
        CompileResult r = compiler.compile(grid("core large_cog_double large_cog_double large_cog_double large_cog_double point fire"),
                wand(7, 1, 32, 512));
        SpellError e = r.errors().stream().filter(x -> x.code() == SpellError.Code.OVERSPEED).findFirst().orElseThrow();
        assertEquals(at(1, 6), e.cell());
        assertTrue(e.message().contains("512 RPM (max 256)"), e.message());
    }

    @Test
    void triggerWithNothingAfterIt() {
        CompileResult r = compiler.compile(grid("core point fire on_hit"), wand(4, 1, 32, 256));
        assertEquals(List.of(SpellError.Code.TRIGGER_EMPTY), codes(r));
        assertEquals("OnHit at row 1, col 4: Trigger with nothing after it", r.errors().get(0).message());
    }

    @Test
    void triggerWithoutShape() {
        CompileResult r = compiler.compile(grid("core on_hit point fire"), wand(4, 1, 32, 256));
        assertEquals(List.of(SpellError.Code.TRIGGER_WITHOUT_SHAPE), codes(r));
    }

    @Test
    void elementBeforeAnyShape() {
        CompileResult r = compiler.compile(grid("core fire point"), wand(3, 1, 32, 256));
        assertEquals(List.of(SpellError.Code.NO_SHAPE, SpellError.Code.SHAPE_WITHOUT_ELEMENT), codes(r));
        assertTrue(r.errors().get(0).message().startsWith("Fire at row 1, col 2 has no Shape before it"));
    }

    @Test
    void disconnectedPiece() {
        CompileResult r = compiler.compile(grid("""
                core point .
                .    fire  .
                .    .     fire
                """), wand(3, 3, 32, 256));
        assertEquals(List.of(SpellError.Code.DISCONNECTED), codes(r));
        assertEquals("Fire at row 3, col 3 is not connected to the core", r.errors().get(0).message());
    }

    @Test
    void coreOnlyGridIsEmpty() {
        CompileResult r = compiler.compile(Grid.empty(3, 6), registry.wand("runemagic:andesite"));
        assertEquals(List.of(SpellError.Code.EMPTY_SPELL), codes(r));
    }

    @Test
    void bypassedTrigger() {
        CompileResult r = compiler.compile(grid("""
                core point  on_hit
                .    fire   sphere
                """), wand(3, 2, 32, 256));
        SpellError e = r.errors().stream().filter(x -> x.code() == SpellError.Code.TRIGGER_BYPASSED).findFirst().orElseThrow();
        assertEquals(at(1, 3), e.cell());
    }

    @Test
    void unknownPieceAndWrongSize() {
        CompileResult r = compiler.compile(grid("core point nope"), wand(3, 1, 32, 256));
        assertEquals(List.of(SpellError.Code.UNKNOWN_PIECE), codes(r));
        assertEquals("Unknown rune 'runemagic:nope' at row 1, col 3", r.errors().get(0).message());

        CompileResult size = compiler.compile(Grid.empty(2, 2), registry.wand("runemagic:andesite"));
        assertEquals(List.of(SpellError.Code.GRID_SIZE), codes(size));
    }

    @Test
    void pieceOnTheCoreCell() {
        CompileResult r = compiler.compile(grid("fire point fire"), wand(3, 1, 32, 256));
        assertEquals(List.of(SpellError.Code.CORE_OCCUPIED), codes(r));
    }

    @Test
    void branchesAreSimultaneousEffects() {
        CompileResult r = compiler.compile(grid("""
                core point fire
                cone .     .
                fire .     .
                """), wand(3, 3, 32, 256));
        assertTrue(r.ok(), () -> r.errors().toString());
        List<Spell.Effect> effects = r.spell().effects();
        assertEquals(List.of("runemagic:point", "runemagic:cone"), effects.stream().map(Spell.Effect::shapeId).toList());
        assertEquals(List.of(at(1, 3)), effects.get(0).elements().get(0).cells());
        assertEquals(List.of(at(3, 1)), effects.get(1).elements().get(0).cells());
    }

    @Test
    void andesiteWandAdmitsATrigger() {
        // Down the spine: a chain can be long enough for Shape, Element, OnHit, then a deferred Shape and Element.
        CompileResult r = compiler.compile(grid("""
                .    core   .
                .    point  fire
                .    on_hit .
                .    sphere .
                .    frost  .
                .    .      .
                """), registry.wand("runemagic:andesite"));
        assertTrue(r.ok(), () -> r.errors().toString());
        Spell.Trigger onHit = r.spell().effects().get(0).triggers().get(0);
        assertEquals("runemagic:sphere", onHit.stage().effects().get(0).shapeId());
        assertTrue(r.stress() <= 256);
    }

    @Test
    void nestedTriggers() {
        CompileResult r = compiler.compile(grid("core point fire on_hit point frost on_hit sphere life"),
                wand(9, 1, 32, 256));
        assertTrue(r.ok(), () -> r.errors().toString());
        Spell.Trigger first = r.spell().effects().get(0).triggers().get(0);
        assertEquals(at(1, 4), first.stage().origin());
        Spell.Effect second = first.stage().effects().get(0);
        assertEquals("runemagic:point", second.shapeId());
        assertEquals("runemagic:frost", second.elements().get(0).elementId());
        Spell.Trigger inner = second.triggers().get(0);
        assertEquals(at(1, 7), inner.stage().origin());
        Spell.Effect third = inner.stage().effects().get(0);
        assertEquals("runemagic:sphere", third.shapeId());
        assertEquals("runemagic:life", third.elements().get(0).elementId());
        assertTrue(third.triggers().isEmpty());
    }

    @Test
    void modifierAddCreatesShapeStatsAndChangesExistingElementStats() {
        RuneRegistry.Builder b = RuneRegistry.builder();
        registry.pieces().values().forEach(b::piece);
        b.piece(RegistryJson.parsePiece("test:split", new java.io.StringReader(
                "{\"family\":\"modifier\",\"stress\":5,\"add\":{\"projectiles\":1,\"damage\":1,\"heal\":2}}")));
        SpellCompiler c = new SpellCompiler(b.build());
        // Point CCW, Split CW; shafts keep direction, so the second Split and Fire turn CW too.
        CompileResult r = c.compile(grid("core point test:split shaft test:split shaft fire"), wand(7, 1, 32, 256));
        assertTrue(r.ok(), () -> r.errors().toString());
        Spell.Effect e = r.spell().effects().get(0);
        double s = Math.pow(2, 0.75);
        assertEquals(s, e.stats().get("projectiles"), 1e-9, "created on the shape");
        Spell.ElementEffect fire = e.elements().get(0);
        assertEquals(Direction.CW, fire.polarity());
        assertEquals(8 + s, fire.stats().get("damage"), 1e-9, "added to an existing element stat");
        assertFalse(fire.stats().containsKey("heal"), "not created on elements");
    }

    @Test
    void manaCost() {
        SpellRules rules = registry.rules();
        assertEquals(0, rules.manaCost(0));
        assertEquals(1, rules.manaCost(1));
        assertEquals(1, rules.manaCost(4));
        assertEquals(2, rules.manaCost(5));
        assertEquals(78, rules.manaCost(312));
        assertNull(rules.checkMana(78, 312));
        assertEquals("honey 40/78 mB", rules.checkMana(40, 312).message());
        SpellRules generic = SpellRules.DEFAULT;
        assertEquals("mana 40/78", generic.checkMana(40, 312).message());
    }

    @Test
    void compilationIsDeterministic() {
        CompileResult a = compiler.compile(grid(WORKED), registry.wand("runemagic:brass"));
        CompileResult b = new SpellCompiler(registry).compile(grid(WORKED), registry.wand("runemagic:brass"));
        assertEquals(a, b);
        a = compiler.compile(grid(WORKED), brief());
        b = new SpellCompiler(registry).compile(grid(WORKED), brief());
        assertEquals(a, b);
    }

    /** The three grids the scripted client smoke test (client/SmokeTest) builds on an andesite wand. */
    @Test
    void smokeTestGrids() {
        WandSpec andesite = registry.wand("runemagic:andesite");
        CompileResult fire = compiler.compile(grid(SMOKE_FIRE), andesite);
        assertTrue(fire.ok(), () -> fire.errors().toString());
        CompileResult onHit = compiler.compile(grid(SMOKE_ON_HIT), andesite);
        assertTrue(onHit.ok(), () -> onHit.errors().toString());
        assertEquals("runemagic:cone", onHit.spell().effects().get(0).triggers().get(0).stage().effects().get(0).shapeId());
        WandSpec small = new WandSpec(andesite.id(), andesite.name(), andesite.width(), andesite.height(), andesite.core(),
                andesite.rpm(), 30, andesite.manaCapacity(), andesite.damageCap(), andesite.traits(), andesite.slots());
        CompileResult over = compiler.compile(grid(SMOKE_OVER), small);
        assertEquals(List.of(SpellError.Code.OVER_CAPACITY), codes(over), () -> over.errors().toString());
    }

    static final String SMOKE_FIRE = ". core .\n. point .\n. fire .\n. . .\n. . .\n. . .";
    static final String SMOKE_ON_HIT = ". core .\n. point .\n. fire .\n. on_hit .\n. cone .\n. storm .";
    static final String SMOKE_OVER = ". core .\n. point .\n. fire .\n. . .\n. . .\n. . .";
}
