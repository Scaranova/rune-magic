package com.runemagic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every item the mod uses must exist and be obtainable. Fails the build if a recipe, tag or
 * mana refill names an item that is neither verified (src/test/resources/known_items.txt, sources in docs/ITEMS.md)
 * nor one of this mod's own items, and if a mod item lacks its model or name.
 */
class KnownItemsTest {

    static final Path DATA = Path.of("src/main/resources/data");
    static final Path ASSETS = Path.of("src/main/resources/assets/runemagic");

    static Set<String> allowed() throws IOException {
        Set<String> ids = new HashSet<>(ItemIds.all());
        for (String line : Files.readAllLines(Path.of("src/test/resources/known_items.txt"))) {
            String t = line.strip();
            if (!t.isEmpty() && !t.startsWith("#")) ids.add(t);
        }
        // Fluid ids, not items: allowed only under a "fluid" key.
        ids.removeAll(FLUIDS);
        return ids;
    }

    /** Verified fluid ids from known_items.txt (Create recipes name fluids under "fluid"). */
    static final Set<String> FLUIDS = Set.of("create:honey");

    /** A fluid reference, collected as "fluid=<id>" so the check can tell it from an item. */
    static String fluidRef(String id) {
        return "fluid=" + id;
    }

    static List<Path> json(String folder) throws IOException {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> ns = Files.list(DATA)) {
            for (Path n : ns.toList()) {
                Path dir = n.resolve(folder);
                if (!Files.isDirectory(dir)) continue;
                try (Stream<Path> s = Files.walk(dir)) {
                    s.filter(p -> p.toString().endsWith(".json")).forEach(out::add);
                }
            }
        }
        return out;
    }

    /** Collects item ids from "item", "id", "returns" fields and tag "values"; flags tag ingredients. */
    static void collect(JsonElement e, String key, List<String> ids, List<String> tags) {
        if (e.isJsonObject()) {
            for (var en : e.getAsJsonObject().entrySet()) collect(en.getValue(), en.getKey(), ids, tags);
        } else if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) collect(x, key, ids, tags);
        } else if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
            String v = e.getAsString();
            if (key.equals("fluid")) {
                if (v.startsWith("#")) tags.add(v);
                else ids.add(fluidRef(v));
            } else if (key.equals("item") || key.equals("id") || key.equals("returns") || key.equals("values")) {
                if (v.startsWith("#")) tags.add(v);
                else ids.add(v);
            } else if (key.equals("tag")) {
                tags.add(v);
            }
        }
    }

    @Test
    void recipesTagsAndRefillsUseOnlyKnownItems() throws IOException {
        Set<String> allowed = allowed();
        List<String> problems = new ArrayList<>();
        int files = 0;
        for (String folder : List.of("recipe", "tags", "mana_refill", "loot_table", "advancement")) {
            for (Path p : json(folder)) {
                // Entity type tags (mob bonuses) list entities, not items; checked by entityTagsAreVanilla.
                if (p.toString().contains("entity_type")) continue;
                files++;
                List<String> ids = new ArrayList<>(), tags = new ArrayList<>();
                collect(JsonParser.parseString(Files.readString(p)), "", ids, tags);
                for (String id : ids) {
                    boolean fluid = id.startsWith("fluid=");
                    boolean ok = fluid ? FLUIDS.contains(id.substring(6)) : allowed.contains(id);
                    if (!ok) problems.add(p + ": unknown " + (fluid ? "fluid " + id.substring(6) : "item " + id));
                }
                for (String t : tags) problems.add(p + ": tag " + t + " (use verified item ids)");
            }
        }
        assertTrue(files >= 10, "expected the recipes and refills, found " + files + " files");
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void theCheckRejectsAnUnknownItem() {
        List<String> ids = new ArrayList<>(), tags = new ArrayList<>();
        JsonObject recipe = JsonParser.parseString("{\"ingredients\":[{\"item\":\"create:chromatic_compound\"},{\"tag\":\"c:ingots\"}],"
                + "\"result\":{\"id\":\"runemagic:fire_rune\"}}").getAsJsonObject();
        collect(recipe, "", ids, tags);
        assertEquals(List.of("create:chromatic_compound", "runemagic:fire_rune"), ids);
        assertEquals(List.of("c:ingots"), tags);
    }

    @Test
    void fluidsAreCheckedUnderTheirOwnKey() {
        List<String> ids = new ArrayList<>(), tags = new ArrayList<>();
        collect(JsonParser.parseString("{\"ingredients\":[{\"type\":\"fluid_stack\",\"fluid\":\"create:honey\",\"amount\":250}]}"), "", ids, tags);
        assertEquals(List.of(fluidRef("create:honey")), ids);
        assertTrue(FLUIDS.contains("create:honey"));
    }

    @Test
    void bannedItemsAreNotKnown() throws IOException {
        Set<String> allowed = allowed();
        for (String banned : List.of("create:chromatic_compound", "create:refined_radiance", "create:shadow_steel")) {
            assertFalse(allowed.contains(banned), banned);
        }
    }

    @Test
    void everyTemplateRoleHasAName() throws IOException {
        JsonObject lang = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/en_us.json"))).getAsJsonObject();
        for (Path p : json("template")) {
            String role = JsonParser.parseString(Files.readString(p)).getAsJsonObject().get("role").getAsString();
            assertTrue(lang.has("template.runemagic.role." + role), p.getFileName() + ": role " + role + " has no name");
        }
    }

    @Test
    void everyModItemHasAModelANameAndARecipe() throws IOException {
        JsonObject lang = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/en_us.json"))).getAsJsonObject();
        Set<String> plain = new HashSet<>(), polished = new HashSet<>();
        for (Path p : json("recipe")) {
            JsonObject r = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
            List<JsonElement> results = new ArrayList<>();
            if (r.has("result")) results.add(r.get("result"));
            if (r.has("results")) r.getAsJsonArray("results").forEach(results::add);
            for (JsonElement e : results) {
                JsonObject o = e.getAsJsonObject();
                boolean isPolished = o.has("components") && o.getAsJsonObject("components").has("runemagic:polished");
                (isPolished ? polished : plain).add(o.get("id").getAsString());
            }
        }
        for (String id : ItemIds.all()) {
            String path = id.substring(id.indexOf(':') + 1);
            assertTrue(Files.isRegularFile(ASSETS.resolve("models/item/" + path + ".json")), "model for " + id);
            assertTrue(lang.has("item.runemagic." + path), "name for " + id);
            if (!ItemIds.TRANSITIONAL.contains(path)) {
                assertTrue(plain.contains(id), "recipe for " + id);
            }
            if (ItemIds.RUNES.containsKey(path)) assertTrue(polished.contains(id), "polished recipe for " + id);
        }
        for (String piece : ItemIds.RUNES.values()) {
            String path = piece.substring(piece.indexOf(':') + 1);
            assertTrue(Files.isRegularFile(DATA.resolve("runemagic/rune/" + path + ".json")), "rune data for " + piece);
        }
    }

    /** The ender tag of the mob-bonus table names vanilla 1.21.1 entity types only. */
    @Test
    void entityTagsAreVanilla() throws IOException {
        Set<String> vanilla = Set.of("minecraft:enderman", "minecraft:endermite", "minecraft:shulker", "minecraft:ender_dragon");
        for (Path p : json("tags/entity_type")) {
            for (var v : JsonParser.parseString(Files.readString(p)).getAsJsonObject().getAsJsonArray("values"))
                assertTrue(vanilla.contains(v.getAsString()), p + ": " + v);
        }
    }
}
