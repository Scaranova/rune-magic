package com.runemagic.engine;

import java.util.List;
import java.util.Map;

/**
 * Outcome of compiling a grid; also feeds the live preview, so rotations and stress are filled even on failure.
 *
 * @param rotations    every piece the core drives, in traversal order
 * @param stress       total stress (rounded up) of the connected pieces
 * @param breakingCell first cell, in traversal order, where cumulative stress passes the capacity; null if within
 * @param manaCost     mana one cast drains
 * @param spell        the spell tree, null unless {@link #ok()}
 */
public record CompileResult(List<SpellError> errors, Map<Cell, Rotation> rotations, int stress, int capacity,
                            Cell breakingCell, int manaCost, Spell.Stage spell) {

    public CompileResult {
        errors = List.copyOf(errors);
        rotations = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(rotations));
    }

    public boolean ok() {
        return errors.isEmpty();
    }

    /** RPM of the slowest turning piece, core included; 0 if nothing turns. */
    public double slowestRpm() {
        return rotations.values().stream().mapToDouble(Rotation::rpm).min().orElse(0);
    }

    /** Ticks the cast charges before it is ready; {@code flagged}: the grid is a massive template. */
    public int castTicks(SpellRules rules, WandSpec wand, boolean flagged) {
        boolean massive = flagged || rules.isMassive(stress, capacity);
        double slower = rules.isOvercharged(stress, capacity) ? rules.overchargeCastTime() : 1;
        return (int) Math.round(rules.castTime().seconds(stress, massive, wand.traits().castTimeMult()) * slower * 20);
    }

    /** Ticks to wait after this cast, where an ordinary one waits {@code base}; an Escapement's burst from the wand ends first. */
    public int cooldownTicks(SpellRules rules, int base) {
        int rest = rules.isOvercharged(stress, capacity) ? (int) Math.round(base * rules.overchargeCooldown()) : base;
        // the overcharge's extra wait comes on top of a burst too
        return spell == null ? rest : Math.max(base, Escapement.burst(spell)) + rest - base;
    }

    /** How a piece turns. {@code parent} is the piece that drives it (null for the core). */
    public record Rotation(Cell cell, String pieceId, double rpm, Direction direction, Cell parent, Cell stage) {
    }
}
