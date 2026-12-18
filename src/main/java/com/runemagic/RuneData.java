package com.runemagic;

import com.runemagic.engine.Reactions;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.runemagic.engine.RegistryJson;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.SpellRules;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Datapack runes, wands, spell rules and mana refills. The server loads them on every reload and sends the raw JSON
 * to clients ({@link Net.SyncRunes}), so the grid screen previews with exactly the server's numbers.
 */
public final class RuneData {

    private static final Logger LOG = LogUtils.getLogger();

    /** Raw datapack JSON, as loaded and as synced. */
    public record Raw(Map<String, String> pieces, Map<String, String> wands, String rules, Map<String, String> refills,
                      Map<String, String> extra) {
        public Raw {
            extra = extra == null ? Map.of() : extra;
        }

        public Raw(Map<String, String> pieces, Map<String, String> wands, String rules, Map<String, String> refills) {
            this(pieces, wands, rules, refills, Map.of());
        }

        /** Files of one extra folder ({@code reaction}, {@code mob_bonus}, {@code template}), by id. */
        public Map<String, String> folder(String name) {
            Map<String, String> out = new TreeMap<>();
            extra.forEach((k, v) -> {
                if (k.startsWith(name + "/")) out.put(k.substring(name.length() + 1), v);
            });
            return out;
        }
    }

    /** Extra datapack folders, synced with the rest. */
    static final List<String> EXTRA = List.of("reaction", "mob_bonus", "template", "synergy");

    /** A starter grid the grid screen offers for one wand. */
    public record Template(String id, String name, String wand, String role, String lore, String text, String teaches,
                           List<String> grid, int order, boolean massive) {
    }

    /**
     * Whether {@code grid} on wand {@code wandId} is one of the server's templates flagged {@code massive}: the
     * biggest spells, which get the cinematic and the spectacle tier even below the stress rule or off brass
     *. Polish does not matter, only the runes and where they sit.
     */
    public static boolean isMassiveTemplate(String wandId, com.runemagic.engine.Grid grid) {
        return isMassiveTemplate(serverExtras, wandId, grid);
    }

    /** As above, against one side's data (the client passes {@link #clientExtras()}). */
    public static boolean isMassiveTemplate(Extras extras, String wandId, com.runemagic.engine.Grid grid) {
        return massiveTemplate(extras, wandId, grid) != null;
    }

    /** The id of the massive template this wand's grid is, or null. */
    public static String massiveTemplate(Extras extras, String wandId, com.runemagic.engine.Grid grid) {
        for (Template t : extras.templates()) {
            if (!t.massive() || !t.wand().equals(wandId) && !(isGrimoire(wandId) && isBrass(t.wand()))) continue;
            com.runemagic.engine.Grid g;
            try {
                g = com.runemagic.engine.Grid.parse(String.join("\n", t.grid()), ItemIds.MOD);
            } catch (RuntimeException e) {
                continue;
            }
            if (g.width() == grid.width() && g.height() == grid.height() && g.cells().equals(grid.cells())) return t.id();
        }
        return null;
    }

    private static boolean isGrimoire(String wandId) {
        return wandId.equals(ItemIds.WANDS.get(ItemIds.GRIMOIRE));
    }

    private static boolean isBrass(String wandId) {
        return wandId.equals(ItemIds.WANDS.get("brass_wand"));
    }

    /** The name of the template this grid is, whatever the wand it was made for; null if it is none. */
    public static String templateName(Extras extras, com.runemagic.engine.Grid grid) {
        for (Template t : extras.templates()) {
            try {
                var g = com.runemagic.engine.Grid.parse(String.join("\n", t.grid()), ItemIds.MOD);
                if (g.width() == grid.width() && g.height() == grid.height() && g.cells().equals(grid.cells())) return t.name();
            } catch (RuntimeException e) {
                // a broken datapack template names nothing
            }
        }
        return null;
    }

    /** Whether the grid screen offers a template for this wand: its own, and on a Grimoire every Brass one it can carry. */
    public static boolean offers(RuneRegistry reg, com.runemagic.engine.WandSpec spec, Template t) {
        if (t.wand().equals(spec.id())) return true;
        if (!isGrimoire(spec.id()) || !isBrass(t.wand())) return false;
        try {
            return new com.runemagic.engine.SpellCompiler(reg)
                    .compile(com.runemagic.engine.Grid.parse(String.join("\n", t.grid()), ItemIds.MOD), spec).ok();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Mob-type bonus: entities in {@code tag} take element damage, burn and drain times the factor. */
    public record MobBonus(ResourceLocation tag, Map<String, Double> multipliers) {
    }

    /** Everything beyond the engine registry, parsed. */
    public record Extras(Reactions reactions, List<MobBonus> bonuses, List<Template> templates) {
        static final Extras EMPTY = new Extras(new Reactions(Map.of()), List.of(), List.of());
    }

    private static volatile Extras serverExtras = Extras.EMPTY;
    private static volatile Extras clientExtras = Extras.EMPTY;

    public static Extras extras() {
        return serverExtras;
    }

    public static Extras clientExtras() {
        return clientExtras;
    }

    static Extras parseExtras(Raw raw) {
        Map<String, Reactions.Def> defs = new LinkedHashMap<>();
        raw.folder("reaction").forEach((id, json) -> defs.put(id, Reactions.parse(id, new StringReader(json))));
        List<MobBonus> bonuses = new ArrayList<>();
        raw.folder("mob_bonus").forEach((id, json) -> {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            Map<String, Double> m = new LinkedHashMap<>();
            o.getAsJsonObject("multipliers").entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsDouble()));
            bonuses.add(new MobBonus(ResourceLocation.parse(o.get("tag").getAsString()), Map.copyOf(m)));
        });
        List<Template> templates = new ArrayList<>();
        raw.folder("template").forEach((id, json) -> {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            List<String> grid = new ArrayList<>();
            o.getAsJsonArray("grid").forEach(e -> grid.add(e.getAsString()));
            templates.add(new Template(id, o.get("name").getAsString(), o.get("wand").getAsString(),
                    o.has("role") ? o.get("role").getAsString() : "", o.has("lore") ? o.get("lore").getAsString() : "",
                    o.has("text") ? o.get("text").getAsString() : "", o.has("teaches") ? o.get("teaches").getAsString() : "",
                    List.copyOf(grid), o.has("order") ? o.get("order").getAsInt() : 999,
                    o.has("massive") && o.get("massive").getAsBoolean()));
        });
        templates.sort(java.util.Comparator.comparingInt(Template::order));
        return new Extras(new Reactions(defs), List.copyOf(bonuses), List.copyOf(templates));
    }

    /** One item that refills a wand's mana by hand. */
    public record Refill(ResourceLocation item, int amount, ResourceLocation returns) {
    }

    private static volatile RuneRegistry server;
    private static volatile Raw serverRaw;
    private static volatile Map<ResourceLocation, Refill> serverRefills = Map.of();
    private static volatile RuneRegistry client;
    private static volatile Map<ResourceLocation, Refill> clientRefills = Map.of();

    private RuneData() {
    }

    public static RuneRegistry server() {
        return server;
    }

    public static Raw serverRaw() {
        return serverRaw;
    }

    public static Map<ResourceLocation, Refill> refills() {
        return serverRefills;
    }

    /** What the server sent; null until synced. */
    public static RuneRegistry client() {
        return client;
    }

    /** Refill items as the server sent them (client side). */
    public static Map<ResourceLocation, Refill> clientRefills() {
        return clientRefills;
    }

    public static void acceptFromServer(Raw raw) {
        try {
            client = build(raw);
            clientRefills = parseRefills(raw.refills());
            clientExtras = parseExtras(raw);
        } catch (RuntimeException e) {
            LOG.error("Rune data from the server is invalid", e);
            client = null;
            clientRefills = Map.of();
        }
    }

    /** Builds the engine registry from raw JSON; throws with the faulty id on bad data. */
    public static RuneRegistry build(Raw raw) {
        RuneRegistry.Builder b = RuneRegistry.builder();
        raw.pieces().forEach((id, json) -> b.piece(RegistryJson.parsePiece(id, new StringReader(json))));
        raw.wands().forEach((id, json) -> b.wand(RegistryJson.parseWand(id, new StringReader(json))));
        raw.folder("synergy").forEach((id, json) -> b.synergy(com.runemagic.engine.Synergy.parse(id, new StringReader(json))));
        b.rules(raw.rules() == null ? SpellRules.DEFAULT : RegistryJson.parseRules(new StringReader(raw.rules())));
        return b.build();
    }

    static Map<ResourceLocation, Refill> parseRefills(Map<String, String> raw) {
        Map<ResourceLocation, Refill> out = new LinkedHashMap<>();
        raw.forEach((id, json) -> {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            ResourceLocation item = ResourceLocation.parse(o.get("item").getAsString());
            int amount = o.get("amount").getAsInt();
            if (amount <= 0) throw new IllegalArgumentException("mana_refill " + id + ": amount must be > 0");
            ResourceLocation returns = o.has("returns") ? ResourceLocation.parse(o.get("returns").getAsString()) : null;
            out.put(item, new Refill(item, amount, returns));
        });
        return out;
    }

    /** Server reload listener for data/<ns>/{rune,wand,spell_rules,mana_refill}. */
    public static final class Loader extends SimplePreparableReloadListener<Raw> {

        @Override
        protected Raw prepare(ResourceManager rm, ProfilerFiller profiler) {
            String rules = null;
            for (Map.Entry<ResourceLocation, Resource> e : rm.listResources("spell_rules", p -> p.getPath().endsWith(".json")).entrySet()) {
                if (e.getKey().equals(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "spell_rules/default.json"))) {
                    rules = read(e.getValue());
                }
            }
            Map<String, String> extra = new TreeMap<>();
            for (String folder : EXTRA) readAll(rm, folder).forEach((id, json) -> extra.put(folder + "/" + id, json));
            return new Raw(readAll(rm, "rune"), readAll(rm, "wand"), rules, readAll(rm, "mana_refill"), extra);
        }

        @Override
        protected void apply(Raw raw, ResourceManager rm, ProfilerFiller profiler) {
            try {
                RuneRegistry reg = build(raw);
                Map<ResourceLocation, Refill> refills = parseRefills(raw.refills());
                Extras extras = parseExtras(raw);
                serverExtras = extras;
                server = reg;
                serverRaw = raw;
                serverRefills = refills;
                LOG.info("Rune Magic: {} pieces, {} wands, {} mana refills, {} reactions, {} mob bonuses, {} templates loaded",
                        reg.pieces().size(), reg.wands().size(), refills.size(), extras.reactions().size(),
                        extras.bonuses().size(), extras.templates().size());
            } catch (RuntimeException e) {
                // Keep the previous data: a broken datapack must not wipe working spells.
                LOG.error("Rune Magic data rejected, keeping the previous data: {}", e.getMessage());
                if (server == null) throw e;
            }
        }

        private static Map<String, String> readAll(ResourceManager rm, String folder) {
            Map<String, String> out = new TreeMap<>();
            for (Map.Entry<ResourceLocation, Resource> e : rm.listResources(folder, p -> p.getPath().endsWith(".json")).entrySet()) {
                ResourceLocation file = e.getKey();
                String path = file.getPath().substring(folder.length() + 1, file.getPath().length() - ".json".length());
                out.put(file.getNamespace() + ":" + path, read(e.getValue()));
            }
            return out;
        }

        private static String read(Resource r) {
            try (Reader reader = r.openAsReader()) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[4096];
                for (int n; (n = reader.read(buf)) > 0; ) sb.append(buf, 0, n);
                return sb.toString();
            } catch (IOException e) {
                throw new IllegalStateException("cannot read " + r.sourcePackId(), e);
            }
        }
    }
}
