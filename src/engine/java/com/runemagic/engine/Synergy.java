package com.runemagic.engine;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Two runes that help each other when one Shape carries both: {@code data/<ns>/synergy/<id>.json}. Each stat in
 * {@code multiply} grows by its fraction, then each in {@code add} by its amount, on the shape and on those of the two
 * runes that are elements; neither gives a stat to what lacks it. (Two elements on one target make a reaction instead,
 * see {@link Reactions}.)
 */
public record Synergy(String id, String name, String a, String b, Map<String, Double> multiply, Map<String, Double> add,
                      String description) {

    public Synergy {
        multiply = Map.copyOf(multiply);
        add = Map.copyOf(add);
        if (a.equals(b)) throw new IllegalArgumentException(id + ": a synergy takes two different runes");
        if (multiply.isEmpty() && add.isEmpty()) throw new IllegalArgumentException(id + ": raises nothing");
    }

    /** A synergy at work in an effect, with the slots of its two runes. */
    public record Active(Synergy synergy, List<Cell> a, List<Cell> b) {
        public Active {
            a = List.copyOf(a);
            b = List.copyOf(b);
        }
    }

    public static Synergy parse(String id, Reader json) {
        try {
            JsonObject o = JsonParser.parseReader(json).getAsJsonObject();
            var runes = o.getAsJsonArray("runes");
            if (runes.size() != 2) throw new IllegalArgumentException("needs two runes");
            return new Synergy(id, o.get("name").getAsString(), runes.get(0).getAsString(), runes.get(1).getAsString(),
                    numbers(o, "multiply"), numbers(o, "add"), o.has("description") ? o.get("description").getAsString() : "");
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("synergy " + id + ": " + e.getMessage(), e);
        }
    }

    private static Map<String, Double> numbers(JsonObject o, String key) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (o.has(key)) o.getAsJsonObject(key).entrySet().forEach(e -> out.put(e.getKey(), e.getValue().getAsDouble()));
        return out;
    }
}
