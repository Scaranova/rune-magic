package com.runemagic;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The mod's item ids as plain strings (no Minecraft classes), so tests can check recipes and assets against them.
 * Each rune item carries exactly one grid piece.
 */
public final class ItemIds {

    public static final String MOD = "runemagic";

    /** Wand item path -> wand spec id (data/runemagic/wand). */
    public static final Map<String, String> WANDS;
    /** Rune item path -> piece id (data/runemagic/rune), in palette order. */
    public static final Map<String, String> RUNES;
    /** Create production parts and spell cards (item paths). */
    public static final List<String> PARTS = List.of("blank_rune", "polished_blank_rune", "incomplete_rune", "spell_card");
    /** Sequenced-assembly transitional items: made only inside an assembly, so they have no recipe of their own. */
    public static final List<String> TRANSITIONAL = List.of("incomplete_rune");

    static {
        Map<String, String> w = new LinkedHashMap<>();
        for (String wand : List.of("andesite", "brass", "artillery", "ward", "blade", "mender", "sentinel", "colossus")) {
            w.put(wand + "_wand", MOD + ":" + wand);
        }
        w.put("grimoire", MOD + ":grimoire");
        WANDS = Collections.unmodifiableMap(w);

        Map<String, String> r = new LinkedHashMap<>();
        for (String piece : List.of("point", "line", "cone", "sphere", "chain", "trap", "pillar", "fire", "frost", "storm", "earth",
                "life", "void", "power", "range", "duration", "split", "echo", "uplift", "zenith", "gravity_well", "ricochet", "on_hit", "after_delay", "on_expiry",
                "on_redstone", "escapement")) {
            r.put(piece + "_rune", MOD + ":" + piece);
        }
        // Structural pieces carry no "_rune" suffix (matches the art).
        for (String piece : List.of("shaft", "large_cog_half", "large_cog_double")) r.put(piece, MOD + ":" + piece);
        RUNES = Collections.unmodifiableMap(r);
    }

    /** The book of four spells: a wand item without the {@code _wand} suffix. */
    public static final String GRIMOIRE = "grimoire";
    /** The target that measures spells. */
    public static final String DUMMY = "training_dummy";
    /** The in-game guide book. */
    public static final String MANUAL = "rune_manual";

    private ItemIds() {
    }

    /** Every item id this mod registers, namespaced. */
    public static List<String> all() {
        return java.util.stream.Stream.of(Stream.of(MANUAL, DUMMY), WANDS.keySet().stream(), RUNES.keySet().stream(), PARTS.stream())
                .flatMap(s -> s).map(p -> MOD + ":" + p).toList();
    }

    /** The rune item path that carries a piece, or null. */
    public static String runeItemFor(String pieceId) {
        for (Map.Entry<String, String> e : RUNES.entrySet()) {
            if (e.getValue().equals(pieceId)) return e.getKey();
        }
        return null;
    }
}
