package com.runemagic.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the player placed: a plain value (piece id per cell, null = empty), row-major.
 * The core cell may hold {@link #CORE_ID} or nothing; the wand decides where the core is.
 * This is all the server receives from a client: every number is recomputed from it.
 */
public record Grid(int width, int height, List<String> cells, Set<Integer> polished) {

    public static final String CORE_ID = "runemagic:core";

    public Grid {
        if (width < 1 || height < 1) throw new IllegalArgumentException("grid must be at least 1x1");
        if (cells.size() != width * height)
            throw new IllegalArgumentException("grid " + width + "x" + height + " needs " + width * height + " cells, got " + cells.size());
        cells = Collections.unmodifiableList(new ArrayList<>(cells));
        polished = Collections.unmodifiableSet(new TreeSet<>(polished));
        for (int i : polished) {
            if (i < 0 || i >= cells.size() || cells.get(i) == null || cells.get(i).equals(CORE_ID))
                throw new IllegalArgumentException("cell " + i + " holds no rune to be polished");
        }
    }

    /** A grid with no polished runes. */
    public Grid(int width, int height, List<String> cells) {
        this(width, height, cells, Set.of());
    }

    public boolean isPolished(Cell c) {
        return contains(c) && polished.contains(c.row() * width + c.col());
    }

    public static Grid empty(int width, int height) {
        return new Grid(width, height, Arrays.asList(new String[width * height]));
    }

    public boolean contains(Cell c) {
        return c.row() >= 0 && c.row() < height && c.col() >= 0 && c.col() < width;
    }

    public String get(Cell c) {
        return contains(c) ? cells.get(c.row() * width + c.col()) : null;
    }

    /** This grid with an unpolished {@code id} (or nothing, if null) in the cell. */
    public Grid with(Cell c, String id) {
        return with(c, id, false);
    }

    public Grid with(Cell c, String id, boolean polish) {
        if (!contains(c)) throw new IllegalArgumentException(c + " is outside the grid");
        List<String> copy = new ArrayList<>(cells);
        int i = c.row() * width + c.col();
        copy.set(i, id);
        Set<Integer> flags = new TreeSet<>(polished);
        if (polish) flags.add(i);
        else flags.remove(i);
        return new Grid(width, height, copy, flags);
    }

    /**
     * Text form, one row per line, cells separated by spaces, {@code .} for empty, {@code core} for the core.
     * Ids without a namespace get {@code defaultNamespace}. Example: {@code "core cone fire shaft\n. . . fire"}.
     */
    public static Grid parse(String text, String defaultNamespace) {
        List<String[]> rows = new ArrayList<>();
        for (String line : text.strip().split("\\R")) {
            String t = line.strip();
            if (!t.isEmpty()) rows.add(t.split("\\s+"));
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("empty grid text");
        int width = rows.get(0).length;
        List<String> cells = new ArrayList<>();
        for (String[] row : rows) {
            if (row.length != width) throw new IllegalArgumentException("ragged grid text: rows must have " + width + " cells");
            for (String token : row) {
                if (token.equals(".")) cells.add(null);
                else if (token.equals("core")) cells.add(CORE_ID);
                else cells.add(token.contains(":") ? token : defaultNamespace + ":" + token);
            }
        }
        return new Grid(width, rows.size(), cells);
    }
}
