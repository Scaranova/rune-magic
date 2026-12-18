package com.runemagic.engine;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Parses the datapack JSON. Layout: {@code data/<ns>/rune/<path>.json}, {@code data/<ns>/wand/<path>.json},
 * {@code data/<ns>/spell_rules/default.json}. Any malformed file throws with its id in the message.
 */
public final class RegistryJson {

    private RegistryJson() {
    }

    public static PieceDef parsePiece(String id, Reader json) {
        try {
            return parsePiece(id, JsonParser.parseReader(json).getAsJsonObject());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("rune " + id + ": " + e.getMessage(), e);
        }
    }

    public static PieceDef parsePiece(String id, JsonObject o) {
        PieceDef.Kind kind = PieceDef.Kind.valueOf(str(o, "kind", "rune").toUpperCase(Locale.ROOT));
        if (kind == PieceDef.Kind.CORE) throw new IllegalArgumentException("kind core is implicit, not a rune file");
        PieceDef.Family family = null;
        if (kind == PieceDef.Kind.RUNE) {
            if (!o.has("family")) throw new IllegalArgumentException("a rune needs a family");
            family = PieceDef.Family.valueOf(o.get("family").getAsString().toUpperCase(Locale.ROOT));
        }
        double ratio = o.has("ratio") ? o.get("ratio").getAsDouble() : 1;
        if (kind == PieceDef.Kind.LARGE_COG && (!o.has("ratio") || ratio <= 0 || ratio == 1))
            throw new IllegalArgumentException("a large cog needs a ratio > 0 other than 1");
        if (kind != PieceDef.Kind.LARGE_COG && ratio != 1) throw new IllegalArgumentException("only large cogs change speed");
        double stress = o.has("stress") ? o.get("stress").getAsDouble() : 0;
        if (stress < 0) throw new IllegalArgumentException("stress must be >= 0");
        String trigger = o.has("trigger") ? o.get("trigger").getAsString() : null;
        if (family == PieceDef.Family.TRIGGER && trigger == null) throw new IllegalArgumentException("a trigger rune needs a trigger type");
        Map<String, StatCurve> cw = curves(o, "cw"), ccw = curves(o, "ccw");
        if (family == PieceDef.Family.ELEMENT && (cw.isEmpty() || ccw.isEmpty()))
            throw new IllegalArgumentException("an element needs cw and ccw stats");
        return new PieceDef(id, str(o, "name", defaultName(id)), kind, family, stress, ratio, curves(o, "stats"), cw, ccw,
                trigger, numbers(o, "multiply"), numbers(o, "add"));
    }

    public static WandSpec parseWand(String id, Reader json) {
        try {
            JsonObject o = JsonParser.parseReader(json).getAsJsonObject();
            JsonObject core = o.getAsJsonObject("core");
            return new WandSpec(id, str(o, "name", defaultName(id)), o.get("width").getAsInt(), o.get("height").getAsInt(),
                    new Cell(core.get("row").getAsInt(), core.get("col").getAsInt()), o.get("rpm").getAsDouble(),
                    o.get("capacity").getAsInt(), o.get("mana_capacity").getAsInt(), num(o, "damage_cap", 0), traits(o),
                    slots(o));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("wand " + id + ": " + e.getMessage(), e);
        }
    }

    /** The optional {@code slots} rows (spine and branches); missing means the whole rectangle. */
    private static java.util.Set<Cell> slots(JsonObject o) {
        if (!o.has("slots")) return null;
        java.util.List<String> rows = new java.util.ArrayList<>();
        o.getAsJsonArray("slots").forEach(e -> rows.add(e.getAsString()));
        return WandSpec.parseSlots(rows, o.get("width").getAsInt(), o.get("height").getAsInt());
    }

    public static SpellRules parseRules(Reader json) {
        JsonObject o = JsonParser.parseReader(json).getAsJsonObject();
        SpellRules d = SpellRules.DEFAULT;
        return new SpellRules(num(o, "reference_rpm", d.referenceRpm()), num(o, "min_rpm", d.minRpm()),
                num(o, "max_rpm", d.maxRpm()), num(o, "strength_exponent", d.strengthExponent()),
                num(o, "cost_exponent", d.costExponent()), num(o, "stress_per_mana", d.stressPerMana()),
                str(o, "mana_label", d.manaLabel()), str(o, "mana_unit", d.manaUnit()),
                o.has("stat_limits") ? numbers(o, "stat_limits") : SpellRules.DEFAULT_LIMITS,
                num(o, "min_modifier_factor", 0.1), castTime(o),
                num(o, "polished_stress_mult", d.polishedStressMult()),
                num(o, "massive_fraction", d.massiveFraction()), num(o, "overcharge_fraction", d.overchargeFraction()),
                o.has("overcharge") ? numbers(o, "overcharge") : d.overcharge(),
                num(o, "overcharge_cast_time_mult", d.overchargeCastTime()), num(o, "overcharge_cooldown_mult", d.overchargeCooldown()),
                num(o, "damage_growth_from", d.growthFrom()), num(o, "damage_growth_exponent", d.growthExponent()));
    }

    private static final java.util.Set<String> DELIVERIES = java.util.Set.of("direct", "shell", "barrier", "imbue", "attend", "drone");

    /** The extra wand keys of docs/WANDS.md; missing keys mean the plain wand. */
    /** The {@code cast_time} object of the rules: {@code points} and {@code massive_points} of [stress, seconds]. */
    private static CastTimeCurve castTime(JsonObject o) {
        if (!o.has("cast_time")) return CastTimeCurve.DEFAULT;
        JsonObject c = o.getAsJsonObject("cast_time");
        return new CastTimeCurve(curve(c, "points"), curve(c, "massive_points"));
    }

    private static java.util.List<CastTimeCurve.Point> curve(JsonObject o, String key) {
        java.util.List<CastTimeCurve.Point> out = new java.util.ArrayList<>();
        if (o.has(key)) {
            for (JsonElement e : o.getAsJsonArray(key)) {
                var pair = e.getAsJsonArray();
                out.add(new CastTimeCurve.Point(pair.get(0).getAsDouble(), pair.get(1).getAsDouble()));
            }
        }
        return out;
    }

    static WandTraits traits(JsonObject o) {
        String delivery = str(o, "delivery", "direct");
        if (!DELIVERIES.contains(delivery)) throw new IllegalArgumentException("unknown delivery " + delivery);
        String appliesTo = str(o, "applies_to", "all_stages");
        if (!appliesTo.equals("all_stages") && !appliesTo.equals("core_stage"))
            throw new IllegalArgumentException("applies_to must be core_stage or all_stages");
        Map<String, String> scales = new LinkedHashMap<>();
        if (o.has("delivery_stats")) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("delivery_stats").entrySet()) {
                if (e.getValue().isJsonObject() && e.getValue().getAsJsonObject().has("scales_with"))
                    scales.put(e.getKey(), e.getValue().getAsJsonObject().get("scales_with").getAsString());
            }
        }
        Map<String, Map<String, Double>> shapeMul = new LinkedHashMap<>();
        Map<String, Map<String, StatCurve>> shapeStats = new LinkedHashMap<>();
        Map<String, String> text = new LinkedHashMap<>();
        if (o.has("shapes")) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("shapes").entrySet()) {
                JsonObject s = e.getValue().getAsJsonObject();
                shapeMul.put(e.getKey(), numbers(s, "multiply"));
                shapeStats.put(e.getKey(), curves(s, "stats"));
                if (s.has("text")) text.put(e.getKey(), s.get("text").getAsString());
            }
        }
        return new WandTraits(str(o, "material", "andesite"), delivery, appliesTo.equals("core_stage"),
                bool(o, "friendly_fire", true), bool(o, "include_caster", false), bool(o, "share_shield", false),
                curves(o, "delivery_stats"), scales, numbers(o, "element_multiply"), shapeMul, shapeStats, text,
                str(o, "summary", ""), num(o, "cast_time_mult", 1));
    }

    private static boolean bool(JsonObject o, String key, boolean def) {
        return o.has(key) ? o.get(key).getAsBoolean() : def;
    }

    /** Loads every namespace under {@code dataRoot} (a {@code data/} directory). Used by tests and tools. */
    public static RuneRegistry loadDataDirectory(Path dataRoot) throws IOException {
        RuneRegistry.Builder b = RuneRegistry.builder();
        for (Path ns : list(dataRoot)) {
            if (!Files.isDirectory(ns)) continue;
            String namespace = ns.getFileName().toString();
            for (Path f : jsonFiles(ns.resolve("rune"))) {
                try (Reader r = Files.newBufferedReader(f)) {
                    b.piece(parsePiece(namespace + ":" + stem(f), r));
                }
            }
            for (Path f : jsonFiles(ns.resolve("wand"))) {
                try (Reader r = Files.newBufferedReader(f)) {
                    b.wand(parseWand(namespace + ":" + stem(f), r));
                }
            }
            for (Path f : jsonFiles(ns.resolve("synergy"))) {
                try (Reader r = Files.newBufferedReader(f)) {
                    b.synergy(Synergy.parse(namespace + ":" + stem(f), r));
                }
            }
            Path rules = ns.resolve("spell_rules/default.json");
            if (Files.isRegularFile(rules)) {
                try (Reader r = Files.newBufferedReader(rules)) {
                    b.rules(parseRules(r));
                }
            }
        }
        return b.build();
    }

    private static List<Path> list(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) {
            return s.sorted().toList();
        }
    }

    private static List<Path> jsonFiles(Path dir) throws IOException {
        return list(dir).stream().filter(p -> p.toString().endsWith(".json")).toList();
    }

    private static String stem(Path f) {
        String n = f.getFileName().toString();
        return n.substring(0, n.length() - ".json".length());
    }

    private static String defaultName(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        StringBuilder sb = new StringBuilder();
        for (String w : path.split("_")) {
            if (w.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    private static String str(JsonObject o, String key, String def) {
        return o.has(key) ? o.get(key).getAsString() : def;
    }

    private static double num(JsonObject o, String key, double def) {
        return o.has(key) ? o.get(key).getAsDouble() : def;
    }

    private static Map<String, StatCurve> curves(JsonObject o, String key) {
        Map<String, StatCurve> out = new LinkedHashMap<>();
        if (!o.has(key)) return out;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(key).entrySet()) {
            JsonElement v = e.getValue();
            if (v.isJsonPrimitive()) {
                out.put(e.getKey(), StatCurve.constant(v.getAsDouble()));
            } else {
                JsonObject c = v.getAsJsonObject();
                out.put(e.getKey(), new StatCurve(c.get("base").getAsDouble(), num(c, "exp", 0)));
            }
        }
        return out;
    }

    private static Map<String, Double> numbers(JsonObject o, String key) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (o.has(key)) o.getAsJsonObject(key).entrySet().forEach(e -> out.put(e.getKey(), e.getValue().getAsDouble()));
        return out;
    }
}
