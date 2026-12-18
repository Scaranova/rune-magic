package com.runemagic.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * A wand's gear box, loaded from {@code data/<ns>/wand/<id>.json}.
 *
 * @param core         fixed core cell; turns clockwise at {@code rpm}
 * @param capacity     stress capacity: a spell above it does not cast
 * @param manaCapacity size of the wand's mana reserve, in units drained by {@link SpellRules#manaCost}
 * @param damageCap    most damage one cast deals to one target, before the PvP cap; 0 = the server's fallback
 * @param traits       delivery and shape readings (docs/WANDS.md)
 * @param slots        the cells that take a rune (the core included), or null for the whole width x height
 *                     rectangle. Every other cell is a wall: nothing goes there and nothing meshes through it.
 */
public record WandSpec(String id, String name, int width, int height, Cell core, double rpm, int capacity,
                       int manaCapacity, double damageCap, WandTraits traits, Set<Cell> slots) {

    public WandSpec {
        if (width < 1 || height < 1) throw new IllegalArgumentException(id + ": grid must be at least 1x1");
        if (core.row() < 0 || core.row() >= height || core.col() < 0 || core.col() >= width)
            throw new IllegalArgumentException(id + ": core " + core + " is outside the " + width + "x" + height + " grid");
        if (rpm <= 0 || capacity <= 0 || manaCapacity <= 0)
            throw new IllegalArgumentException(id + ": rpm, capacity and mana capacity must be positive");
        if (damageCap < 0) throw new IllegalArgumentException(id + ": damage_cap must be >= 0");
        if (traits == null) traits = WandTraits.PLAIN;
        if (slots != null) {
            slots = Collections.unmodifiableSet(new TreeSet<>(slots));
            for (Cell c : slots) {
                if (c.row() < 0 || c.row() >= height || c.col() < 0 || c.col() >= width)
                    throw new IllegalArgumentException(id + ": slot " + c + " is outside the " + width + "x" + height + " grid");
            }
            if (!slots.contains(core)) throw new IllegalArgumentException(id + ": the core " + core + " must be a slot");
            Set<Cell> reached = reachable(slots, core);
            for (Cell c : slots) {
                if (!reached.contains(c))
                    throw new IllegalArgumentException(id + ": slot " + c + " cannot be reached from the core");
            }
        }
    }

    /** A wand with every cell of its rectangle a slot. */
    public WandSpec(String id, String name, int width, int height, Cell core, double rpm, int capacity,
                    int manaCapacity, double damageCap, WandTraits traits) {
        this(id, name, width, height, core, rpm, capacity, manaCapacity, damageCap, traits, null);
    }

    /** A plain wand without a damage cap of its own. */
    public WandSpec(String id, String name, int width, int height, Cell core, double rpm, int capacity, int manaCapacity) {
        this(id, name, width, height, core, rpm, capacity, manaCapacity, 0, WandTraits.PLAIN, null);
    }

    /** Glyph material, {@code andesite} or {@code brass} (from the traits). */
    public String material() {
        return traits.material();
    }

    /** Brass-class wands are the only ones whose massive casts play a cinematic. */
    public boolean brassClass() {
        return "brass".equals(traits.material());
    }

    /** True if the cell is inside the rectangle and takes a rune (or is the core). */
    public boolean isSlot(Cell c) {
        if (c.row() < 0 || c.row() >= height || c.col() < 0 || c.col() >= width) return false;
        return slots == null || slots.contains(c);
    }

    /** True if some cells of the rectangle are walls. */
    public boolean masked() {
        return slots != null && slots.size() < width * height;
    }

    /** Cells that take a rune, the core included. */
    public int slotCount() {
        return slots == null ? width * height : slots.size();
    }

    /**
     * Cells of {@code grid} holding something on a wall of this wand, in reading order. Empty when every piece sits
     * on a slot. The server refuses a layout for which this is not empty.
     */
    public List<Cell> misplaced(Grid grid) {
        List<Cell> out = new ArrayList<>();
        for (int r = 0; r < grid.height(); r++) {
            for (int c = 0; c < grid.width(); c++) {
                Cell cell = new Cell(r, c);
                if (grid.get(cell) != null && !isSlot(cell)) out.add(cell);
            }
        }
        return out;
    }

    /** True if the grid has this wand's size and nothing sits on a wall. */
    public boolean fits(Grid grid) {
        return grid.width() == width && grid.height() == height && misplaced(grid).isEmpty();
    }

    /**
     * Parses the {@code slots} rows of a wand file: one string per grid row, one character per cell (spaces are
     * ignored), {@code #} or {@code C} for a slot, {@code .} for a wall.
     */
    public static Set<Cell> parseSlots(List<String> rows, int width, int height) {
        if (rows.size() != height) throw new IllegalArgumentException("slots need " + height + " rows, got " + rows.size());
        Set<Cell> out = new TreeSet<>();
        for (int r = 0; r < rows.size(); r++) {
            String row = rows.get(r).replace(" ", "");
            if (row.length() != width)
                throw new IllegalArgumentException("slots row " + (r + 1) + " needs " + width + " cells, got " + row.length());
            for (int c = 0; c < width; c++) {
                char ch = row.charAt(c);
                if (ch == '#' || ch == 'C') out.add(new Cell(r, c));
                else if (ch != '.') throw new IllegalArgumentException("slots row " + (r + 1) + ": '" + ch + "' is not #, C or .");
            }
        }
        return out;
    }

    private static Set<Cell> reachable(Set<Cell> slots, Cell from) {
        Set<Cell> seen = new HashSet<>();
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        seen.add(from);
        queue.add(from);
        while (!queue.isEmpty()) {
            Cell u = queue.poll();
            for (Cell v : List.of(u.offset(-1, 0), u.offset(0, 1), u.offset(1, 0), u.offset(0, -1))) {
                if (slots.contains(v) && seen.add(v)) queue.add(v);
            }
        }
        return seen;
    }
}
