package com.runemagic.engine;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Elemental reactions loaded from {@code data/<ns>/reaction/<id>.json}. A hit leaves a mark
 * (element, direction, RPM) on the target; a hit by another element, or by the same element turning the other way,
 * uses the mark up and sets off the pair's reaction. Neither hit leaves a mark after reacting.
 */
public final class Reactions {

    public static final Set<String> APPLIES_TO = Set.of("target", "area", "chain", "caster", "allies");

    /** One reaction. Stats are curves, evaluated at the average RPM of the two hits. */
    public record Def(String id, String name, String a, String b, String appliesTo, Map<String, StatCurve> stats,
                      double markSeconds, String description) {
        public Def {
            stats = Map.copyOf(stats);
            if (!APPLIES_TO.contains(appliesTo)) throw new IllegalArgumentException(id + ": applies_to " + appliesTo);
        }

        public Map<String, Double> at(double rpm, SpellRules rules) {
            Map<String, Double> out = new LinkedHashMap<>();
            stats.forEach((k, c) -> out.put(k, rules.limit(k, c.at(rpm, rules.referenceRpm()))));
            return out;
        }
    }

    /** A reaction that fired: what it is, and its stats. */
    public record Fired(Def def, Map<String, Double> stats) {
    }

    private record Mark(String element, Direction dir, double rpm, long until) {
    }

    private final Map<String, Def> byPair;
    private final double markSeconds;
    private final Map<UUID, Mark> marks = new HashMap<>();

    public Reactions(Map<String, Def> defs) {
        Map<String, Def> m = new HashMap<>();
        double seconds = 4;
        for (Def d : defs.values()) {
            if (m.putIfAbsent(key(d.a(), d.b()), d) != null) throw new IllegalArgumentException("two reactions for " + d.a() + " + " + d.b());
            seconds = d.markSeconds();
        }
        this.byPair = m;
        this.markSeconds = seconds;
    }

    public static Def parse(String id, Reader json) {
        try {
            JsonObject o = JsonParser.parseReader(json).getAsJsonObject();
            var el = o.getAsJsonArray("elements");
            if (el.size() != 2) throw new IllegalArgumentException("needs two elements");
            Map<String, StatCurve> stats = new LinkedHashMap<>();
            for (var e : o.getAsJsonObject("stats").entrySet()) {
                stats.put(e.getKey(), e.getValue().isJsonPrimitive() ? StatCurve.constant(e.getValue().getAsDouble())
                        : new StatCurve(e.getValue().getAsJsonObject().get("base").getAsDouble(),
                        e.getValue().getAsJsonObject().has("exp") ? e.getValue().getAsJsonObject().get("exp").getAsDouble() : 0));
            }
            return new Def(id, o.has("name") ? o.get("name").getAsString() : id, el.get(0).getAsString(),
                    el.get(1).getAsString(), o.get("applies_to").getAsString(), stats,
                    o.has("mark_seconds") ? o.get("mark_seconds").getAsDouble() : 4,
                    o.has("description") ? o.get("description").getAsString() : "");
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("reaction " + id + ": " + e.getMessage(), e);
        }
    }

    static String key(String a, String b) {
        return a.compareTo(b) <= 0 ? a + "+" + b : b + "+" + a;
    }

    public Def lookup(String a, String b) {
        return byPair.get(key(a, b));
    }

    public int size() {
        return byPair.size();
    }

    /**
     * A hit by {@code element} turning {@code dir} at {@code rpm} on {@code target} at game tick {@code now}.
     * Returns the reaction it sets off, or null (then the hit marks the target or renews its mark).
     */
    public Fired hit(UUID target, String element, Direction dir, double rpm, long now, SpellRules rules) {
        Mark m = marks.get(target);
        if (m != null && (m.until() <= now || m.until() - now > ticks() + 1)) m = null; // expired, or from another clock
        if (m != null) {
            boolean same = m.element().equals(element);
            Def d = same && m.dir() == dir ? null : lookup(m.element(), element);
            if (d != null) {
                marks.remove(target);
                return new Fired(d, d.at((m.rpm() + rpm) / 2, rules));
            }
        }
        marks.put(target, new Mark(element, dir, rpm, now + ticks()));
        return null;
    }

    /** How long a mark waits for the next hit. */
    long markTicks() {
        return ticks();
    }

    private long ticks() {
        return Math.round(markSeconds * 20);
    }

    /** Whether the target carries a live mark (tests, visuals). */
    public String markOn(UUID target, long now) {
        Mark m = marks.get(target);
        return m == null || m.until() <= now ? null : m.element() + "|" + m.dir();
    }

    /** Drops expired marks and marks from a later clock. */
    public void prune(long now) {
        marks.values().removeIf(m -> m.until() <= now || m.until() - now > ticks() + 1);
    }

    public void clear() {
        marks.clear();
    }
}
