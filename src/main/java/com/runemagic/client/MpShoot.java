package com.runemagic.client;

import com.runemagic.RuneData;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.vfx.Charges;
import com.runemagic.client.vfx.FxClient;
import com.runemagic.engine.Grid;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Husk;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.File;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Dev only: on a dedicated server, casts a few spells with the real use key (hold, ready, release) and takes frames of
 * each ({@code ./gradlew runClient -Pmpshoot=<dir> -Pquickjoin=<host:port>}). The player must be an operator.
 */
public final class MpShoot {

    private static final String[] SPELLS = {"first_spark", "headsman", "dragons_exhale", "sunfall"};

    private static File out;
    private static int spell = -1, t, honey, casts, impacts, castAt, blowAt, heldAt, cinematics;
    private static boolean done;

    private MpShoot() {
    }

    static void install(String dir) {
        out = new File(dir);
        // Screenshot only makes the last folder
        new File(out, "screenshots").mkdirs();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick(Minecraft.getInstance()));
    }

    private static void tick(Minecraft mc) {
        if (done) return;
        t++;
        // the server is gone once told to stop: leave without waiting for a player
        if (spell >= SPELLS.length) {
            finish(mc);
            return;
        }
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (spell < 0) {
            if (t < 100) return;
            mc.options.pauseOnLostFocus = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            command(mc, "gamerule doDaylightCycle false");
            command(mc, "gamerule doMobSpawning false");
            command(mc, "time set 13000");
            command(mc, "weather clear");
            command(mc, "gamemode survival");
            command(mc, "effect give @s minecraft:resistance infinite 4 true");
            next(mc);
            return;
        }
        try {
            step(mc);
        } catch (RuntimeException ex) {
            log("FAILED " + SPELLS[spell] + ": " + ex);
            mc.options.keyUse.setDown(false);
            next(mc);
        }
    }

    private static void next(Minecraft mc) {
        spell++;
        t = 0;
        castAt = blowAt = heldAt = -1;
    }

    private static void step(Minecraft mc) {
        String name = SPELLS[spell];
        var template = RuneData.clientExtras().templates().stream().filter(x -> x.id().equals("runemagic:" + name))
                .findFirst().orElseThrow();
        if (t == 1) {
            command(mc, "kill @e[type=!minecraft:player]");
            command(mc, "tp @s 0.5 -60 0.5 0 6");
            WandGrid g = WandGrid.of(Grid.parse(String.join("\n", template.grid()), "runemagic"));
            int capacity = RuneData.client().wand(template.wand()).manaCapacity();
            String cells = g.cells().stream().map(c -> "\"" + c + "\"").collect(Collectors.joining(","));
            command(mc, "item replace entity @s hotbar.0 with " + template.wand() + "_wand[runemagic:grid={width:" + g.width()
                    + ",height:" + g.height() + ",cells:[" + cells + "],polished:[]},runemagic:mana=" + capacity + "]");
            mc.player.getInventory().selected = 0;
        }
        if (t == 5) {
            for (String at : List.of("0.5 -60 3.0", "-2.5 -60 9.5", "0.5 -60 10.5", "3.5 -60 9.5")) {
                command(mc, "summon minecraft:husk " + at + " {NoAI:1b,PersistenceRequired:1b,Silent:1b,Rotation:[180f,0f]}");
            }
        }
        if (t < 60) return;
        var stack = mc.player.getMainHandItem();
        if (heldAt < 0 && castAt < 0) {
            if (!(stack.getItem() instanceof WandItem)) throw new IllegalStateException("no wand in hand");
            // the first spell is also let go early once: no cast, no honey lost
            if (spell == 0 && t < 120) {
                if (t == 60) {
                    honey = WandItem.mana(stack);
                    casts = FxClient.debugCasts;
                    mc.options.keyUse.setDown(true);
                }
                if (t == 65) mc.options.keyUse.setDown(false);
                if (t == 110) {
                    log("early release: " + (FxClient.debugCasts - casts) + " cast(s), honey " + honey + " -> " + WandItem.mana(stack));
                }
                return;
            }
            heldAt = t;
            honey = WandItem.mana(stack);
            casts = FxClient.debugCasts;
            impacts = FxClient.debugImpacts;
            cinematics = CinematicDirector.debugStarts;
            CinematicDirector.debugClearGap();
            mc.options.keyUse.setDown(true);
            return;
        }
        WandItem wand = stack.getItem() instanceof WandItem w ? w : null;
        if (castAt < 0) {
            int ticks = wand == null ? 0 : wand.castTicks(stack, true);
            int held = mc.player.getTicksUsingItem();
            if (t == heldAt + 20 && !mc.player.isUsingItem() && FxClient.debugCasts == casts) {
                log(name + ": the key did not start the use, using the item directly");
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            }
            if (held == ticks / 2) shot(name + "_hold");
            // ready, then kept a while: the server says ready again meanwhile
            if (held == ticks + 40) {
                shot(name + "_ready");
                log(name + ": cast time " + ticks + ", held " + held + ", " + Charges.debug());
                mc.options.keyUse.setDown(false);
            }
            if (FxClient.debugCasts > casts) castAt = t;
            else if (t > heldAt + ticks + 120) throw new IllegalStateException("no cast after release, " + Charges.debug());
            return;
        }
        int since = t - castAt;
        // an imbued blade casts on its next hit
        if (name.equals("headsman")) {
            if (since == 20) {
                Entity target = null;
                for (Entity e : mc.level.entitiesForRendering()) {
                    if (e instanceof Husk && (target == null || e.distanceTo(mc.player) < target.distanceTo(mc.player))) target = e;
                }
                if (target != null) mc.gameMode.attack(mc.player, target);
                mc.player.swing(InteractionHand.MAIN_HAND);
                blowAt = t;
                log(name + ": struck " + (target == null ? "nothing" : "a husk at " + target.distanceTo(mc.player)));
            }
            if (blowAt >= 0 && t - blowAt <= 40 && (t - blowAt) % 3 == 0) shot(name + "_blow" + (t - blowAt));
        }
        if (since <= 90 && since % 6 == 3) shot(name + "_t" + since);
        if (since >= 140 && !CinematicDirector.isPlaying() || since > 600) {
            log(name + ": " + (FxClient.debugCasts - casts) + " cast(s), " + (FxClient.debugImpacts - impacts) + " impact(s), "
                    + (CinematicDirector.debugStarts - cinematics) + " cinematic(s), honey " + honey + " -> " + WandItem.mana(stack));
            next(mc);
        }
    }

    private static void finish(Minecraft mc) {
        if (t == 20 && mc.player != null) command(mc, "stop");
        if (t >= 40) {
            done = true;
            log("done");
            mc.stop();
        }
    }

    private static void command(Minecraft mc, String command) {
        mc.player.connection.sendCommand(command);
    }

    private static void shot(String name) {
        Screenshot.grab(out, name + ".png", Minecraft.getInstance().getMainRenderTarget(), msg -> log("shot " + name));
    }

    private static void log(String line) {
        System.out.println("[mpshoot] " + line);
    }
}
