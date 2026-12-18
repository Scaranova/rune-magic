package com.runemagic.engine;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * What one target takes from one cast that hits it with everything: damage, drain, launch impact, implosion and burning
 * of every stage, with Echo, beats and the massive bonus. No armour, mob bonus or reactions. Run {@link #main} for the
 * table of all templates: {@code ./gradlew test --tests '*DamageBalanceTest*' -i} prints it too.
 */
final class DamageModel {

    /** @param attack stress of the runes that can hurt, as a share of all of it */
    record Row(String name, String wand, int stress, double seconds, boolean massive, double raw, double cap, boolean helps) {
        double dealt() {
            return Math.min(raw, cap);
        }
    }

    private DamageModel() {
    }

    static double stage(Spell.Stage stage, boolean massive) {
        double sum = 0;
        for (Spell.Effect e : stage.effects()) sum += effect(e, massive);
        return sum;
    }

    private static double effect(Spell.Effect e, boolean massive) {
        double hit = e.stat("impact", 0) * (massive ? e.stat("massive_impact", 1) : 1) + e.stat("crush", 0);
        double burn = 0;
        for (Spell.ElementEffect el : e.elements()) {
            hit += el.stats().getOrDefault("damage", 0.0) + el.stats().getOrDefault("drain", 0.0);
            burn = Math.max(burn, el.stats().getOrDefault("burn_seconds", 0.0));
        }
        int beats = Escapement.beats(e.stats());
        double times = beats > 1 ? beats - 1 + Escapement.FINALE : 1;
        double sum = hit * (times + Math.min(1, e.stat("echo_strength", 0))) + Math.floor(burn);
        for (Spell.Trigger t : e.triggers()) {
            int n = Escapement.beats(t.stats());
            sum += stage(t.stage(), massive) * (n > 1 ? n - 1 + Escapement.FINALE : 1);
        }
        return sum;
    }

    private static boolean helps(Spell.Stage stage) {
        return stage.effects().stream().anyMatch(e -> e.elements().stream().anyMatch(el -> el.stats().containsKey("heal") || el.stats().containsKey("shield"))
                || e.triggers().stream().anyMatch(t -> helps(t.stage())));
    }

    static Row row(RuneRegistry reg, String name, Grid grid, WandSpec w, boolean flagged) {
        CompileResult r = new SpellCompiler(reg).compile(grid, w);
        if (!r.ok()) throw new AssertionError(name + ": " + r.errors());
        boolean massive = flagged || w.brassClass() && reg.rules().isMassive(r.stress(), r.capacity());
        return new Row(name, w.id().replace("runemagic:", ""), r.stress(), r.castTicks(reg.rules(), w, flagged) / 20.0, massive,
                stage(r.spell(), massive), w.damageCap(), helps(r.spell()));
    }

    static List<Row> templates(RuneRegistry reg, Path data) throws java.io.IOException {
        List<Row> rows = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> s = Files.list(data.resolve("runemagic/template"))) {
            files = s.sorted().toList();
        }
        for (Path f : files) {
            JsonObject t;
            try (Reader in = Files.newBufferedReader(f)) {
                t = JsonParser.parseReader(in).getAsJsonObject();
            }
            StringBuilder text = new StringBuilder();
            for (JsonElement row : t.getAsJsonArray("grid")) text.append(row.getAsString()).append('\n');
            rows.add(row(reg, f.getFileName().toString().replace(".json", ""), Grid.parse(text.toString(), "runemagic"),
                    reg.wand(t.get("wand").getAsString()), t.get("massive").getAsBoolean()));
        }
        return rows;
    }

    public static void main(String[] args) throws Exception {
        Path data = Path.of("src/main/resources/data");
        List<Row> rows = new ArrayList<>(templates(RegistryJson.loadDataDirectory(data), data));
        rows.sort(java.util.Comparator.comparing(Row::stress));
        for (Row r : rows) System.out.printf("%-22s %-9s stress %4d  %.1fs %s raw %6.1f dealt %6.1f  per100 %5.1f %s%n", r.name, r.wand, r.stress,
                r.seconds, r.massive ? "MASS" : "    ", r.raw, r.dealt(), 100 * r.dealt() / r.stress, r.helps ? "help" : "");
    }
}
