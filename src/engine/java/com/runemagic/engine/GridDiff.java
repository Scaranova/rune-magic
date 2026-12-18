package com.runemagic.engine;

import java.util.Map;
import java.util.TreeMap;

/** Runes a grid edit consumes from (positive) or returns to (negative) the player's inventory. */
public final class GridDiff {

    private static final String POLISHED = "#polished";

    private GridDiff() {
    }

    /** What one kind of rune is counted under: the piece id, marked if the rune is polished. */
    public static String key(String pieceId, boolean polished) {
        return polished ? pieceId + POLISHED : pieceId;
    }

    public static String pieceId(String key) {
        return isPolished(key) ? key.substring(0, key.length() - POLISHED.length()) : key;
    }

    public static boolean isPolished(String key) {
        return key.endsWith(POLISHED);
    }

    /** Count of each rune {@link #key} in {@code to} minus in {@code from}; the core and zero entries are left out. */
    public static Map<String, Integer> delta(Grid from, Grid to) {
        Map<String, Integer> out = new TreeMap<>();
        count(out, to, 1);
        count(out, from, -1);
        out.values().removeIf(v -> v == 0);
        return out;
    }

    /** Runes short, by {@link #key}, for editing {@code from} into {@code to} with {@code held} in the inventory. */
    public static Map<String, Integer> missing(Grid from, Grid to, java.util.function.ToIntFunction<String> held) {
        Map<String, Integer> out = new TreeMap<>();
        delta(from, to).forEach((key, n) -> {
            if (n > 0 && n > held.applyAsInt(key)) out.put(key, n - held.applyAsInt(key));
        });
        return out;
    }

    private static void count(Map<String, Integer> out, Grid grid, int sign) {
        for (int i = 0; i < grid.cells().size(); i++) {
            String id = grid.cells().get(i);
            if (id != null && !id.equals(Grid.CORE_ID)) out.merge(key(id, grid.polished().contains(i)), sign, Integer::sum);
        }
    }
}
