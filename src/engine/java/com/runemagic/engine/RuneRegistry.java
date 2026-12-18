package com.runemagic.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable set of piece definitions, wands and rules. Built from datapack JSON; no static state. */
public final class RuneRegistry {

    /** The implicit core piece: a gear, no stress, ratio 1. */
    public static final PieceDef CORE = new PieceDef(Grid.CORE_ID, "Core", PieceDef.Kind.CORE, null, 0, 1,
            Map.of(), Map.of(), Map.of(), null, Map.of(), Map.of());

    private final Map<String, PieceDef> pieces;
    private final Map<String, WandSpec> wands;
    private final SpellRules rules;
    private final Map<String, Synergy> synergies;

    private RuneRegistry(Map<String, PieceDef> pieces, Map<String, WandSpec> wands, SpellRules rules,
                         Map<String, Synergy> synergies) {
        this.pieces = Collections.unmodifiableMap(new LinkedHashMap<>(pieces));
        this.wands = Collections.unmodifiableMap(new LinkedHashMap<>(wands));
        this.rules = rules;
        this.synergies = Collections.unmodifiableMap(new LinkedHashMap<>(synergies));
    }

    public Map<String, Synergy> synergies() {
        return synergies;
    }

    public PieceDef piece(String id) {
        return pieces.get(id);
    }

    public Map<String, PieceDef> pieces() {
        return pieces;
    }

    public WandSpec wand(String id) {
        return wands.get(id);
    }

    public Map<String, WandSpec> wands() {
        return wands;
    }

    public SpellRules rules() {
        return rules;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<String, PieceDef> pieces = new LinkedHashMap<>();
        private final Map<String, WandSpec> wands = new LinkedHashMap<>();
        private final Map<String, Synergy> synergies = new LinkedHashMap<>();
        private SpellRules rules = SpellRules.DEFAULT;

        public Builder piece(PieceDef def) {
            if (def.id().equals(Grid.CORE_ID)) throw new IllegalArgumentException(def.id() + " is reserved for the core");
            if (pieces.putIfAbsent(def.id(), def) != null) throw new IllegalArgumentException("duplicate piece " + def.id());
            return this;
        }

        public Builder wand(WandSpec wand) {
            if (wands.putIfAbsent(wand.id(), wand) != null) throw new IllegalArgumentException("duplicate wand " + wand.id());
            return this;
        }

        public Builder synergy(Synergy s) {
            if (synergies.putIfAbsent(s.id(), s) != null) throw new IllegalArgumentException("duplicate synergy " + s.id());
            return this;
        }

        public Builder rules(SpellRules rules) {
            this.rules = rules;
            return this;
        }

        public RuneRegistry build() {
            for (Synergy s : synergies.values()) {
                for (String rune : java.util.List.of(s.a(), s.b())) {
                    if (!pieces.containsKey(rune)) throw new IllegalArgumentException("synergy " + s.id() + ": unknown rune " + rune);
                }
            }
            return new RuneRegistry(pieces, wands, rules, synergies);
        }
    }
}
