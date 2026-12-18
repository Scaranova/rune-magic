package com.runemagic.client;

import com.runemagic.ModContent;
import com.runemagic.WandItem;
import com.runemagic.engine.Cell;
import com.runemagic.engine.Grid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Dev-only scripted smoke test of M1 in a real client, enabled by {@code -Drunemagic.smoke=<report file>} (never set in
 * a normal game). In a singleplayer flat world it gives an andesite wand and runes to a survival player, builds three
 * grids through the grid screen's own click handlers, saves them (the C2S layout packet), casts with the normal use
 * path on husks, takes screenshots and writes a report. Test setup (gamemode, give, summon) uses server commands.
 */
public final class SmokeTest {

    static final String FIRE = ". core .\n. point .\n. fire .\n. . .\n. . .\n. . .";
    static final String ON_HIT = ". core .\n. point .\n. fire .\n. on_hit .\n. cone .\n. storm .";
    static final String OVER = ". core .\n. point .\n. fire .\n. . .\n. . .\n. . .";

    private record Step(int delay, Runnable action) {
    }

    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static final List<String> REPORT = new ArrayList<>();
    private static Path reportFile;
    private static int ticksInWorld;
    private static int wait;
    private static boolean started;

    private SmokeTest() {
    }

    public static void install(String report) {
        reportFile = Path.of(report);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void tick() {
        Minecraft mc = mc();
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
        if (!started) {
            if (++ticksInWorld < 100) return;
            started = true;
            mc.options.pauseOnLostFocus = false;
            plan();
        }
        if (wait > 0) {
            wait--;
            return;
        }
        Step step = STEPS.poll();
        if (step == null) return;
        try {
            step.action().run();
        } catch (RuntimeException ex) {
            log("STEP FAILED: " + ex);
            STEPS.clear();
            finish();
        }
        Step next = STEPS.peek();
        if (next != null) wait = next.delay();
    }

    private static void then(int delay, Runnable r) {
        STEPS.add(new Step(delay, r));
    }

    private static void plan() {
        then(0, () -> {
            log("M1 client smoke test");
            for (String c : List.of(
                    "gamerule sendCommandFeedback false", "gamerule doDaylightCycle false", "gamerule doMobSpawning false",
                    "gamerule doWeatherCycle false", "time set 6000", "weather clear", "kill @e[type=!player]",
                    "gamemode survival @a", "effect give @a minecraft:resistance infinite 4 true", "clear @a",
                    "tp @a 0.5 -60 0.5 0 0",
                    "give @a runemagic:andesite_wand[runemagic:mana=1000]",
                    "give @a runemagic:point_rune 2", "give @a runemagic:fire_rune 8", "give @a runemagic:power_rune 4",
                    "give @a runemagic:on_hit_rune 1", "give @a runemagic:storm_rune 1", "give @a runemagic:cone_rune 1")) {
                cmd(c);
            }
        });
        // 1. Fire + Point on one husk.
        then(30, () -> {
            cmd("summon husk 0.5 -60 5.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"smoke_a\"]}");
            mc().player.getInventory().selected = 0;
            log("holding: " + held());
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
        });
        then(10, () -> build(FIRE));
        then(5, () -> shot("01_screen_fire_point"));
        then(1, () -> {
            screen().pressSave();
            log("fire_rune in inventory before save: " + count("fire_rune"));
        });
        then(10, () -> {
            log("after save: grid on wand = " + held().get(ModContent.GRID.get()) + ", fire_rune left " + count("fire_rune"));
            log("before cast: husk A " + health("smoke_a") + " HP, honey " + WandItem.mana(held()));
            cast();
        });
        then(4, () -> shot("02_cast_fire_point"));
        then(30, () -> log("after cast: husk A " + health("smoke_a") + " HP, on fire " + onFire("smoke_a")
                + ", honey " + WandItem.mana(held())));
        // 2. OnHit: Point + Fire hits husk A, then a Cone + Storm from the hit point reaches husk B behind it.
        then(40, () -> {
            cmd("kill @e[type=husk]");
            cmd("summon husk 0.5 -60 5.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"smoke_a\"]}");
            cmd("summon husk 0.5 -60 8.5 {NoAI:1b,PersistenceRequired:1b,Tags:[\"smoke_b\"]}");
            mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND));
        });
        then(10, () -> build(ON_HIT));
        then(5, () -> shot("03_screen_on_hit"));
        then(1, () -> screen().pressSave());
        then(10, () -> {
            log("before cast: husk A " + health("smoke_a") + " HP, husk B " + health("smoke_b") + " HP, honey " + WandItem.mana(held()));
            cast();
        });
        then(4, () -> shot("04_cast_on_hit"));
        then(30, () -> log("after cast: husk A " + health("smoke_a") + " HP, husk B " + health("smoke_b")
                + " HP, honey " + WandItem.mana(held())));
        // 3. Over capacity: the preview shows the breaking cell and the server refuses the cast.
        // M1's runes cannot overfill a 256 wand, so a test datapack shrinks the andesite wand to 30 (Point + Fire = 34).
        then(20, () -> {
            shrinkAndesite();
            cmd("reload");
        });
        then(120, () -> mc().setScreen(new WandScreen(InteractionHand.MAIN_HAND)));
        then(10, () -> build(OVER));
        then(5, () -> {
            log("preview: " + (screen().result().ok() ? "ok" : screen().result().errors().get(0).message()));
            shot("05_screen_over_capacity");
        });
        then(1, () -> screen().pressSave());
        // Clear the earlier husks first and wait out their 20-tick death animation, so no corpse is in the shot.
        then(10, () -> {
            cmd("gamerule doMobLoot false");
            cmd("kill @e[type=!player]");
        });
        then(60, () -> {
            cmd("kill @e[type=item]");
            cmd("kill @e[type=experience_orb]");
            cmd("summon husk 0.5 -60 5.5 {NoAI:1b,PersistenceRequired:1b,CustomNameVisible:1b,Tags:[\"smoke_a\"]}");
            cmd("summon husk -1.7 -60 5.5 {NoAI:1b,PersistenceRequired:1b,CustomNameVisible:1b,Tags:[\"smoke_b\"]}");
        });
        then(15, () -> {
            log("before cast: husk A " + health("smoke_a") + " HP, husk B " + health("smoke_b") + " HP, honey " + WandItem.mana(held()));
            cast();
        });
        then(25, () -> {
            String a = health("smoke_a"), b = health("smoke_b");
            log("after cast: husk A " + a + " HP, husk B " + b + " HP, honey " + WandItem.mana(held()));
            label("smoke_a", "Target: " + a + "/20 HP");
            label("smoke_b", "Bystander: " + b + "/20 HP");
        });
        then(8, () -> shot("06_cast_refused"));
        then(10, SmokeTest::finish);
    }

    private static void finish() {
        log("done");
        try {
            Files.createDirectories(reportFile.toAbsolutePath().getParent());
            Files.write(reportFile, REPORT);
        } catch (IOException ex) {
            ex.printStackTrace();
        }
        mc().stop();
    }

    // ---- driving the screen ----

    private static WandScreen screen() {
        if (mc().screen instanceof WandScreen ws) return ws;
        throw new IllegalStateException("grid screen not open: " + mc().screen);
    }

    /** Clears the grid with right-clicks, then places every piece with palette and cell left-clicks. */
    private static void build(String layout) {
        WandScreen ws = screen();
        Grid g = Grid.parse(layout, "runemagic");
        for (int r = 0; r < g.height(); r++) {
            for (int c = 0; c < g.width(); c++) {
                int[] at = ws.cellCenter(new Cell(r, c));
                ws.mouseClicked(at[0], at[1], 1);
            }
        }
        for (int r = 0; r < g.height(); r++) {
            for (int c = 0; c < g.width(); c++) {
                String id = g.get(new Cell(r, c));
                if (id == null || id.equals(Grid.CORE_ID)) continue;
                if (!id.equals(ws.selected())) {
                    int[] p = ws.paletteCenter(id);
                    ws.mouseClicked(p[0], p[1], 0);
                }
                int[] at = ws.cellCenter(new Cell(r, c));
                ws.mouseClicked(at[0], at[1], 0);
            }
        }
        log("built:\n" + layout + "\n  preview: " + (ws.result().ok() ? "ok, stress " + ws.result().stress() + "/"
                + ws.result().capacity() + ", honey cost " + ws.result().manaCost() : ws.result().errors()));
    }

    private static void cast() {
        mc().gameMode.useItem(mc().player, InteractionHand.MAIN_HAND);
    }

    private static void shot(String name) {
        Screenshot.grab(mc().gameDirectory, "m1_" + name + ".png", mc().getMainRenderTarget(), msg -> log("shot " + name));
    }

    // ---- test setup and reads on the integrated server ----

    private static void cmd(String command) {
        IntegratedServer s = mc().getSingleplayerServer();
        s.execute(() -> s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), command));
    }

    private static void label(String tag, String text) {
        cmd("data merge entity @e[tag=" + tag + ",limit=1] {CustomName:'\"" + text + "\"'}");
    }

    private static void shrinkAndesite() {
        Path pack = mc().getSingleplayerServer().getWorldPath(LevelResource.DATAPACK_DIR).resolve("runemagic_smoke");
        try {
            Path wand = pack.resolve("data/runemagic/wand");
            Files.createDirectories(wand);
            Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":48,\"description\":\"smoke test\"}}");
            // The andesite wand with a capacity of 30 (same shape and slots as the shipped one).
            Files.writeString(wand.resolve("andesite.json"), "{\"name\":\"Andesite Wand\",\"width\":3,\"height\":6,"
                    + "\"core\":{\"row\":0,\"col\":1},\"slots\":[\"#C#\",\"###\",\".#.\",\"###\",\".#.\",\".#.\"],"
                    + "\"rpm\":32,\"capacity\":30,\"mana_capacity\":1000}");
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static LivingEntity husk(String tag) {
        IntegratedServer s = mc().getSingleplayerServer();
        return s.submit(() -> {
            for (var e : s.overworld().getAllEntities()) {
                if (e instanceof LivingEntity le && e.getTags().contains(tag)) return le;
            }
            return null;
        }).join();
    }

    private static String health(String tag) {
        LivingEntity e = husk(tag);
        return e == null ? "absent" : e.isAlive() ? String.format("%.1f", e.getHealth()) : "dead";
    }

    private static boolean onFire(String tag) {
        LivingEntity e = husk(tag);
        return e != null && e.isOnFire();
    }

    private static ItemStack held() {
        return mc().player.getMainHandItem();
    }

    private static int count(String path) {
        int n = 0;
        for (ItemStack s : mc().player.getInventory().items) {
            if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().equals(path)) n += s.getCount();
        }
        return n;
    }

    private static void log(String line) {
        REPORT.add(line);
        System.out.println("[runemagic smoke] " + line);
    }
}
