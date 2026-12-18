package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PolishTest {

    private static final String POINT = "t:point", FIRE = "t:fire";

    private static RuneRegistry registry(SpellRules rules) {
        return RuneRegistry.builder()
                .piece(RegistryJson.parsePiece(POINT, json("point")))
                .piece(RegistryJson.parsePiece(FIRE, json("fire")))
                .rules(rules)
                .build();
    }

    private static StringReader json(String rune) {
        try {
            return new StringReader(java.nio.file.Files.readString(
                    java.nio.file.Path.of("src/main/resources/data/runemagic/rune/" + rune + ".json")));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static final WandSpec WAND = RegistryJson.parseWand("t:wand", andesite());

    private static StringReader andesite() {
        try {
            return new StringReader(java.nio.file.Files.readString(
                    java.nio.file.Path.of("src/main/resources/data/runemagic/wand/andesite.json")));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Index of row r, col c on the andesite wand (3 wide, 6 tall, core on top of the spine). */
    private static int at(int r, int c) {
        return r * 3 + c;
    }

    private static final int CORE = at(0, 1), P = at(1, 1), F = at(2, 1), F2 = at(3, 1);

    private static List<String> cells(int... fires) {
        List<String> cells = new java.util.ArrayList<>(java.util.Collections.nCopies(18, (String) null));
        cells.set(CORE, Grid.CORE_ID);
        cells.set(P, POINT);
        for (int f : fires) cells.set(f, FIRE);
        return cells;
    }

    private static Grid grid(Integer... polished) {
        return new Grid(3, 6, cells(F), Set.of(polished));
    }

    private static CompileResult compile(Grid g) {
        CompileResult r = new SpellCompiler(registry(SpellRules.DEFAULT)).compile(g, WAND);
        assertTrue(r.ok(), () -> r.errors().toString());
        return r;
    }

    @Test
    void plainRunesPayFullStress() {
        assertEquals(34, compile(grid()).stress());
        assertEquals(9, compile(grid()).manaCost());
    }

    @Test
    void polishedRunesPayFourFifths() {
        assertEquals(28, compile(grid(P, F)).stress());
        assertEquals(7, compile(grid(P, F)).manaCost());
    }

    @Test
    void onlyThePolishedRuneIsDiscounted() {
        assertEquals(32, compile(grid(P)).stress());
        assertEquals(30, compile(grid(F)).stress());
    }

    @Test
    void polishChangesStressNotTheSpell() {
        assertEquals(compile(grid()).spell(), compile(grid(P, F)).spell());
    }

    @Test
    void mixedStackDiscountsOnlyThePolishedMember() {
        List<String> cells = cells(F, F2);
        CompileResult plain = compile(new Grid(3, 6, cells));
        CompileResult mixed = compile(new Grid(3, 6, cells, Set.of(F2)));
        assertTrue(mixed.stress() < plain.stress());
        assertTrue(mixed.stress() > compile(new Grid(3, 6, cells, Set.of(F, F2))).stress());
    }

    @Test
    void multiplierComesFromJson() {
        SpellRules half = RegistryJson.parseRules(new StringReader("{\"polished_stress_mult\": 0.5}"));
        assertEquals(17, new SpellCompiler(registry(half)).compile(grid(P, F), WAND).stress());
        assertThrows(RuntimeException.class, () -> RegistryJson.parseRules(new StringReader("{\"polished_stress_mult\": 0}")));
    }

    @Test
    void diffCountsPolishedRunesApart() {
        assertEquals(Map.of(FIRE, -1, GridDiff.key(FIRE, true), 1), GridDiff.delta(grid(), grid(F)));
        assertEquals(Map.of(), GridDiff.delta(grid(P, F), grid(P, F)));
    }

    @Test
    void onlyARuneCanBePolished() {
        assertThrows(IllegalArgumentException.class, () -> grid(CORE));
        assertThrows(IllegalArgumentException.class, () -> grid(at(1, 0)));
        assertThrows(IllegalArgumentException.class, () -> grid(99));
    }
}
