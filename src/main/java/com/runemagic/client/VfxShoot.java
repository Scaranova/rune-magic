package com.runemagic.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.runemagic.ModContent;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.post.PostPipeline;
import com.runemagic.client.post.ScreenFx;
import com.runemagic.client.vfx.FxClient;
import com.runemagic.client.vfx.VfxRenderer;
import com.runemagic.engine.Grid;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;

/**
 * Dev-only scripted screenshots of the spell effects ({@code ./gradlew runClient -Pvfxshoot=<dir>}). Creates a superflat
 * world at dusk and shoots, with a pinned camera: every element, every shape, the 21 reactions, every starter template
 * (deliveries included), the massive templates with their cinematic, a cast without honey, and the polished runes in the
 * grid screen and as items. Casts hold the use key like a player. A variant that fails is logged and skipped.
 */
public final class VfxShoot {

    static final int SEED = 0x2E5A11;
    /** {@code massive}: only the massive cinematics and the round-2 gaps. */
    static final String ONLY = System.getProperty("runemagic.vfxshoot.only", "");
    static final String[] ELEMENTS = {"fire", "frost", "storm", "earth", "life", "void"};
    /** Reaction names by element pair, in the order of {@link #ELEMENTS} (i <= j). */
    static final String[] REACTIONS = {
            "thermal_shock", "blinding_steam", "overload", "slag", "cauterise", "black_flame",
            "shatter", "freezing_chain_lightning", "permafrost", "slow_bloom", "deep_freeze",
            "static_lock", "magnetise", "galvanise", "rift_arc",
            "quake", "living_bulwark", "crushing_gravity",
            "transfusion", "life_drain",
            "singularity"};

    enum Cam { NEAR, WIDE, CINE, TIP }

    enum Extra { NONE, TRAP, ATTACK, HOLD }

    /**
     * One cast to shoot. {@code impacts}: impacts to wait for before the impact shot (0 = none); {@code late}: ticks after
     * it for a third shot (0 = none).
     */
    record V(String name, String wand, String grid, Cam cam, List<String> mobs, boolean castShot, int impacts, int timeout,
             int late, Extra extra, int mana) {
    }

    private record Step(BooleanSupplier run, boolean boundary) {
    }

    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static final List<String> REPORT = new ArrayList<>();
    private static Path out;
    private static boolean worldRequested, planned;
    private static int ticksInWorld, shots;
    private static String current = "setup";
    /** Time spent drawing frames (CPU side, the whole game's) since the last {@link #frameTimes}. */
    private static long frameStart;
    private static int frames;
    private static double frameSum, frameWorst;

    private VfxShoot() {
    }

    public static void install(String dir) {
        out = Path.of(dir).toAbsolutePath();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e) -> frameStart = System.nanoTime());
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) -> {
            double ms = (System.nanoTime() - frameStart) / 1e6;
            frames++;
            frameSum += ms;
            frameWorst = Math.max(frameWorst, ms);
        });
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void tick() {
        Minecraft mc = mc();
        if (mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen) {
                worldRequested = true;
                createWorld();
            }
            return;
        }
        if (!planned) {
            if (++ticksInWorld < 100) return;
            planned = true;
            mc.options.pauseOnLostFocus = false;
            try {
                plan();
            } catch (RuntimeException ex) {
                log("PLAN FAILED: " + ex);
                finish();
                return;
            }
        }
        Step step = STEPS.peek();
        if (step == null) return;
        try {
            if (step.run().getAsBoolean()) STEPS.poll();
        } catch (RuntimeException ex) {
            // Isolate the failure: log it and skip to the next variant.
            log("FAILED " + current + ": " + ex);
            mc.options.keyUse.setDown(false);
            while (!STEPS.isEmpty() && !STEPS.peek().boundary()) STEPS.poll();
        }
    }

    private static void createWorld() {
        String name = "runemagic_vfx_" + System.currentTimeMillis();
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.EASY, true, new GameRules(),
                WorldDataConfiguration.DEFAULT);
        mc().createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1234L, false, false),
                ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                mc().screen);
    }

    // ---- step building ----

    private static void then(Runnable r) {
        STEPS.add(new Step(() -> {
            r.run();
            return true;
        }, false));
    }

    private static void waitTicks(int n) {
        int[] left = {n};
        STEPS.add(new Step(() -> --left[0] <= 0, false));
    }

    /** Waits for {@code done}; on timeout fails the variant. */
    private static void waitUntil(String what, int timeout, BooleanSupplier done) {
        int[] left = {timeout};
        STEPS.add(new Step(() -> {
            if (done.getAsBoolean()) return true;
            if (--left[0] <= 0) throw new IllegalStateException("timed out waiting for " + what);
            return false;
        }, false));
    }

    /** Waits for {@code done}; on timeout logs it and carries on. */
    private static void waitOrLog(String what, int timeout, BooleanSupplier done) {
        int[] left = {timeout};
        STEPS.add(new Step(() -> {
            if (done.getAsBoolean()) return true;
            if (--left[0] <= 0) {
                log(current + ": no " + what + " within " + timeout + " ticks");
                return true;
            }
            return false;
        }, false));
    }

    private static void boundary() {
        STEPS.add(new Step(() -> true, true));
    }

    // ---- the script ----

    private static void plan() {
        then(() -> {
            log("Massive cinematics" + (ONLY.isEmpty() ? "" : " (only " + ONLY + ")"));
            for (String c : List.of(
                    "gamerule sendCommandFeedback false", "gamerule doDaylightCycle false", "gamerule doMobSpawning false",
                    "gamerule doWeatherCycle false", "gamerule doFireTick false", "gamerule doImmediateRespawn true",
                    "gamerule announceAdvancements false", "gamerule doMobLoot false", "time set 6000", "weather clear")) {
                cmd(c);
            }
            Minecraft mc = mc();
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            FxClient.debugSeed = SEED;
            // the same camera style and side from run to run, so stills can be compared; cameras shows the random choice
            if (!ONLY.equals("cameras")) CinematicDirector.debugSeed = (long) SEED;
            CinematicDirector.debugStyle = System.getProperty("runemagic.vfxshoot.style");
        });
        waitTicks(10);

        List<V> all = new ArrayList<>();
        for (String e : ELEMENTS) {
            all.add(new V("e_" + e, "andesite", ". core .\n. point .\n. " + e + " .\n. . .\n. . .\n. . .", Cam.NEAR,
                    List.of(e.equals("life") ? villager(0.5, 5.5) : husk(0.5, 5.5)), false, 1, 60, 0, Extra.NONE, 5000));
        }
        all.add(shape("cone", "core cone fire", Cam.NEAR, List.of(husk(0.5, 5.5))));
        all.add(shape("line", "core line storm", Cam.NEAR, List.of(husk(0.5, 5.5))));
        all.add(shape("sphere", "core sphere frost", Cam.WIDE, List.of(husk(0.5, 5.5), husk(2.5, 4.0))));
        all.add(shape("chain", "core chain storm", Cam.WIDE, List.of(husk(0.5, 5.5), husk(-2.0, 6.5), husk(3.0, 7.0))));
        // brass: the modifiers need the longer spine
        all.add(new V("s_split", "brass", spine("point fire split", 5, 7), Cam.NEAR,
                List.of(husk(-1.5, 5.5), husk(2.5, 5.5), husk(0.5, 6.5)), true, 2, 60, 0, Extra.NONE, 5000));
        all.add(new V("s_echo", "brass", spine("point fire echo", 5, 7), Cam.NEAR,
                List.of(husk(0.5, 5.5)), false, 1, 60, 14, Extra.NONE, 5000));
        all.add(new V("s_delay", "brass", spine("point fire after_delay sphere frost", 5, 7), Cam.NEAR,
                List.of(husk(0.5, 5.5), husk(2.0, 6.5)), false, 1, 60, 10, Extra.NONE, 5000));
        all.add(new V("s_trap", "andesite", spine("trap fire", 3, 6), Cam.WIDE, List.of(), true, 1, 120, 20, Extra.TRAP, 5000));
        int k = 0;
        for (int i = 0; i < ELEMENTS.length; i++) {
            for (int j = i; j < ELEMENTS.length; j++) {
                all.add(new V("r_" + REACTIONS[k++], "andesite",
                        spine("point " + ELEMENTS[i] + " on_hit sphere " + ELEMENTS[j], 3, 6), Cam.NEAR,
                        List.of(husk(0.5, 5.5)), false, 2, 40, 12, Extra.NONE, 5000));
            }
        }
        List<V> massive = new ArrayList<>();
        for (Map.Entry<String, JsonObject> t : templates().entrySet()) {
            JsonObject o = t.getValue();
            String wand = o.get("wand").getAsString().replace("runemagic:", "");
            StringBuilder grid = new StringBuilder();
            for (JsonElement row : o.getAsJsonArray("grid")) grid.append(row.getAsString()).append('\n');
            boolean big = o.has("massive") && o.get("massive").getAsBoolean();
            List<String> mobs0 = switch (wand) {
                case "mender" -> List.of(villager(1.5, 3.5), husk(0.5, 7.5));
                case "blade" -> List.of(husk(0.5, 2.5));
                // the aim must lie beyond min_range, with room round it for the scatter
                case "artillery" -> List.of(husk(0.5, 12.5), husk(-3.0, 14.0), husk(4.0, 15.0));
                default -> List.of(husk(0.5, 5.5), husk(-2.0, 7.0), husk(3.0, 8.0));
            };
            // A column stands where the aim meets the ground, about ten blocks out
            List<String> mobs = t.getKey().endsWith("_lance") ? List.of(husk(0.5, 9.5), husk(-1.0, 10.5), husk(1.5, 10.5)) : mobs0;
            Extra extra = wand.equals("blade") ? Extra.ATTACK : big && wand.equals("colossus") ? Extra.HOLD : Extra.NONE;
            V v = new V((big ? "m_" : "t_") + t.getKey(), wand, grid.toString(), big ? Cam.CINE : Cam.WIDE, mobs,
                    true, 1, 160, 30, extra, 20000);
            (big ? massive : all).add(v);
        }
        if (ONLY.equals("massive")) {
            // the massive spells, plus the round-2 gaps (three reactions, the fizzle, the inventory)
            all.removeIf(v -> !v.name().matches("r_(thermal_shock|shatter|singularity)"));
        }
        all.addAll(massive);
        all.add(new V("x_no_honey", "andesite", spine("point fire", 3, 6), Cam.TIP, List.of(husk(0.5, 5.5)),
                true, 0, 0, 0, Extra.NONE, 0));
        if (ONLY.equals("blade")) {
            // the three next-blow spells, which only show an impact on a real hit
            all.clear();
            all.addAll(massive.stream().filter(v -> v.name().matches("m_(headsman|crimson_harvest|storm_riposte)")).toList());
            massive.clear();
        }
        if (ONLY.equals("artillery")) {
            // The two barrages, and Crimson Harvest's swing
            all.clear();
            all.addAll(massive.stream().filter(v -> v.name().matches("m_(artillery_strike|whiteout|crimson_harvest)")).toList());
            massive.clear();
        }
        if (ONLY.equals("lance")) {
            // The Pillar column, plain (earth, storm) and massive
            all.removeIf(v -> !v.name().matches("t_(rising_lance|lightning_lance)"));
            all.addAll(massive.stream().filter(v -> v.name().matches("m_colossal_lance")).toList());
            massive.clear();
        }
        if (ONLY.equals("zenith")) {
            // The three Zenith templates, and Uplift-main columns (plain and massive)
            all.removeIf(x -> !x.name().matches("t_(sky_lance|sky_battery|anvil_drop|rising_lance)"));
            all.addAll(massive.stream().filter(x -> x.name().matches("m_colossal_lance")).toList());
            massive.clear();
        }
        if (ONLY.equals("templates")) all.clear();
        if (ONLY.equals("vfx2")) {
            // Every template once, the massive ones through their cinematic
            all.removeIf(v -> !v.name().matches("[tmr]_.*"));
            all.addAll(0, signatureShots());
        }
        if (ONLY.equals("smallc")) {
            // The ten reworked spells, the three others with dark patches, and a Second Thoughts that misses
            List<V> keep = new ArrayList<>(all.stream().filter(x -> x.name().matches(
                    "t_(implosion|lightning_lance|long_furrow|null_bolt|rift_step|riot_shield|safe_haven|second_thoughts|tesla_rail|toll_gate|giants_stomp)"))
                    // the implosion's storm burst is its second impact
                    .map(x -> x.name().equals("t_implosion") ? new V(x.name(), x.wand(), x.grid(), x.cam(), x.mobs(), x.castShot(), 2, x.timeout(), x.late(), x.extra(), x.mana()) : x)
                    .toList());
            keep.stream().filter(x -> x.name().equals("t_second_thoughts")).findFirst().ifPresent(x -> keep.add(
                    new V("t_second_thoughts_miss", x.wand(), x.grid(), x.cam(), List.of(), true, 1, x.timeout(), 30, Extra.NONE, x.mana())));
            signatureShots().stream().filter(x -> x.name().matches("a_sphere_(void|earth)")).forEach(keep::add);
            all.clear();
            all.addAll(keep);
        }
        if (ONLY.equals("filters")) {
            all.clear();
            filters();
            all.addAll(massive.stream().filter(v -> v.name().matches("m_(colossal_lance|dragons_exhale|event_horizon)")).toList());
            massive.clear();
        }
        if (ONLY.equals("charge")) {
            // The charge alone, part way, ready and let go too early
            all.clear();
            chargeShots();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("ready")) {
            // the wand just before ready and at ready, nothing written on the screen: the two must not look alike
            all.clear();
            Map<String, JsonObject> t = templates();
            String cone = ". . core . .\n. . cone . .\n. . frost . .\n. . frost . .\n. . power . .\n. . power . .\n. . . . .";
            for (double f : new double[]{0.9, 1}) {
                charge("own_small_fire", "andesite", layout(t.get("first_spark")), OWN, f, false);
                charge("own_medium_frost", "brass", cone, OWN, f, false);
                charge("own_massive_sunfall", "colossus", layout(t.get("sunfall")), OWN, f, false);
                charge("small_fire", "andesite", layout(t.get("first_spark")), CLOSE, f, false);
                charge("medium_frost", "brass", cone, MID, f, false);
            }
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("sculpt")) {
            // the modelled axe and dragon, with the HUD switched on: the cinematic itself must clear it
            all.clear();
            all.addAll(massive.stream().filter(x -> x.name().matches("m_(headsman|dragons_exhale)")).toList());
            // each once more from another camera
            for (V x : List.copyOf(all)) all.add(new V(x.name() + "_b", x.wand(), x.grid(), x.cam(), x.mobs(), x.castShot(), x.impacts(), x.timeout(), x.late(), x.extra(), x.mana()));
            massive.clear();
            then(() -> {
                mc().options.hideGui = false;
                cmd("gamemode survival @a");
                cmd("say the chat is on");
            });
        }
        if (ONLY.equals("ui")) {
            // every screen of the mod, then the small window
            all.clear();
            spineScreens();
            handling();
            templateList();
            grimoireScreens();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("spine")) {
            // The wand screen drawn as the wand (spine and branches)
            all.clear();
            log("Wand screens");
            spineScreens();
            templateList();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("cameras")) {
            // two casts of one massive, then what a player sees who is hit by someone else's massive
            all.clear();
            for (V m : massive) {
                if (!m.name().equals("m_siege_barrage")) continue;
                for (String n : new String[]{"_first", "_second"}) {
                    all.add(new V(m.name() + n, m.wand(), m.grid(), m.cam(), m.mobs(), m.castShot(), m.impacts(), m.timeout(),
                            m.late(), m.extra(), m.mana()));
                }
            }
            for (V v : all) variant(v);
            hitByAnother();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("blast")) {
            // the same spells without and with Power, then each element's blast and three of the biggest spells
            all.clear();
            filters();
            blasts();
            for (V m : massive) if (m.name().matches("m_(worldbreaker|sunfall|black_sun)")) variant(m);
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("group")) {
            all.clear();
            grouping();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("tutorial_screens")) {
            all.clear();
            tutorialScreens();
            templateList();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("tutorial")) {
            // the pictures of the demo guide
            all.clear();
            tutorial();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("escapement")) {
            // the three templates over their beats, the same from the caster's eyes, the Artillery Wand, then the screens
            all.clear();
            escapement();
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("showcase")) {
            // one very different spell per picture, and a fire burst as its caster sees it
            all.clear();
            showcase();
            for (V m : massive) {
                if (m.name().matches("m_(dragons_exhale|headsman|leviathans_breath|colossal_lance|artillery_strike|dive_bomber|cathedral|black_sun)")) variant(m);
            }
            then(VfxShoot::finish);
            return;
        }
        if (ONLY.equals("features")) {
            // Gravity Well, Ricochet, the training dummy and the Grimoire
            all.clear();
            features();
            for (V m : massive) if (m.name().equals("m_black_sun")) variant(m);
            then(VfxShoot::finish);
            return;
        }
        log(all.size() + " variants");
        for (V v : all) variant(v);
        if (!ONLY.equals("sculpt") && !ONLY.equals("smallc") && !ONLY.equals("templates") && !ONLY.equals("blade") && !ONLY.equals("artillery") && !ONLY.equals("lance") && !ONLY.equals("zenith") && !ONLY.equals("filters") && !ONLY.equals("vfx2")) polished();
        if (!ONLY.equals("sculpt") && !ONLY.equals("smallc") && !ONLY.equals("artillery") && !ONLY.equals("lance") && !ONLY.equals("zenith") && !ONLY.equals("filters") && !ONLY.equals("vfx2")) templateList();
        if (ONLY.equals("smallc")) charge("own_massive", "colossus", layout(templates().get("sunfall")), OWN, 1, false);
        then(VfxShoot::finish);
    }

    /** Every screen filter alone at a set piece's strength, over the same simple scene. */
    private static void filters() {
        Vec3 at = new Vec3(0.5, -58.5, 7);
        then(() -> {
            current = "filters";
            reset();
            for (String m : List.of(husk(0.5, 7), husk(-2.5, 8), husk(3.5, 8))) cmd(m);
            camera(Cam.WIDE);
        });
        waitTicks(30);
        List<ScreenFx.Filter> list = new ArrayList<>(List.of(ScreenFx.Filter.values()));
        list.add(0, null);
        for (ScreenFx.Filter f : list) {
            then(() -> {
                VfxRenderer.clear();
                var beam = new com.runemagic.client.vfx.VfxRibbon(List.of(at.add(0, -1.4, 0), at.add(0, 3, 0), at.add(0, 9, 0)), 0.9f, 30);
                beam.ramp = new int[]{0xFFC247, 0xFF7A1E};
                beam.alpha = 0.8f;
                VfxRenderer.add(beam);
                var ring = com.runemagic.client.vfx.VfxDecal.flat(at.add(0, -1.4, 0), 4, com.runemagic.client.vfx.VfxTextures.GROUND_CIRCLE, 0xFFFFFF);
                ring.holdTicks = 25;
                VfxRenderer.add(ring);
            });
            waitTicks(4);
            then(() -> {
                int passes = PostPipeline.debugFrames;
                if (f != null) ScreenFx.play(f, 1, f == ScreenFx.Filter.IMPACT_FRAME ? 4 : 14, 0xFF7A1E, at, new com.runemagic.client.vfx.FxSource(mc().player.getId(), 3, true));
                log("filter " + f + ", frames so far " + passes + ", available " + PostPipeline.available());
            });
            waitTicks(f == ScreenFx.Filter.RIPPLE || f == ScreenFx.Filter.SHOCK_FRONT || f == ScreenFx.Filter.CINEMA_FRAME ? 6 : 2);
            then(() -> shot("f", String.valueOf(f).toLowerCase(java.util.Locale.ROOT)));
            waitTicks(16);
        }
        boundary();
    }

    /** The element x shape signatures, plain casts on a short wand. */
    private static List<V> signatureShots() {
        List<String> casts = new ArrayList<>();
        for (String e : ELEMENTS) {
            casts.add("cone " + e);
            casts.add("sphere " + e);
        }
        casts.addAll(List.of("point storm", "line frost", "line earth", "chain void"));
        List<V> out = new ArrayList<>();
        for (String c : casts) {
            out.add(new V("a_" + c.replace(' ', '_'), "andesite", spine(c, 3, 6), Cam.NEAR, List.of(husk(0.5, 5.5)),
                    true, 1, 60, 14, Extra.NONE, 5000));
        }
        out.add(new V("a_trap_earth", "andesite", spine("trap earth", 3, 6), Cam.WIDE, List.of(), true, 1, 120, 20, Extra.TRAP, 5000));
        return out;
    }

    private static final Vec3 CLOSE = new Vec3(-1.9, -58.2, 3.0), MID = new Vec3(-3.2, -57.3, 4.2), FAR = new Vec3(-4.4, -56.8, 5.4),
            HUGE = new Vec3(-7.5, -56.0, 8.5), SKY = new Vec3(-15, -58.6, 15), OWN = null;

    private static void chargeShots() {
        Map<String, JsonObject> t = templates();
        charge("small_fire_point", "andesite", layout(t.get("first_spark")), CLOSE, 0.85, false);
        charge("small_frost_sphere", "andesite", layout(t.get("frost_grip")), CLOSE, 0.85, false);
        charge("medium_frost_cone", "brass", ". . core . .\n. . cone . .\n. . frost . .\n. . frost . .\n. . power . .\n. . power . .\n. . . . .", MID, 0.85, false);
        charge("small_life_chain", "mender", layout(t.get("round_of_tea")), MID, 0.85, false);
        charge("medium_void_line", "brass", ". . core . .\n. . line . .\n. . void . .\n. . void power .\n. . power . .\n. . power . .\n. . . . .", MID, 0.85, false);
        charge("large_storm_chain", "brass", ". . core . .\n. . chain . .\n. . storm . .\npower range storm power power\n. . power . .\n. . power . .\n. . . . .", FAR, 0.9, false);
        charge("large_earth_trap", "brass", ". . core . .\n. . trap . .\n. . earth . .\n. range earth power power\n. . power . .\n. . power . .\n. . . . .", FAR, 0.9, false);
        charge("large_fire_cone", "brass", ". . core . .\n. . cone . .\n. . fire . .\npower range fire power power\n. . power . .\n. . power . .\n. . . . .", FAR, 0.9, false);
        charge("large_uplift_pillar", "brass", ". . core . .\n. . pillar . .\n. . earth . .\n. range uplift power power\n. . power . .\n. . power . .\n. . . . .", FAR, 0.9, false);
        charge("massive_sunfall", "colossus", layout(t.get("sunfall")), HUGE, 0.35, false);
        charge("massive_sunfall", "colossus", layout(t.get("sunfall")), HUGE, 1, false);
        charge("massive_sunfall_sky", "colossus", layout(t.get("sunfall")), SKY, 1, false);
        charge("massive_event_horizon", "brass", layout(t.get("event_horizon")), HUGE, 0.85, false);
        charge("massive_colossal_lance", "brass", layout(t.get("colossal_lance")), HUGE, 0.85, false);
        charge("massive_communion", "mender", layout(t.get("great_communion")), HUGE, 0.85, false);
        charge("own_medium", "brass", ". . core . .\n. . cone . .\n. . frost . .\n. . frost . .\n. . power . .\n. . power . .\n. . . . .", OWN, 0.7, false);
        charge("own_massive", "colossus", layout(t.get("sunfall")), OWN, 0.85, false);
        charge("own_massive", "colossus", layout(t.get("sunfall")), OWN, 1, false);
        charge("fizzle", "brass", layout(t.get("event_horizon")), HUGE, 0.7, true);
    }

    /**
     * Holds a spell and shoots it once {@code fraction} of the way (1: a little after ready), from {@code from} or the
     * caster's own eyes with the HUD on; {@code drop} lets go first. The spell is never cast.
     */
    private static void charge(String name, String wand, String grid, Vec3 from, double fraction, boolean drop) {
        String label = drop ? "dropped" : fraction >= 1 ? "ready" : Math.round(fraction * 100) + "pc";
        int[] ticks = new int[2];
        then(() -> {
            current = name;
            reset();
            giveWand(wand, grid, 20000, List.of());
            mc().options.hideGui = from != null;
            mc().options.setCameraType(from == null ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
            Vec3 focus = from == SKY ? new Vec3(0.5, -49, 0.5) : from == HUGE ? new Vec3(0.5, -57, 0.5) : new Vec3(0.2, -58.9, 0.9);
            CinematicDirector.fixedPose = from == null ? null : pose(from, focus);
        });
        waitTicks(30);
        then(() -> {
            frameTimes(name + " idle");
            ticks[0] = ((WandItem) held().getItem()).castTicks(held(), true);
            mc().options.keyUse.setDown(true);
        });
        waitUntil("the hold", 20, () -> mc().player.isUsingItem());
        STEPS.add(new Step(() -> mc().player.getTicksUsingItem() >= (fraction >= 1 ? ticks[0] + 10 : Math.max(1, Math.round(ticks[0] * fraction))), false));
        if (drop) {
            then(() -> mc().options.keyUse.setDown(false));
            waitTicks(6);
        }
        then(() -> {
            mc().getToasts().clear();
            shot(name, label);
            log(name + " " + label + ": " + com.runemagic.client.vfx.Charges.debug() + ", " + VfxRenderer.liveParticles() + " particles");
            frameTimes(name);
            // another item in hand ends the charge without a cast
            IntegratedServer s = server();
            s.submit(() -> s.getPlayerList().getPlayers().forEach(p -> p.getInventory().clearContent())).join();
            mc().options.keyUse.setDown(false);
        });
        waitTicks(25);
        boundary();
    }

    private static V shape(String name, String grid, Cam cam, List<String> mobs) {
        return new V("s_" + name, "andesite", spine(grid.replace("core ", ""), 3, 6), cam, mobs, true, 1, 60, 0, Extra.NONE, 5000);
    }

    /** A chain of runes straight down the spine under the core (top centre), on a wand of that width and height. */
    private static String spine(String runes, int width, int height) {
        String[] r = runes.trim().split(" +");
        StringBuilder out = new StringBuilder();
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                String cell = col != width / 2 ? "." : row == 0 ? "core" : row - 1 < r.length ? r[row - 1] : ".";
                out.append(col == 0 ? "" : " ").append(cell);
            }
            if (row < height - 1) out.append('\n');
        }
        return out.toString();
    }

    /** Writes the frame times since the last call to the report, against which a spell's cost can be read. */
    private static void frameTimes(String what) {
        if (frames > 0) log(String.format(java.util.Locale.ROOT, "%s: frame %.2f ms average, %.2f ms worst, %d frames", what, frameSum / frames, frameWorst, frames));
        frames = 0;
        frameSum = frameWorst = 0;
    }

    private static void variant(V v) {
        int[] base = new int[3];
        then(() -> {
            current = v.name();
            if (ONLY.equals("sculpt")) CinematicDirector.debugStyle = v.name().endsWith("_b") ? "monument" : "long_take";
            reset();
            giveWand(v.wand(), v.grid(), v.mana(), List.of());
            for (String m : v.mobs()) cmd(m);
            // an empty tank only fails in survival (creative casts for free)
            if (v.mana() == 0) cmd("gamemode survival @a");
            camera(v.cam());
            // Side on and further off, so the sky point is in frame
            if (ONLY.equals("zenith") && v.cam() != Cam.CINE) {
                CinematicDirector.fixedPose = pose(new Vec3(-19.0, -52.0, 0.0), new Vec3(0.5, -53.5, 6.5));
            }
        });
        waitTicks(30);
        then(() -> frameTimes(v.name() + " idle"));
        if (v.cam() == Cam.CINE) {
            cinematic(v, base);
            return;
        }
        then(() -> {
            base[0] = FxClient.debugCasts;
            base[1] = FxClient.debugImpacts;
            base[2] = ((WandItem) held().getItem()).castTicks(held(), true);
            log(v.name() + ": hold " + base[2] + " ticks");
            mc().options.keyUse.setDown(true);
        });
        // a spell that takes time to cast: the charging glyph, halfway through the hold
        int[] held = {0};
        STEPS.add(new Step(() -> base[2] < 8 || v.mana() == 0 || ++held[0] >= base[2] / 2, false));
        then(() -> {
            if (base[2] >= 8 && v.mana() > 0) shot(v.name(), "0_hold");
        });
        // The key alone casts like a player; if this window takes no input, start the use directly once.
        int[] waited = {0};
        STEPS.add(new Step(() -> {
            if (FxClient.debugCasts > base[0] || v.mana() == 0 && waited[0] > base[2] + 2) return true;
            // a ready spell waits for the key to be let go
            if (mc().player.getTicksUsingItem() >= base[2] + 4) mc().options.keyUse.setDown(false);
            if (++waited[0] == 20 && !mc().player.isUsingItem()) {
                log(v.name() + ": key hold did not start the use, using the item directly");
                mc().gameMode.useItem(mc().player, InteractionHand.MAIN_HAND);
            }
            if (waited[0] > 400) throw new IllegalStateException("no cast");
            return false;
        }, false));
        then(() -> mc().options.keyUse.setDown(false));
        if (v.cam() == Cam.CINE) {
            int[] cine = {CinematicDirector.debugRequests, CinematicDirector.debugStarts};
            for (String[] f : new String[][]{{"8", "a"}, {"16", "b"}, {"16", "c"}}) {
                waitTicks(Integer.parseInt(f[0]));
                then(() -> {
                    shot(v.name(), "1_cinematic_" + f[1]);
                    Vec3 c = mc().gameRenderer.getMainCamera().getPosition();
                    log(String.format(java.util.Locale.ROOT, "%s: frame %s, cinematic playing %b, camera at %.1f %.1f %.1f",
                            v.name(), f[1], CinematicDirector.isPlaying(), c.x, c.y, c.z));
                });
            }
            then(() -> {
                log(v.name() + ": cinematic requests " + (CinematicDirector.debugRequests - cine[0]) + ", started "
                        + (CinematicDirector.debugStarts - cine[1]));
                // the rest from a fixed third camera, wide on the whole field
                CinematicDirector.fixedPose = pose(new Vec3(-13.0, -53.0, -7.0), new Vec3(0.5, -58.5, 7.0));
            });
        } else if (v.castShot()) {
            waitTicks(v.mana() == 0 ? 2 : 4);
            then(() -> shot(v.name(), "1_cast"));
            if (ONLY.equals("zenith")) {
                waitTicks(9);
                then(() -> shot(v.name(), "1_fall"));
            }
        }
        if (v.extra() == Extra.TRAP) {
            waitUntil("trap shown", 60, () -> FxClient.debugLastTrap != null);
            waitTicks(25);
            then(() -> shot(v.name(), "2_armed"));
            then(() -> {
                Vec3 at = FxClient.debugLastTrap;
                cmd(String.format(java.util.Locale.ROOT, "summon husk %.2f %.2f %.2f %s", at.x, at.y, at.z, MOB_TAG));
            });
        }
        if (v.extra() == Extra.ATTACK) {
            waitTicks(10);
            then(() -> {
                Entity target = null;
                for (Entity e : mc().level.entitiesForRendering()) {
                    if (e instanceof Husk && (target == null || e.distanceTo(mc().player) < target.distanceTo(mc().player))) target = e;
                }
                if (target == null) throw new IllegalStateException("no husk to strike");
                mc().gameMode.attack(mc().player, target);
                mc().player.swing(InteractionHand.MAIN_HAND);
                log(v.name() + ": struck the husk");
            });
        }
        if (ONLY.equals("smallc") && v.wand().equals("ward")) {
            // a standing shape has no impact of its own: two frames while it stands
            waitTicks(20);
            twin(v, "2_impact");
            waitTicks(40);
            twin(v, "3_late");
        } else if (v.impacts() > 0) {
            waitOrLog("impact", v.timeout(), () -> FxClient.debugImpacts >= base[1] + v.impacts());
            waitTicks(3);
            twin(v, v.extra() == Extra.TRAP ? "3_triggered" : "2_impact");
        } else {
            waitTicks(6);
            then(() -> shot(v.name(), "2_after"));
        }
        if (v.late() > 0 && !(ONLY.equals("smallc") && v.wand().equals("ward"))) {
            waitTicks(v.late());
            twin(v, "3_late");
        }
        waitTicks(v.cam() == Cam.CINE ? 60 : 30);
        then(() -> {
            log(v.name() + ": " + (FxClient.debugCasts - base[0]) + " cast(s), " + (FxClient.debugImpacts - base[1])
                    + " impact(s), " + VfxRenderer.liveParticles() + " particles left");
            if (v.mana() == 0) cmd("gamemode creative @a");
        });
        then(() -> frameTimes(v.name()));
        boundary();
    }

    /**
     * A massive cast with its cinematic: holds the use key like a player, shoots one frame mid-charge (still
     * first person) and each shot from the release as it plays (two frames each, three of the impact), logging the
     * camera, FOV, roll and sky.
     */
    private static void cinematic(V v, int[] base) {
        int[] cine = new int[3];
        then(() -> {
            base[0] = FxClient.debugCasts;
            base[1] = FxClient.debugImpacts;
            base[2] = ((WandItem) held().getItem()).castTicks(held(), true);
            cine[0] = CinematicDirector.debugCharges;
            cine[1] = CinematicDirector.debugRequests;
            cine[2] = CinematicDirector.debugStarts;
            CinematicDirector.debugClearGap();
            log(v.name() + ": hold " + base[2] + " ticks");
            mc().options.keyUse.setDown(true);
        });
        java.util.Set<String> taken = new java.util.HashSet<>();
        boolean[] seen = {false};
        int[] t = {0};
        int[] blow = {-1};
        STEPS.add(new Step(() -> {
            t[0]++;
            if (FxClient.debugCasts > base[0] || mc().player.getTicksUsingItem() >= base[2] + 4) mc().options.keyUse.setDown(false);
            // a blade's next-blow spell only resolves on a real hit: strike a husk shortly after the cast
            if (v.extra() == Extra.ATTACK && blow[0] < 0 && FxClient.debugCasts > base[0]) blow[0] = t[0];
            if (blow[0] >= 0 && t[0] == blow[0] + 12) {
                Entity target = null;
                for (Entity e : mc().level.entitiesForRendering()) {
                    if (e instanceof Husk && (target == null || e.distanceTo(mc().player) < target.distanceTo(mc().player))) target = e;
                }
                if (target != null) mc().gameMode.attack(mc().player, target);
                // a swing charge (a Cone or Line: Crimson Harvest) is released by the swing itself, as a player's click sends it
                mc().player.swing(InteractionHand.MAIN_HAND);
                log(v.name() + ": struck " + (target == null ? "nothing" : "a husk") + " for the next-blow"
                        + String.format(java.util.Locale.ROOT, " (attack strength %.2f)", mc().player.getAttackStrengthScale(0.5f)));
            }
            if (t[0] == 20 && !mc().player.isUsingItem() && FxClient.debugCasts == base[0]) {
                log(v.name() + ": key hold did not start the use, using the item directly");
                mc().gameMode.useItem(mc().player, InteractionHand.MAIN_HAND);
            }
            // mid-charge: the player still aims in their own view
            if (t[0] == Math.max(2, base[2] / 2) && FxClient.debugCasts == base[0]) {
                shot(v.name(), "0_charge");
                log(v.name() + ": mid-charge, camera " + (CinematicDirector.isPlaying() ? "MOVED" : "first person")
                        + ", " + mc().options.getCameraType());
            }
            double[] p = CinematicDirector.debugProgress();
            if (p != null) {
                seen[0] = true;
                if ((ONLY.equals("sculpt") || ONLY.equals("features") || ONLY.equals("blast") || ONLY.equals("showcase")) && t[0] % 4 == 0) shot(v.name(), String.format("2_t%03d", t[0]));
                // one frame in the middle of each shot, named by its place in the list
                String type = CinematicDirector.debugShot(), label = "1_" + (int) p[0] + "_" + type.toLowerCase(java.util.Locale.ROOT);
                if (taken.add("cut " + label)) log(v.name() + ": cut to " + label + " at tick " + t[0] + ", progress " + String.format(java.util.Locale.ROOT, "%.2f", p[1]));
                if (p[1] >= 0.3 && !type.equals("END") && taken.add(label)) {
                    shot(v.name(), label);
                    Vec3 c = mc().gameRenderer.getMainCamera().getPosition();
                    log(String.format(java.util.Locale.ROOT, "%s: %s, camera at %.1f %.1f %.1f, fov x%.2f, roll %.1f, sky %.2f, filters %d, passes %d, %s",
                            v.name(), label, c.x, c.y, c.z, CinematicDirector.debugFov(), CinematicDirector.debugRoll(),
                            com.runemagic.client.vfx.Spectacle.skyDarkness(c, 0), ScreenFx.debugPlayed, PostPipeline.debugPasses, ScreenFx.debugState));
                }
            }
            if (seen[0] && !CinematicDirector.isPlaying()) return true;
            if (!seen[0] && t[0] > base[2] + 80) {
                log(v.name() + ": NO CINEMATIC");
                return true;
            }
            if (t[0] > 600) throw new IllegalStateException("cinematic never ended");
            return false;
        }, false));
        waitTicks(10);
        then(() -> {
            mc().options.keyUse.setDown(false);
            log(v.name() + ": camera style " + CinematicDirector.debugStyleShown());
            log(v.name() + ": charges " + (CinematicDirector.debugCharges - cine[0]) + ", requests " + (CinematicDirector.debugRequests - cine[1])
                    + ", started " + (CinematicDirector.debugStarts - cine[2]) + ", " + (FxClient.debugCasts - base[0]) + " cast(s), "
                    + (FxClient.debugImpacts - base[1]) + " impact(s), barrages " + com.runemagic.client.vfx.BarrageFx.debugBarrages
                    + ", shells " + com.runemagic.client.vfx.BarrageFx.debugShells);
            frameTimes(v.name());
        });
        boundary();
    }

    /**
     * The packet a player gets whom another caster's massive Sphere hits from out of range (made up here: the
     * driver has one player, and a husk stands in as the caster), then that player's own view of it.
     */
    private static void hitByAnother() {
        then(() -> {
            current = "x_hit_by_another";
            reset();
            cmd(husk(0.5, 9.5));
            mc().options.setCameraType(CameraType.FIRST_PERSON);
            CinematicDirector.fixedPose = null;
            // the plain screen filters are drawn with the HUD
            mc().options.hideGui = false;
        });
        waitTicks(100);
        then(() -> shot("x_hit_by_another", "0_before"));
        then(() -> {
            Entity husk = null;
            for (Entity e : mc().level.entitiesForRendering()) if (e instanceof Husk) husk = e;
            if (husk == null) throw new IllegalStateException("no husk to cast");
            Vec3 me = mc().player.position().add(0, 0.9, 0), from = husk.getEyePosition();
            var element = new com.runemagic.vfx.FxEffect.Element("runemagic:frost", true, 3, 32, Map.of());
            var effect = new com.runemagic.vfx.FxEffect("runemagic:sphere", 32, Map.of("radius", 4.0), List.of(element));
            var impact = new com.runemagic.vfx.FxImpact(husk.getId(), 7, 0, com.runemagic.vfx.CastFx.MASSIVE, 0, effect, from,
                    me.subtract(from).normalize(), mc().player.position().add(0, 0.1, 3.5),
                    List.of(new com.runemagic.vfx.FxImpact.Hit(mc().player.getId(), me, Map.of())), List.of(), "");
            com.runemagic.ClientHooks.fx(new com.runemagic.vfx.FxBundle(false, null, List.of(impact)));
        });
        waitTicks(5);
        then(() -> {
            shot("x_hit_by_another", "1_hit");
            log("x_hit_by_another: filters played " + ScreenFx.debugPlayed + ", " + ScreenFx.debugState);
        });
        waitTicks(20);
        then(() -> {
            shot("x_hit_by_another", "2_clear");
            log("x_hit_by_another: after 1.25 s, " + ScreenFx.debugState);
            mc().options.hideGui = true;
        });
        boundary();
    }

    /** The template list of the grid screen: the full list, and a greyed-out row's tooltip. */
    private static void templateList() {
        then(() -> {
            current = "l_templates";
            reset();
            cmd("gamemode survival @a");
            cmd("clear @a");
            giveWand("brass", spine("point fire", 5, 7), 5000, List.of());
            camera(Cam.NEAR);
            CinematicDirector.fixedPose = null;
            mc().options.hideGui = false;
        });
        waitTicks(20);
        then(() -> mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND)));
        waitTicks(10);
        then(() -> {
            String want = Component.translatable("screen.runemagic.wand.templates").getString();
            for (var w : mc().screen.children()) {
                if (w instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals(want)) {
                    b.onPress();
                    return;
                }
            }
            throw new IllegalStateException("no Templates button");
        });
        waitTicks(10);
        then(() -> {
            mc().getToasts().clear();
            shot("l_templates", "1_list");
        });
        then(() -> {
            // hover the first row: its tooltip lists the runes the player lacks
            try {
                var s = mc().screen;
                int left = field(s, "left"), top = field(s, "top"), rowH = field(s, "rowH");
                pointAt(left + 60, top + rowH / 2.0);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        });
        waitTicks(5);
        then(() -> {
            mc().getToasts().clear();
            shot("l_templates", "2_tooltip");
            mc().setScreen(null);
            mc().options.hideGui = true;
            cmd("gamemode creative @a");
        });
        boundary();
    }

    private static int field(Object o, String name) throws ReflectiveOperationException {
        var f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.getInt(o);
    }

    /**
     * The shot from the variant's camera, then (for NEAR and WIDE) the same moment one tick later from about 6 blocks
     * off the first target, the distance a fight is seen at.
     */
    private static void twin(V v, String label) {
        then(() -> shot(v.name(), label));
        if (v.cam() != Cam.NEAR && v.cam() != Cam.WIDE || v.mobs().isEmpty()) return;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("summon \\w+ (\\S+) (\\S+) (\\S+)").matcher(v.mobs().get(0));
        if (!m.find()) return;
        Vec3 target = new Vec3(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)) + 1.0, Double.parseDouble(m.group(3)));
        then(() -> CinematicDirector.fixedPose = pose(target.add(-3.3, 1.9, -4.6), target));
        waitTicks(1);
        then(() -> {
            shot(v.name(), label + "_close");
            camera(v.cam());
        });
    }

    /** The polished runes: in the wand's grid screen (and its palette), in item frames, and in the hotbar and hand. */
    /** The grid screen of a few wands, as the player sees it (creative: every rune at hand). */
    private static void showcase() {
        Map<String, JsonObject> t = templates();
        then(() -> cmd("time set 12100"));
        List<String> crowd = List.of(walker(0.5, 6.5), walker(-2.0, 7.5), walker(3.0, 7), walker(1.5, 9));
        Vec3 side = new Vec3(-5.2, -57.2, 1.0), field = new Vec3(0.5, -58.6, 6.0);
        int[] at = {2, 3, 4, 5, 6, 8, 10, 12, 15, 20, 24, 28};
        after("c_slow_burn", "andesite", layout(t.get("slow_burn")), crowd, side, field, at);
        after("c_tesla_rail", "brass", layout(t.get("tesla_rail")), crowd, new Vec3(-2.4, -58.0, -1.6), new Vec3(1.2, -58.8, 8), at);
        after("c_implosion", "brass", layout(t.get("implosion")), List.of(walker(0.5, 3.0), walker(-2.0, 2.5), walker(3.0, 2), walker(1.5, -1.5)),
                new Vec3(-6.5, -55.9, -5.5), new Vec3(0.5, -58.8, 0.5), 4, 10, 18, 20, 22, 23, 24, 25, 26, 28, 30, 34, 40);
        after("c_anvil_drop", "artillery", layout(t.get("anvil_drop")), List.of(walker(0.5, 12.5), walker(-1.5, 13.5), "tp @a 0.5 -60 0.5 0 5"),
                new Vec3(-5.5, -57.6, 7.5), new Vec3(0.5, -57.6, 12.5), 4, 8, 10, 12, 14, 16, 18, 20, 22, 24, 28, 34);
        // the caster's own eyes, a burst round them
        after("c_own_eyes", "brass", spine("sphere fire power power power", 5, 7), crowd, null, null, 1, 2, 4, 6, 8, 12, 20);
        then(() -> CinematicDirector.fixedPose = null);
    }

    /** The spells of the demo guide: each one cast on a crowd, then its grid screen. */
    private static void tutorial() {
        Map<String, JsonObject> t = templates();
        then(() -> cmd("time set 12100"));
        List<String> crowd = List.of(walker(0.5, 6.5), walker(-1.5, 7.5), walker(2.5, 7), walker(1.5, 9));
        List<String> round = List.of(walker(0.5, 3.5), walker(-2.0, 2.5), walker(3.0, 2), walker(1.5, -1.5));
        Vec3 near = new Vec3(-3.6, -57.8, -1.4), ahead = new Vec3(0.6, -58.7, 5);
        Vec3 side = new Vec3(-5.2, -56.6, 0.5), field = new Vec3(0.5, -58.6, 6.0);
        Vec3 above = new Vec3(-6.0, -55.4, -5.0), self = new Vec3(0.5, -58.8, 0.5);
        after("t_first_spark", "andesite", layout(t.get("first_spark")), crowd, near, ahead, 1, 2, 3, 4, 5, 6, 8, 12);
        after("t_frost_burst", "andesite", ". core .\n. sphere .\n. frost .\n. . .\n. . .\n. . .", round, above, self, 2, 4, 6, 9, 14, 22);
        after("t_frost_grip", "andesite", layout(t.get("frost_grip")), round, above, self, 2, 4, 6, 9, 14, 22);
        after("t_cold_snap", "andesite", layout(t.get("cold_snap")), crowd, side, field, 3, 5, 7, 9, 12, 16, 22);
        after("t_rising_lance", "andesite", layout(t.get("rising_lance")), crowd, side, field, 6, 11, 13, 15, 18, 22, 28);
        then(() -> CinematicDirector.fixedPose = null);
        tutorialScreens();
    }

    private static void tutorialScreens() {
        Map<String, JsonObject> t = templates();
        String[][] screens = {
                {"andesite", "first_spark", layout(t.get("first_spark"))},
                {"andesite", "frost_burst", ". core .\n. sphere .\n. frost .\n. . .\n. . .\n. . ."},
                {"andesite", "frost_grip", layout(t.get("frost_grip"))},
                {"andesite", "cold_snap", layout(t.get("cold_snap"))},
                {"andesite", "rising_lance", layout(t.get("rising_lance"))},
                {"andesite", "jam", "point core .\nfire large_cog_double .\n. point .\n. . .\n. . .\n. . ."},
                {"andesite", "clockwork_gatling", layout(t.get("clockwork_gatling"))},
                {"brass", "colossal_lance", layout(t.get("colossal_lance"))},
        };
        for (String[] s : screens) {
            then(() -> {
                current = "t_screen";
                reset();
                giveWand(s[0], s[2], s[0].equals("brass") ? 2000 : 1000, List.of());
                camera(Cam.NEAR);
                mc().options.hideGui = false;
            });
            waitTicks(20);
            then(() -> {
                mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
                parkPointer();
            });
            waitTicks(30);
            then(() -> mc().getToasts().clear());
            waitTicks(3);
            then(() -> shot("t_screen", s[1]));
            then(() -> mc().setScreen(null));
            waitTicks(5);
        }
    }

    private static void escapement() {
        Map<String, JsonObject> t = templates();
        then(() -> cmd("time set 12600"));
        List<String> crowd = List.of(walker(0.5, 6.5), walker(-1.5, 7.5), walker(2.5, 7), walker(1.5, 9));
        Vec3 side = new Vec3(-5.2, -56.6, 0.5), field = new Vec3(0.5, -58.6, 6.0);
        after("e_gatling", "andesite", layout(t.get("clockwork_gatling")), crowd, new Vec3(-3.6, -57.8, -1.4), new Vec3(0.6, -58.7, 5), 1, 13, 25, 49, 73);
        after("e_gatling_eyes", "andesite", layout(t.get("clockwork_gatling")), crowd, null, null, 13, 25, 73);
        after("e_jackhammer", "brass", layout(t.get("jackhammer")), crowd, side, field, 10, 24, 36, 48, 60, 72);
        after("e_storm", "brass", layout(t.get("standing_storm")), crowd, side, field, 14, 22, 34, 46, 70, 82, 94);
        then(() -> CinematicDirector.fixedPose = null);
        for (String[] s : new String[][]{{"andesite", "clockwork_gatling"}, {"brass", "jackhammer"}}) {
            then(() -> {
                current = "e_screen";
                reset();
                giveWand(s[0], layout(t.get(s[1])), 5000, List.of());
                camera(Cam.NEAR);
                mc().options.hideGui = false;
            });
            waitTicks(20);
            then(() -> {
                mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
                int[] p = ((WandScreen) mc().screen).paletteCenter("runemagic:escapement");
                if (s[0].equals("brass")) pointAt(p[0], p[1]);
                else parkPointer();
            });
            waitTicks(30);
            then(() -> mc().getToasts().clear());
            waitTicks(3);
            then(() -> shot("e_screen", s[1]));
            then(() -> mc().setScreen(null));
            waitTicks(5);
        }
    }

    private static void blasts() {
        then(() -> cmd("time set 12100"));
        List<String> crowd = List.of(walker(0.5, 6.5), walker(-2.0, 7.5), walker(3.0, 7), walker(1.5, 9));
        Vec3 from = new Vec3(-3.2, -56.6, -4.5), focus = new Vec3(0.5, -58.6, 6.5);
        int[] at = {2, 4, 6, 8, 11, 16, 26, 40};
        String[][] casts = {{"earth_plain", "sphere earth"}, {"earth_power", "sphere earth power power"}, {"fire_plain", "sphere fire"},
                {"fire_power", "sphere fire power power power"}, {"storm_bolt_plain", "point storm"}, {"storm_bolt_power", "point storm power power power"},
                {"storm_power", "sphere storm power power"}, {"void_power", "sphere void power power"}, {"frost_power", "sphere frost power power"}};
        for (String[] c : casts) {
            int[] before = {0};
            then(() -> before[0] = com.runemagic.client.vfx.BlastFx.debugBlasts);
            after("b_" + c[0], "brass", spine(c[1], 5, 7), crowd, from, focus, at);
            then(() -> log("b_" + c[0] + ": " + (com.runemagic.client.vfx.BlastFx.debugBlasts - before[0]) + " blast(s), last force "
                    + com.runemagic.client.vfx.BlastFx.debugForce + ", filters available " + PostPipeline.available()));
        }
        then(() -> CinematicDirector.fixedPose = null);
    }

    private static void features() {
        Map<String, JsonObject> t = templates();
        then(() -> cmd("time set 12100"));
        Vec3 side = new Vec3(-6.5, -56.2, -2.5), field = new Vec3(0.5, -58.7, 6);
        List<String> crowd = List.of(walker(0.5, 6.5), walker(-2.5, 7.5), walker(3.5, 7), walker(2.0, 9.5), walker(-1.5, 4.5));
        after("g_sinkhole", "andesite", layout(t.get("sinkhole")), crowd, side, field, 6, 16, 30, 44);
        after("g_crush_depth", "andesite", layout(t.get("crush_depth")), crowd, side, field, 6, 14, 20, 23, 27, 34);
        after("g_gather_and_toss", "brass", layout(t.get("gather_and_toss")), crowd, side, field, 8, 20, 40, 56);
        // a bend between two walls: the bolt goes past the corner
        List<String> walls = List.of("fill -5 -60 9 7 -57 9 create:cut_andesite_bricks", "fill 7 -60 1 7 -57 9 create:cut_andesite_bricks",
                "fill -5 -60 1 -5 -57 9 create:cut_andesite_bricks", "fill -5 -60 -3 7 -58 -3 create:cut_andesite_bricks", husk(4.5, 5.5), husk(-2.5, 6.5), "execute as @a at @s run tp @s ~ ~ ~ -20 2");
        Vec3 above = new Vec3(-3.5, -53.2, -4.5), room = new Vec3(1.5, -59, 5.5);
        after("g_bank_shot", "andesite", layout(t.get("bank_shot")), walls, above, room, 2, 5, 8, 12);
        after("g_hall_of_mirrors", "brass", layout(t.get("hall_of_mirrors")), walls, above, room, 2, 5, 8, 11, 15);
        then(() -> cmd("time set 6000"));
        String dummy = "summon runemagic:training_dummy 0.5 -60 5.5 {Rotation:[180f,0f]}";
        Vec3 near = new Vec3(-2.2, -57.9, 1.4), straw = new Vec3(0.5, -58.4, 5.5);
        after("g_dummy_fire", "andesite", spine("point fire", 3, 6),
                List.of(dummy), near, straw, 8, 30);
        after("g_dummy_lance", "andesite", layout(t.get("rising_lance")), List.of(dummy, "tp @a 0.5 -60 -3.5 0 12"), new Vec3(-2.6, -57.6, 10.8), new Vec3(0.5, -58.2, 14.9), 60);
        after("g_dummy_crush", "andesite", layout(t.get("crush_depth")), List.of(dummy), near, straw, 44);
        // the Sentinel keeps firing from its honey; then its small grid
        after("g_sentinel", "sentinel", layout(t.get("four_gun_battery")), crowd, side, field, 12, 23, 34, 70);
        then(() -> {
            mc().options.hideGui = false;
            mc().options.setCameraType(CameraType.FIRST_PERSON);
            CinematicDirector.fixedPose = null;
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
            parkPointer();
        });
        waitTicks(20);
        then(() -> mc().getToasts().clear());
        waitTicks(3);
        then(() -> shot("g_sentinel", "screen"));
        then(() -> mc().setScreen(null));
        grimoireScreens();
    }

    private static void grimoireScreens() {
        Map<String, JsonObject> t = templates();
        // the Grimoire: four pages, its wheel, then its screen
        then(() -> {
            current = "g_grimoire";
            reset();
            IntegratedServer s = server();
            s.submit(() -> {
                for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                    ItemStack book = new ItemStack(item("runemagic:grimoire"));
                    String[] pages = {"gather_and_toss", "hall_of_mirrors", "dragons_exhale"};
                    for (int i = 0; i < pages.length; i++) {
                        com.runemagic.GrimoireItem.open(book, i);
                        book.set(ModContent.GRID.get(), WandGrid.of(Grid.parse(layout(t.get(pages[i])), "runemagic")));
                    }
                    com.runemagic.GrimoireItem.open(book, 0);
                    book.set(ModContent.MANA.get(), 3000);
                    p.getInventory().clearContent();
                    p.getInventory().setItem(0, book);
                    p.getInventory().selected = 0;
                }
            }).join();
            mc().options.hideGui = false;
            mc().options.setCameraType(CameraType.FIRST_PERSON);
            CinematicDirector.fixedPose = null;
        });
        waitTicks(50);
        then(() -> mc().getToasts().clear());
        waitTicks(3);
        then(() -> shot("g_grimoire", "0_in_hand"));
        then(() -> {
            if (!GrimoireWheel.open(mc())) throw new IllegalStateException("the wheel did not open");
        });
        waitTicks(10);
        then(() -> ((GrimoireWheel) mc().screen).point(1));
        waitTicks(6);
        then(() -> {
            mc().getToasts().clear();
            shot("g_grimoire", "1_wheel");
            mc().setScreen(null);
        });
        waitTicks(5);
        int[] scale = {0};
        then(() -> {
            scale[0] = mc().options.guiScale().get();
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
            parkPointer();
        });
        waitTicks(20);
        then(() -> shot("g_grimoire", "2_screen"));
        then(() -> {
            // the smallest window the game lays out for: 240 high
            int s = Math.max(1, mc().getWindow().getHeight() / 240);
            mc().options.guiScale().set(s);
            mc().resizeDisplay();
            log("small screen: scale " + s + ", " + mc().getWindow().getGuiScaledWidth() + " x " + mc().getWindow().getGuiScaledHeight());
        });
        waitTicks(10);
        then(() -> shot("g_grimoire", "3_screen_small"));
        then(() -> {
            mc().options.guiScale().set(scale[0]);
            mc().resizeDisplay();
            mc().setScreen(null);
            mc().options.hideGui = true;
        });
        waitTicks(5);
        boundary();
    }

    /** Casts once like a player and shoots at the given ticks after the cast, from a fixed camera. */
    private static void after(String name, String wand, String grid, List<String> setup, Vec3 from, Vec3 focus, int... at) {
        int[] casts = {0}, waited = {0};
        then(() -> {
            current = name;
            reset();
            giveWand(wand, grid, 20000, List.of());
            for (String c : setup) cmd(c);
            mc().options.hideGui = true;
            mc().options.setCameraType(from == null ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
            CinematicDirector.fixedPose = from == null ? null : pose(from, focus);
        });
        waitTicks(30);
        then(() -> {
            casts[0] = FxClient.debugCasts;
            mc().options.keyUse.setDown(true);
        });
        STEPS.add(new Step(() -> {
            if (FxClient.debugCasts > casts[0]) return true;
            if (mc().player.getTicksUsingItem() >= ((WandItem) held().getItem()).castTicks(held(), true) + 4) mc().options.keyUse.setDown(false);
            if (++waited[0] > 300) throw new IllegalStateException("no cast");
            return false;
        }, false));
        then(() -> mc().options.keyUse.setDown(false));
        int last = 0;
        for (int k : at) {
            waitTicks(k - last);
            last = k;
            then(() -> {
                shot(name, String.format("2_t%03d", k));
                StringBuilder where = new StringBuilder();
                for (Entity e : mc().level.entitiesForRendering()) {
                    if (e != mc().player) where.append(String.format(java.util.Locale.ROOT, " %s %.1f %.1f %.1f", e.getType().toShortString(), e.getX(), e.getY(), e.getZ()));
                }
                log(name + " t" + k + ":" + where);
            });
        }
        waitTicks(10);
        boundary();
    }

    /** A husk that moves: one without AI stands still whatever pulls it. */
    private static String walker(double x, double z) {
        return String.format(java.util.Locale.ROOT, "summon husk %.1f -60 %.1f {PersistenceRequired:1b,Rotation:[180f,0f],attributes:[{id:\"minecraft:generic.movement_speed\",base:0d}]}", x, z);
    }

    private static void spineScreens() {
        Map<String, JsonObject> t = templates();
        String[][] shots = {
                {"1_andesite_lightning_lance", "andesite", layout(t.get("lightning_lance"))},
                {"2_brass_dragons_exhale", "brass", layout(t.get("dragons_exhale"))},
                {"3_andesite_jam", "andesite", "point core .\nfire large_cog_double .\n. point .\n. . .\n. . .\n. . ."},
                {"4_colossus_worldbreaker", "colossus", layout(t.get("worldbreaker"))},
        };
        for (String[] shot : shots) {
            then(() -> {
                current = "w_spine";
                reset();
                giveWand(shot[1], shot[2], 5000, List.of());
                camera(Cam.NEAR);
                mc().options.hideGui = false;
            });
            waitTicks(20);
            then(() -> {
                mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
                parkPointer();
            });
            waitTicks(30);
            then(() -> mc().getToasts().clear());
            waitTicks(3);
            then(() -> shot("w_spine", shot[0]));
            then(() -> mc().setScreen(null));
            waitTicks(5);
        }
    }

    /** Several runes moved at once: a box over them, carried to free slots, refused on others, undone, taken out. */
    private static void grouping() {
        var a = new com.runemagic.engine.Cell(1, 2);
        var b = new com.runemagic.engine.Cell(2, 2);
        then(() -> {
            current = "u_group";
            reset();
            giveWand("brass", ". . core . .\n. . point . .\n. . fire power .\n. . . . .\n. . . . .\n. . . . .\n. . . . .", 1400, List.of());
            camera(Cam.NEAR);
            mc().options.hideGui = false;
        });
        waitTicks(20);
        then(() -> {
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
            WandScreen s = (WandScreen) mc().screen;
            int[] p = s.cellCenter(new com.runemagic.engine.Cell(1, 1)), q = s.cellCenter(new com.runemagic.engine.Cell(2, 3));
            s.mouseClicked(p[0], p[1], 0);
            pointAt(q[0], q[1]);
        });
        waitTicks(10);
        then(() -> {
            mc().getToasts().clear();
            shot("u_group", "1_box");
            WandScreen s = (WandScreen) mc().screen;
            int[] q = s.cellCenter(new com.runemagic.engine.Cell(2, 3)), p = s.cellCenter(b), t = s.cellCenter(new com.runemagic.engine.Cell(4, 2));
            s.mouseReleased(q[0], q[1], 0);
            check("the box selects the three runes", s.grouped() == 3);
            s.mouseClicked(p[0], p[1], 0);
            pointAt(t[0], t[1]);
        });
        waitTicks(6);
        then(() -> {
            shot("u_group", "2_carried");
            WandScreen s = (WandScreen) mc().screen;
            int[] t = s.cellCenter(new com.runemagic.engine.Cell(4, 2));
            s.mouseReleased(t[0], t[1], 0);
            check("all three moved two rows down", "runemagic:point".equals(s.pieceIn(a.offset(2, 0))) && "runemagic:fire".equals(s.pieceIn(b.offset(2, 0)))
                    && "runemagic:power".equals(s.pieceIn(b.offset(2, 1))) && s.pieceIn(a) == null && s.pieceIn(b) == null);
            check("they stay selected", s.grouped() == 3);
            s.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_UP, 0, 0);
            check("an arrow key moves them by one", "runemagic:point".equals(s.pieceIn(a.offset(1, 0))));
            int[] p = s.cellCenter(b.offset(1, 0)), core = s.cellCenter(new com.runemagic.engine.Cell(1, 2));
            s.mouseClicked(p[0], p[1], 0);
            pointAt(core[0], core[1]);
        });
        waitTicks(6);
        then(() -> {
            shot("u_group", "3_refused");
            WandScreen s = (WandScreen) mc().screen;
            int[] core = s.cellCenter(new com.runemagic.engine.Cell(1, 2)), shelf = s.paletteCenter("runemagic:fire"), p = s.cellCenter(b.offset(1, 0));
            s.mouseReleased(core[0], core[1], 0);
            check("no rune goes onto the core", "runemagic:point".equals(s.pieceIn(a.offset(1, 0))) && s.grouped() == 3);
            pointAt(p[0], p[1]);
            s.mouseClicked(p[0], p[1], 0);
            s.mouseReleased(shelf[0], shelf[1], 0);
            check("dropped on the rack, they leave the wand", s.pieceIn(a.offset(1, 0)) == null && s.pieceIn(b.offset(1, 0)) == null && s.grouped() == 0);
        });
        then(() -> mc().setScreen(null));
        waitTicks(3);
    }

    /** The wand screen in use: a note over a rune, a rune in hand over a slot, unsaved work, a polished rack; then an item note. */
    private static void handling() {
        then(() -> {
            current = "u_hand";
            reset();
            giveWand("brass", spine("cone frost", 5, 7), 1400, List.of());
            camera(Cam.NEAR);
            mc().options.hideGui = false;
        });
        waitTicks(20);
        then(() -> {
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
            int[] p = ((WandScreen) mc().screen).paletteCenter("runemagic:storm");
            pointAt(p[0], p[1]);
        });
        waitTicks(8);
        then(() -> mc().getToasts().clear());
        waitTicks(3);
        then(() -> shot("u_hand", "1_note"));
        then(() -> {
            WandScreen s = (WandScreen) mc().screen;
            int[] p = s.paletteCenter("runemagic:power"), c = s.cellCenter(new com.runemagic.engine.Cell(2, 3)), d = s.cellCenter(new com.runemagic.engine.Cell(2, 1));
            s.mouseClicked(p[0], p[1], 0);
            s.mouseReleased(p[0], p[1], 0);
            s.mouseClicked(c[0], c[1], 0);
            s.mouseReleased(c[0], c[1], 0);
            pointAt(d[0], d[1]);
        });
        waitTicks(4);
        then(() -> shot("u_hand", "2_placing"));
        then(() -> {
            // dragging runes about, with the power rune in hand and in slot c
            WandScreen s = (WandScreen) mc().screen;
            var cell = new com.runemagic.engine.Cell(2, 3);
            var other = new com.runemagic.engine.Cell(2, 1);
            String power = "runemagic:power";
            int[] p = s.paletteCenter(power), c = s.cellCenter(cell), d = s.cellCenter(other);
            s.mouseClicked(c[0], c[1], 1);
            check("right click empties the slot", s.pieceIn(cell) == null);
            drag(s, p, c);
            check("drag again from the rack onto the emptied slot", power.equals(s.pieceIn(cell)));
            drag(s, p, p);
            check("click on the rune in hand puts it away", s.inHand() == null);
            s.mouseClicked(d[0], d[1], 1);
            drag(s, c, d);
            check("drag from slot to slot moves the rune", power.equals(s.pieceIn(other)) && s.pieceIn(cell) == null);
            check("a moved rune leaves the hand", s.inHand() == null);
            drag(s, d, d);
            check("a lifted rune stays in the hand", power.equals(s.inHand()) && s.pieceIn(other) == null);
        });
        then(() -> {
            // a storm rune in hand over a slot where it meets the frost: the partners blink, the note says what comes
            mc().setScreen(null);
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
            WandScreen s = (WandScreen) mc().screen;
            int[] p = s.paletteCenter("runemagic:storm"), c = s.cellCenter(new com.runemagic.engine.Cell(2, 3));
            s.mouseClicked(p[0], p[1], 0);
            pointAt(c[0], c[1]);
        });
        waitTicks(6);
        then(() -> {
            mc().getToasts().clear();
            shot("u_hand", "4_synergy_preview");
            WandScreen s = (WandScreen) mc().screen;
            int[] c = s.cellCenter(new com.runemagic.engine.Cell(3, 2));
            pointAt(c[0] + 40, c[1] + 70);
        });
        waitTicks(6);
        then(() -> {
            shot("u_hand", "5_synergy_hand");
            mc().setScreen(null);
        });
        waitTicks(3);
        // a wand loaded past 95 %, one of its synergies pointed at
        then(() -> giveWand("andesite", ". core .\necho pillar split\n. fire .\npower storm power\n. zenith .\n. . .", 900, List.of()));
        waitTicks(20);
        then(() -> {
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
            pointAt(mc().getWindow().getGuiScaledWidth() - 90, 28 + 71 + 14 + 6);
        });
        waitTicks(30);
        then(() -> {
            mc().getToasts().clear();
            shot("u_hand", "6_overcharged");
            mc().setScreen(null);
        });
        // its sparks while it charges, first person then from the front
        waitTicks(5);
        then(() -> mc().options.keyUse.setDown(true));
        waitTicks(22);
        then(() -> {
            shot("u_hand", "7_overcharge_sparks");
            mc().options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        });
        waitTicks(8);
        then(() -> {
            shot("u_hand", "8_overcharge_front");
            mc().options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            mc().options.keyUse.setDown(false);
        });
        waitTicks(3);
        then(() -> {
            mc().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc().player));
            int w = mc().getWindow().getGuiScaledWidth(), h = mc().getWindow().getGuiScaledHeight();
            pointAt((w - 195) / 2 + 17, (h - 136) / 2 + 120);
        });
        waitTicks(5);
        then(() -> shot("u_hand", "3_item_note"));
        then(() -> mc().setScreen(null));
        waitTicks(3);
    }

    private static void drag(WandScreen s, int[] from, int[] to) {
        s.mouseClicked(from[0], from[1], 0);
        s.mouseReleased(to[0], to[1], 0);
    }

    private static void check(String what, boolean ok) {
        log((ok ? "check ok: " : "CHECK FAILED: ") + what);
    }

    private static void pointAt(double guiX, double guiY) {
        double k = mc().getWindow().getGuiScale();
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc().getWindow().getWindow(), guiX * k, guiY * k);
        try {
            int i = 0;
            for (String f : new String[]{"xpos", "ypos"}) {
                java.lang.reflect.Field field = net.minecraft.client.MouseHandler.class.getDeclaredField(f);
                field.setAccessible(true);
                field.setDouble(mc().mouseHandler, (i++ == 0 ? guiX : guiY) * k);
            }
        } catch (ReflectiveOperationException e) {
            log("could not move the pointer: " + e);
        }
    }

    private static void parkPointer() {
        // the pointer in a corner: no palette tooltip over the readout
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc().getWindow().getWindow(), 2, 2);
        try {
            for (String f : new String[]{"xpos", "ypos"}) {
                java.lang.reflect.Field field = net.minecraft.client.MouseHandler.class.getDeclaredField(f);
                field.setAccessible(true);
                field.setDouble(mc().mouseHandler, 2);
            }
        } catch (ReflectiveOperationException e) {
            log("could not park the pointer: " + e);
        }
    }

    private static String layout(JsonObject template) {
        StringBuilder grid = new StringBuilder();
        for (JsonElement row : template.getAsJsonArray("grid")) grid.append(row.getAsString()).append('\n');
        return grid.toString().strip();
    }

    private static void polished() {
        then(() -> {
            current = "p_polished";
            reset();
            // Cinder and Ice with its runes polished (cone, fire, fire, frost, sphere; the shaft stays plain).
            giveWand("brass", ". . core . .\n. . cone . .\n. . fire . .\n. . shaft fire .\n. . . on_hit .\n. . frost sphere .\n. . . . .",
                    5000, List.of(7, 12, 18, 27, 28));
            camera(Cam.NEAR);
        });
        waitTicks(20);
        then(() -> mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND)));
        waitTicks(20);
        then(() -> shot("p_polished", "1_grid_screen"));
        then(() -> mc().setScreen(null));
        waitTicks(5);
        then(() -> {
            cmd("tp @a 0.5 -60 -4 0 0");
            cmd("fill -3 -60 4 3 -57 4 minecraft:polished_andesite");
            String[] runes = {"fire", "frost", "storm", "void", "life"};
            IntegratedServer s = server();
            s.submit(() -> {
                var level = s.overworld();
                for (int i = 0; i < runes.length; i++) {
                    for (boolean pol : new boolean[]{false, true}) {
                        ItemFrame f = new ItemFrame(level, new BlockPos(-2 + i, pol ? -59 : -58, 3), Direction.NORTH);
                        f.setItem(rune(runes[i], pol));
                        level.addFreshEntity(f);
                    }
                }
            }).join();
            CinematicDirector.fixedPose = pose(new Vec3(0.5, -58.0, -0.4), new Vec3(0.5, -58.5, 3.5));
        });
        waitTicks(30);
        then(() -> shot("p_polished", "2_item_frames"));
        then(() -> CinematicDirector.fixedPose = pose(new Vec3(0.5, -58.3, 1.3), new Vec3(0.5, -58.5, 3.5)));
        waitTicks(3);
        then(() -> shot("p_polished", "2_item_frames_close"));
        then(() -> {
            IntegratedServer s = server();
            String[] runes = {"fire", "frost", "storm", "void"};
            s.submit(() -> {
                for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                    for (int i = 0; i < 4; i++) {
                        p.getInventory().setItem(1 + i, rune(runes[i], false));
                        p.getInventory().setItem(5 + i, rune(runes[i], true));
                    }
                    p.getInventory().selected = 5;
                }
            }).join();
            mc().player.getInventory().selected = 5;
            CinematicDirector.fixedPose = null;
            mc().options.hideGui = false;
            mc().options.setCameraType(CameraType.FIRST_PERSON);
            mc().getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc().getToasts().clear();
            mc().gui.getChat().clearMessages(false);
            cmd("tp @a 0.5 -60 -4 0 20");
        });
        waitTicks(30);
        then(() -> {
            mc().getToasts().clear();
            mc().gui.getChat().clearMessages(false);
        });
        waitTicks(2);
        then(() -> shot("p_polished", "3_hotbar_and_hand"));
        then(() -> {
            IntegratedServer s = server();
            String[] runes = {"fire", "frost", "storm", "earth", "life", "void", "point", "cone", "sphere"};
            s.submit(() -> {
                for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                    for (int i = 0; i < runes.length; i++) {
                        p.getInventory().setItem(9 + i, rune(runes[i], false));
                        p.getInventory().setItem(18 + i, rune(runes[i], true));
                    }
                }
            }).join();
        });
        // survival: in creative the inventory opens as the creative screen
        then(() -> cmd("gamemode survival @a"));
        waitTicks(5);
        then(() -> mc().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc().player)));
        for (int i = 0; i < 10; i++) {
            waitTicks(1);
            then(() -> mc().getToasts().clear());
        }
        then(() -> shot("p_polished", "4_inventory"));
        then(() -> {
            mc().setScreen(null);
            cmd("gamemode creative @a");
        });
        then(() -> {
            mc().options.hideGui = true;
            mc().options.setCameraType(CameraType.THIRD_PERSON_BACK);
        });
        boundary();
    }

    private static void finish() {
        log("done, " + shots + " shots");
        CinematicDirector.fixedPose = null;
        mc().options.keyUse.setDown(false);
        try {
            Files.createDirectories(out);
            Files.write(out.resolve("report.txt"), REPORT);
        } catch (IOException ex) {
            ex.printStackTrace();
        }
        mc().stop();
    }

    // ---- helpers ----

    static final String MOB_TAG = "{NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}";

    private static String husk(double x, double z) {
        return String.format(java.util.Locale.ROOT, "summon husk %.1f -60 %.1f %s", x, z, MOB_TAG);
    }

    private static String villager(double x, double z) {
        return String.format(java.util.Locale.ROOT,
                "summon villager %.1f -60 %.1f {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f],Health:8f}", x, z);
    }

    private static void reset() {
        Minecraft mc = mc();
        mc.options.keyUse.setDown(false);
        if (mc.screen != null) mc.setScreen(null);
        cmd("kill @e[type=!player]");
        cmd("fill -6 -60 -6 8 -50 14 minecraft:air");
        cmd("effect clear @a");
        cmd("tp @a 0.5 -60 0.5 0 6");
        VfxRenderer.clear();
        FxClient.debugLastTrap = null;
    }

    private static void camera(Cam cam) {
        // the cinematic only starts from the first-person view, as in play
        mc().options.setCameraType(cam == Cam.CINE ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        CinematicDirector.fixedPose = switch (cam) {
            // Three-quarter view from behind the wand hand (the caster faces +z, so their right is -x).
            case NEAR -> pose(new Vec3(-3.6, -57.6, -1.9), new Vec3(0.3, -59.0, 3.2));
            case WIDE -> pose(new Vec3(-7.0, -55.4, -5.0), new Vec3(0.5, -59.3, 4.0));
            case CINE -> null;
            // close on the wand tip, from in front and to the left of the caster
            case TIP -> pose(new Vec3(-0.9, -58.4, 2.3), new Vec3(0.1, -58.7, 1.2));
        };
    }

    private static CinematicDirector.Pose pose(Vec3 cam, Vec3 focus) {
        Vec3 d = focus.subtract(cam);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
        return new CinematicDirector.Pose(cam, yaw, pitch, true);
    }

    private static void shot(String variant, String label) {
        String name = variant + "_" + label;
        shots++;
        Screenshot.grab(new File(out.toString()), name + ".png", mc().getMainRenderTarget(), msg -> log("shot " + name));
    }

    private static Item item(String id) {
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        if (it == Items.AIR) throw new IllegalStateException("no item " + id);
        return it;
    }

    private static ItemStack rune(String piece, boolean polished) {
        ItemStack s = new ItemStack(item("runemagic:" + piece + "_rune"));
        if (polished) s.set(ModContent.POLISHED.get(), Unit.INSTANCE);
        return s;
    }

    /** Puts a fresh wand with this grid and honey in slot 0 of every player, the inventory otherwise empty. */
    private static void giveWand(String wand, String layout, int mana, List<Integer> polished) {
        IntegratedServer s = server();
        WandGrid g = WandGrid.of(Grid.parse(layout, "runemagic"));
        WandGrid grid = polished.isEmpty() ? g : new WandGrid(g.width(), g.height(), g.cells(), polished);
        Item it = item("runemagic:" + wand + "_wand");
        s.submit(() -> {
            for (ServerPlayer p : s.getPlayerList().getPlayers()) {
                ItemStack stack = new ItemStack(it);
                stack.set(ModContent.GRID.get(), grid);
                stack.set(ModContent.MANA.get(), mana);
                p.getInventory().clearContent();
                p.getInventory().setItem(0, stack);
                p.getInventory().selected = 0;
                p.getCooldowns().removeCooldown(it);
            }
        }).join();
        mc().player.getInventory().selected = 0;
    }

    /** The starter templates from the mod's data, by file name. */
    private static Map<String, JsonObject> templates() {
        Map<String, JsonObject> out = new TreeMap<>();
        var rm = server().getResourceManager();
        rm.listResources("template", id -> id.getNamespace().equals("runemagic") && id.getPath().endsWith(".json"))
                .forEach((id, res) -> {
                    try (Reader r = new InputStreamReader(res.open(), StandardCharsets.UTF_8)) {
                        String name = id.getPath().substring("template/".length(), id.getPath().length() - 5);
                        out.put(name, JsonParser.parseReader(r).getAsJsonObject());
                    } catch (IOException ex) {
                        log("template " + id + " unreadable: " + ex);
                    }
                });
        if (out.isEmpty()) throw new IllegalStateException("no templates found");
        return out;
    }

    private static IntegratedServer server() {
        return mc().getSingleplayerServer();
    }

    private static void cmd(String command) {
        IntegratedServer s = server();
        s.execute(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), command));
    }

    private static ItemStack held() {
        return mc().player.getMainHandItem();
    }

    private static void log(String line) {
        REPORT.add(line);
        System.out.println("[runemagic vfxshoot] " + line);
    }
}
