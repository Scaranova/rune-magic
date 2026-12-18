package com.runemagic.engine;

import java.util.List;
import java.util.Map;

/** The compiled spell tree. Stats are final numbers; the game side only maps them to entity effects. */
public final class Spell {

    private Spell() {
    }

    /**
     * What turns together: the core's stage casts at once, a trigger's stage when the trigger fires.
     * Effects in one stage are simultaneous (branches).
     */
    public record Stage(Cell origin, List<Effect> effects) {
        public Stage {
            effects = List.copyOf(effects);
        }
    }

    /**
     * One Shape rune with the Elements, Modifiers and Triggers that follow it (until the next Shape or Trigger).
     * {@link #stats} holds the shape's stats and what its modifiers add ({@code projectiles}, {@code echo_strength},
     * {@code echo_delay_ticks}).
     */
    public record Effect(Cell cell, String shapeId, double rpm, Map<String, Double> stats, List<ElementEffect> elements,
                         List<Trigger> triggers, List<Synergy.Active> synergies) {
        public Effect {
            stats = Map.copyOf(stats);
            elements = List.copyOf(elements);
            triggers = List.copyOf(triggers);
            synergies = List.copyOf(synergies);
        }

        public Effect(Cell cell, String shapeId, double rpm, Map<String, Double> stats, List<ElementEffect> elements, List<Trigger> triggers) {
            this(cell, shapeId, rpm, stats, elements, triggers, List.of());
        }

        public double stat(String key, double def) {
            return stats.getOrDefault(key, def);
        }
    }

    /**
     * Identical elements (same rune, same direction) in one effect, stacked.
     *
     * @param strength n^0.75, already applied to {@link #stats}
     * @param stats    per-instance stats at each rune's own RPM, averaged, times strength, then modifiers
     * @param rpm      average RPM of the stacked runes (reactions use it)
     */
    public record ElementEffect(String elementId, Direction polarity, int count, double strength,
                                Map<String, Double> stats, List<Cell> cells, double rpm) {
        public ElementEffect {
            stats = Map.copyOf(stats);
            cells = List.copyOf(cells);
        }

        public ElementEffect(String elementId, Direction polarity, int count, double strength, Map<String, Double> stats,
                             List<Cell> cells) {
            this(elementId, polarity, count, strength, stats, cells, 32);
        }
    }

    /**
     * A clutch: its stage runs when {@link #type} fires (on_hit, after_delay, on_expiry, on_redstone) on the owning
     * effect. {@link #stats} are the trigger's own (after_delay: {@code delay_ticks}), with the owning effect's
     * modifiers applied (Duration lengthens the delay).
     */
    public record Trigger(Cell cell, String triggerId, String type, Stage stage, Map<String, Double> stats) {
        public Trigger {
            stats = Map.copyOf(stats);
        }

        public Trigger(Cell cell, String triggerId, String type, Stage stage) {
            this(cell, triggerId, type, stage, Map.of());
        }

        public double stat(String key, double def) {
            return stats.getOrDefault(key, def);
        }
    }
}
