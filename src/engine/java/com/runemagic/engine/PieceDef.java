package com.runemagic.engine;

import java.util.Map;

/**
 * One kind of grid piece, loaded from {@code data/<ns>/rune/<id>.json}.
 *
 * @param id       namespaced id, e.g. {@code runemagic:fire}
 * @param name     display name used in messages
 * @param kind     structural role on the gear train
 * @param family   rune family (null for shafts and large cogs)
 * @param stress   stress cost of one piece (stacked elements/modifiers grow by the stacking rule)
 * @param ratio    speed factor applied to everything this piece drives (large cogs: 0.5 or 2; else 1)
 * @param stats    shape stats (Shape runes)
 * @param cw       element stats when turning clockwise
 * @param ccw      element stats when turning counter-clockwise
 * @param trigger  trigger type for Trigger runes, e.g. {@code on_hit}
 * @param multiply modifier: stat -> fraction added per unit of stacked strength (x(1 + f * n^0.75))
 * @param add      modifier: stat -> amount added per unit of stacked strength
 */
public record PieceDef(
        String id,
        String name,
        Kind kind,
        Family family,
        double stress,
        double ratio,
        Map<String, StatCurve> stats,
        Map<String, StatCurve> cw,
        Map<String, StatCurve> ccw,
        String trigger,
        Map<String, Double> multiply,
        Map<String, Double> add) {

    public enum Kind { CORE, SHAFT, LARGE_COG, RUNE }

    public enum Family { ELEMENT, SHAPE, TRIGGER, MODIFIER }

    public PieceDef {
        stats = Map.copyOf(stats);
        cw = Map.copyOf(cw);
        ccw = Map.copyOf(ccw);
        multiply = Map.copyOf(multiply);
        add = Map.copyOf(add);
    }

    /** Cogs mesh with each other and reverse direction; shafts never reverse. */
    public boolean isGear() {
        return kind != Kind.SHAFT;
    }

    public boolean is(Family f) {
        return kind == Kind.RUNE && family == f;
    }

    /** Identical elements and modifiers stack within one effect. */
    public boolean stacks() {
        return is(Family.ELEMENT) || is(Family.MODIFIER);
    }

    /** A modifier with clockwise / counter-clockwise stats (Uplift): its direction picks what it does, like an element's. */
    public boolean hasPolarity() {
        return is(Family.MODIFIER) && !(cw.isEmpty() && ccw.isEmpty());
    }

    /** Whether its tooltip says what each direction does: elements, and a trigger that reads its direction (Escapement). */
    public boolean readsDirection() {
        return is(Family.ELEMENT) || is(Family.TRIGGER) && !(cw.isEmpty() && ccw.isEmpty());
    }

    public Map<String, StatCurve> polarityStats(Direction d) {
        return d == Direction.CW ? cw : ccw;
    }
}
