package com.runemagic.engine;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Slot masks: spine-and-branches wands whose walls take nothing and mesh with nothing. */
class MaskTest {

    static RuneRegistry registry;
    static SpellCompiler compiler;

    @BeforeAll
    static void load() throws IOException {
        registry = RegistryJson.loadDataDirectory(Path.of("src/main/resources/data"));
        compiler = new SpellCompiler(registry);
    }

    /** 3 wide, 4 tall: core on top with two prongs, a spine, one cross branch, a wall on each side of row 2. */
    static final List<String> SPINE = List.of("#C#", "###", ".#.", "###");

    static WandSpec spine(int capacity) {
        return new WandSpec("test:spine", "Spine", 3, 4, new Cell(0, 1), 32, capacity, 1000, 0, WandTraits.PLAIN,
                WandSpec.parseSlots(SPINE, 3, 4));
    }

    static Grid grid(String text) {
        return Grid.parse(text, "runemagic");
    }

    static List<SpellError.Code> codes(CompileResult r) {
        return r.errors().stream().map(SpellError::code).toList();
    }

    @Test
    void slotsParseAndCount() {
        WandSpec w = spine(256);
        assertEquals(10, w.slotCount());
        assertTrue(w.masked());
        assertTrue(w.isSlot(new Cell(0, 0)));
        assertFalse(w.isSlot(new Cell(2, 0)));
        assertFalse(w.isSlot(new Cell(2, 2)));
        assertFalse(w.isSlot(new Cell(4, 1)), "outside the rectangle");
        WandSpec plain = new WandSpec("test:plain", "Plain", 3, 3, new Cell(0, 0), 32, 256, 1000);
        assertFalse(plain.masked());
        assertEquals(9, plain.slotCount());
        assertTrue(plain.isSlot(new Cell(2, 2)));
    }

    @Test
    void badMasksAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> WandSpec.parseSlots(List.of("#C#", "##"), 3, 2), "short row");
        assertThrows(IllegalArgumentException.class, () -> WandSpec.parseSlots(List.of("#C#"), 3, 2), "missing row");
        assertThrows(IllegalArgumentException.class, () -> WandSpec.parseSlots(List.of("#x#"), 3, 1), "unknown mark");
        Set<Cell> noCore = WandSpec.parseSlots(List.of("#.#", "###"), 3, 2);
        assertThrows(IllegalArgumentException.class, () -> new WandSpec("t:w", "W", 3, 2, new Cell(0, 1), 32, 256, 1000, 0,
                WandTraits.PLAIN, noCore), "core on a wall");
        Set<Cell> island = WandSpec.parseSlots(List.of("#C.", "...", "..#"), 3, 3);
        assertThrows(IllegalArgumentException.class, () -> new WandSpec("t:w", "W", 3, 3, new Cell(0, 1), 32, 256, 1000, 0,
                WandTraits.PLAIN, island), "slot cut off from the core");
    }

    @Test
    void aRuneOnAWallIsAnErrorAtThatCell() {
        CompileResult r = compiler.compile(grid("""
                . core .
                . point .
                fire . .
                . . .
                """), spine(256));
        assertEquals(List.of(SpellError.Code.WALL), codes(r));
        assertEquals(new Cell(2, 0), r.errors().get(0).cell());
        assertFalse(r.ok());
    }

    @Test
    void driveRunsDownTheSpineAndOutAlongTheBranch() {
        CompileResult r = compiler.compile(grid("""
                . core .
                . shaft .
                . point .
                fire storm frost
                """), spine(256));
        assertTrue(r.ok(), r.errors().toString());
        // core CW -> shaft keeps CW -> point CW; point meshes Storm (CCW), Storm meshes Fire and Frost (CW)
        assertEquals(Direction.CW, r.rotations().get(new Cell(2, 1)).direction());
        assertEquals(Direction.CCW, r.rotations().get(new Cell(3, 1)).direction());
        assertEquals(Direction.CW, r.rotations().get(new Cell(3, 0)).direction());
        assertEquals(Direction.CW, r.rotations().get(new Cell(3, 2)).direction());
        assertEquals(new Cell(3, 1), r.rotations().get(new Cell(3, 0)).parent());
    }

    @Test
    void jamsStillHappenBetweenNeighbouringSlots() {
        // The prong left of the core turns at 32 RPM; the Point under it is driven at 64 by the large cog.
        CompileResult r = compiler.compile(grid("""
                point core .
                fire large_cog_double .
                . . .
                . . .
                """), spine(256));
        assertTrue(codes(r).contains(SpellError.Code.JAM_SPEED), r.errors().toString());
    }

    @Test
    void sameGridSameSpellWithAndWithoutTheMask() {
        Grid g = grid("""
                . core .
                . point .
                . fire .
                frost sphere fire
                """);
        WandSpec masked = spine(256);
        WandSpec plain = new WandSpec("test:spine", "Spine", 3, 4, new Cell(0, 1), 32, 256, 1000);
        CompileResult a = compiler.compile(g, masked), b = compiler.compile(g, plain);
        assertTrue(a.ok(), a.errors().toString());
        assertEquals(b.spell(), a.spell());
        assertEquals(b.stress(), a.stress());
    }

    @Test
    void serverRefusesALayoutWithARuneOnAWall() {
        WandSpec w = spine(256);
        Grid onWall = grid("""
                . core .
                . point .
                . fire storm
                . . .
                """);
        assertFalse(w.fits(onWall));
        assertEquals(List.of(new Cell(2, 2)), w.misplaced(onWall));
        Grid ok = onWall.with(new Cell(2, 2), null);
        assertTrue(w.fits(ok));
        assertFalse(w.fits(Grid.empty(4, 4)), "wrong size");
        // a maskless wand takes anything of its size
        assertTrue(new WandSpec("t:w", "W", 3, 4, new Cell(0, 1), 32, 256, 1000).fits(onWall));
    }

    @Test
    void wandFilesCarryTheirSlots() {
        WandSpec w = RegistryJson.parseWand("test:w", new StringReader("""
                {"width": 3, "height": 4, "core": {"row": 0, "col": 1}, "rpm": 32, "capacity": 256, "mana_capacity": 1000,
                 "slots": ["# C #", "# # #", ". # .", "# # #"]}
                """));
        assertEquals(spine(256).slots(), w.slots());
        WandSpec none = RegistryJson.parseWand("test:w", new StringReader("""
                {"width": 3, "height": 3, "core": {"row": 0, "col": 0}, "rpm": 32, "capacity": 256, "mana_capacity": 1000}
                """));
        assertNull(none.slots(), "no slots key: the whole rectangle, as before");
    }

    @Test
    void everyShippedWandIsASpine() {
        for (WandSpec w : registry.wands().values()) {
            assertTrue(w.masked(), w.id() + " has no slot mask");
            int mid = w.width() / 2;
            for (int r = 0; r < w.height(); r++) {
                if (r != w.core().row()) assertTrue(w.isSlot(new Cell(r, mid)) || r > lastSpineRow(w), w.id() + ": spine broken at row " + (r + 1));
            }
            assertEquals(mid, w.core().col(), w.id() + ": core off the spine");
        }
    }

    private static int lastSpineRow(WandSpec w) {
        int last = -1;
        for (int r = 0; r < w.height(); r++) if (w.isSlot(new Cell(r, w.width() / 2))) last = r;
        return last;
    }
}
