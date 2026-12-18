package com.runemagic.engine;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** Moves several runes of a grid at once, keeping their places relative to each other and their polish. */
public final class GridMove {

    private GridMove() {
    }

    /**
     * The grid with the runes of {@code cells} moved by so many rows and columns, or null if one of them would leave the
     * wand, land on the core or land on a rune that stays. All of them move or none does.
     */
    public static Grid move(Grid grid, WandSpec wand, Collection<Cell> cells, int rows, int cols) {
        Set<Cell> moving = runes(grid, wand, cells);
        Grid out = without(grid, wand, moving);
        for (Cell from : moving) {
            Cell to = from.offset(rows, cols);
            if (!grid.contains(to) || !wand.isSlot(to) || to.equals(wand.core()) || out.get(to) != null) return null;
            out = out.with(to, grid.get(from), grid.isPolished(from));
        }
        return out;
    }

    /** The grid without the runes of these cells. */
    public static Grid without(Grid grid, WandSpec wand, Collection<Cell> cells) {
        Grid out = grid;
        for (Cell c : runes(grid, wand, cells)) out = out.with(c, null);
        return out;
    }

    /** Those of the cells that hold a rune; the core is not one. */
    public static Set<Cell> runes(Grid grid, WandSpec wand, Collection<Cell> cells) {
        Set<Cell> out = new HashSet<>();
        for (Cell c : cells) if (grid.get(c) != null && !c.equals(wand.core())) out.add(c);
        return out;
    }
}
