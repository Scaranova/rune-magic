package com.runemagic.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Applies a wand's numbers to a copy of the rune registry (same rules as docs/WANDS.md). */
public final class WandReadings {

    private WandReadings() {
    }

    /**
     * @param reading true: shape readings and delivery stats too; false: only the element factors
     */
    public static RuneRegistry derive(RuneRegistry base, WandTraits w, boolean reading) {
        RuneRegistry.Builder b = RuneRegistry.builder()
                .rules(reading ? base.rules().withOvercharge(shared(base.rules().overcharge(), w)) : base.rules());
        base.wands().values().forEach(b::wand);
        for (Synergy s : base.synergies().values()) {
            b.synergy(reading ? new Synergy(s.id(), s.name(), s.a(), s.b(), shared(s.multiply(), w), s.add(), s.description()) : s);
        }
        for (PieceDef p : base.pieces().values()) {
            Map<String, StatCurve> st = new LinkedHashMap<>(p.stats());
            Map<String, StatCurve> cw = scale(p.cw(), w.elementMultiply()), ccw = scale(p.ccw(), w.elementMultiply());
            Map<String, Double> mul = p.multiply();
            if (reading && p.is(PieceDef.Family.SHAPE)) {
                st = scale(st, w.shapeMultiply().getOrDefault(p.id(), Map.of()));
                st.putAll(w.deliveryStats());
                st.putAll(w.shapeStats().getOrDefault(p.id(), Map.of()));
            }
            if (reading && p.is(PieceDef.Family.MODIFIER)) {
                mul = shared(mul, w);
            }
            b.piece(new PieceDef(p.id(), p.name(), p.kind(), p.family(), p.stress(), p.ratio(), st, cw, ccw, p.trigger(),
                    mul, p.add()));
        }
        return b.build();
    }

    /** The fractions with those the wand's delivery stats share: what lengthens range also lengthens an Artillery's throw. */
    private static Map<String, Double> shared(Map<String, Double> fractions, WandTraits w) {
        Map<String, Double> out = new HashMap<>(fractions);
        w.deliveryScales().forEach((stat, with) -> {
            Double q = fractions.get(with);
            if (q != null) out.put(stat, q);
        });
        return out;
    }

    private static Map<String, StatCurve> scale(Map<String, StatCurve> curves, Map<String, Double> factors) {
        Map<String, StatCurve> out = new LinkedHashMap<>();
        curves.forEach((k, c) -> {
            // Uplift's impact and a Gravity Well's crush are damage: they take the wand's damage factor (the Mender's 0.6)
            Double f = factors.get((k.equals("impact") || k.equals("crush")) && !factors.containsKey(k) ? "damage" : k);
            out.put(k, f == null ? c : new StatCurve(c.base() * f, c.exponent()));
        });
        return out;
    }

    /** The core's effects as read by the wand, every triggered stage as on a plain wand (same structure in both). */
    public static Spell.Stage coreStageOnly(Spell.Stage read, Spell.Stage plain) {
        List<Spell.Effect> out = new ArrayList<>();
        for (int i = 0; i < read.effects().size(); i++) {
            Spell.Effect r = read.effects().get(i), p = plain.effects().get(i);
            out.add(new Spell.Effect(r.cell(), r.shapeId(), r.rpm(), r.stats(), r.elements(), p.triggers(), r.synergies()));
        }
        return new Spell.Stage(read.origin(), out);
    }
}
