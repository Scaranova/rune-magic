package com.runemagic.engine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GridMoveTest {

    /** Three wide, four high, the bottom corners are walls. */
    private static final WandSpec WAND = new WandSpec("t:t", "t", 3, 4, new Cell(0, 1), 32, 256, 1000, 0, WandTraits.PLAIN,
            WandSpec.parseSlots(List.of("###", "###", "###", ".#."), 3, 4));
    private static final Grid GRID = Grid.parse(". core .\n. a b\n. c .\n. . .", "t").with(new Cell(1, 2), "t:b", true);
    private static final List<Cell> AB = List.of(new Cell(1, 1), new Cell(1, 2));

    @Test
    void runesMoveTogetherOntoEachOthersOldPlacesAndKeepTheirPolish() {
        Grid g = GridMove.move(GRID, WAND, AB, 0, -1);
        assertNotNull(g);
        assertEquals("t:a", g.get(new Cell(1, 0)));
        assertEquals("t:b", g.get(new Cell(1, 1)));
        assertTrue(g.isPolished(new Cell(1, 1)));
        assertFalse(g.isPolished(new Cell(1, 2)));
        assertNull(g.get(new Cell(1, 2)));
        assertEquals("t:c", g.get(new Cell(2, 1)), "the others stay");
        assertTrue(GridDiff.delta(GRID, g).values().stream().allMatch(n -> n == 0), "no rune is made or lost");
    }

    @Test
    void allMoveOrNone() {
        assertNull(GridMove.move(GRID, WAND, AB, 1, 0), "onto a rune that stays");
        assertNull(GridMove.move(GRID, WAND, AB, -1, 0), "onto the core");
        assertNull(GridMove.move(GRID, WAND, AB, 0, 1), "out of the grid");
        assertNull(GridMove.move(GRID, WAND, AB, 2, 0), "into a wall");
    }

    @Test
    void theCoreAndEmptySlotsAreNeverCarried() {
        List<Cell> all = List.of(new Cell(0, 0), new Cell(0, 1), new Cell(1, 1), new Cell(1, 2), new Cell(2, 1));
        assertEquals(3, GridMove.runes(GRID, WAND, all).size());
        Grid g = GridMove.without(GRID, WAND, all);
        assertNull(g.get(new Cell(1, 1)));
        assertEquals(Grid.CORE_ID, g.get(new Cell(0, 1)));
    }
}
