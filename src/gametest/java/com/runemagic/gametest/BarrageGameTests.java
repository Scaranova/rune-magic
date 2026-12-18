package com.runemagic.gametest;

import com.mojang.authlib.GameProfile;
import com.runemagic.Barrage;
import com.runemagic.ModContent;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.engine.Cell;
import com.runemagic.engine.Grid;
import com.runemagic.engine.Spell;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxBarrage;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Artillery Strike: the sky barrage of an Artillery Wand's split Spheres. One batch per test: shells cross plots. */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class BarrageGameTests {

    private static final String TEMPLATE = "empty";
    /** On the ground: the "empty" plot is air over the flat world, whose surface is the plot's y 0. */
    private static final Vec3 CASTER = new Vec3(12.5, 0, 4.5);
    /** The ground spot aimed at, 12 blocks ahead of the caster. */
    private static final Vec3 SPOT = new Vec3(12.5, 0, 16.5);
    private static final float HEALTH = 100;
    private static final int MANA = 1000;

    /** Artillery Strike as in its template: three Spheres carrying Split 2, 2 and 1, eight shells. */
    private static final String STRIKE = ". . core . . / . . large_cog_half . . / . . sphere . . / split fire split fire . / "
            + ". echo earth sphere . / . split sphere fire . / fire shaft earth split earth / . . split . .";

    /** Eight shells over the spot, flare first; honey is charged once, at cast; the floor is left as it was. */
    @GameTest(template = TEMPLATE, batch = "barrage_strike", timeoutTicks = 200)
    public static void artilleryStrikeFallsAsABarrage(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, SPOT, true);
        aimAt(h, p, SPOT);
        BlockPos floor = BlockPos.containing(h.absoluteVec(SPOT)).below();
        BlockState before = h.getLevel().getBlockState(floor);
        List<CustomPacketPayload> got = new ArrayList<>();
        ItemStack wand;
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, payload) -> got.add(payload);
        try {
            wand = cast(h, p, STRIKE);
        } catch (RuntimeException e) {
            unsink();
            throw e;
        }
        int left = wand.getOrDefault(ModContent.MANA.get(), 0);
        check(left < MANA, "honey is charged at cast");
        List<FxBarrage> barrages = got.stream().filter(x -> x instanceof FxBarrage).map(x -> (FxBarrage) x).toList();
        check(barrages.size() == 1, "one barrage packet at cast: " + barrages.size());
        FxBarrage b = barrages.get(0);
        check(b.landings().size() == 8, "Split 2, 2 and 1 give 8 shells: " + b.landings().size());
        for (int i = 0; i < 8; i++) check(b.impactTicks().get(i) == 30 + 4 * i, "shell " + i + " lands at tick " + b.impactTicks().get(i));
        Vec3 centre = h.absoluteVec(SPOT);
        check(b.centre().distanceTo(centre) < 1, "the barrage is centred on the aim: " + b.centre());
        for (Vec3 l : b.landings()) {
            double flat = Math.hypot(l.x - b.centre().x, l.z - b.centre().z);
            check(flat <= 6.01, "a shell lands within the scatter radius: " + flat);
            check(Math.abs(l.y - (centre.y + 0.25)) < 0.01, "a shell lands on the floor: " + l.y);
        }
        h.runAfterDelay(28, () -> check(pig.getHealth() == HEALTH, "nothing is hit before the first shell lands"));
        h.runAfterDelay(100, () -> {
            unsink();
            List<Vec3> impacts = got.stream().filter(x -> x instanceof com.runemagic.vfx.FxBundle)
                    .flatMap(x -> ((com.runemagic.vfx.FxBundle) x).impacts().stream()).map(com.runemagic.vfx.FxImpact::end).toList();
            for (Vec3 l : b.landings()) check(impacts.stream().anyMatch(e -> e.distanceTo(l) < 1e-6), "no impact packet for the shell at " + l);
            check(pig.getHealth() < HEALTH, "the shells hit the creature on the spot");
            check(wand.getOrDefault(ModContent.MANA.get(), 0) == left, "honey is charged once");
            check(h.getLevel().getBlockState(floor) == before, "the floor is untouched");
            h.succeed();
        });
    }

    /** Aimed at a creature before a wall: shells whose scatter point is in the wall land on it, none inside it. */
    @GameTest(template = TEMPLATE, batch = "barrage_wall", timeoutTicks = 200)
    public static void barrageLandsInTheOpenBesideAWall(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, SPOT, true);
        for (int x = 6; x <= 19; x++) {
            for (int y = 0; y < 4; y++) h.setBlock(x, y, 18, net.minecraft.world.level.block.Blocks.STONE);
        }
        aimAt(h, p, SPOT);
        List<CustomPacketPayload> got = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, payload) -> got.add(payload);
        try {
            cast(h, p, STRIKE);
        } finally {
            unsink();
        }
        FxBarrage b = got.stream().filter(x -> x instanceof FxBarrage).map(x -> (FxBarrage) x).findFirst().orElseThrow();
        for (Vec3 l : b.landings()) check(!Barrage.solid(h.getLevel(), l), "a shell lands inside a block: " + l);
        h.runAfterDelay(100, () -> {
            check(pig.getHealth() < HEALTH, "the shells hit the creature before the wall");
            h.succeed();
        });
    }

    /** With every shell on one spot, a creature takes each Sphere once (3 hits) and the Echo once: 4, not 8 + 3. */
    @GameTest(template = TEMPLATE, batch = "barrage_once", timeoutTicks = 200)
    public static void barrageHitsACreatureOncePerSphere(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, SPOT, true);
        pig.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        pig.setHealth(1000); // the first three shells would kill an ordinary one
        aimAt(h, p, SPOT);
        // a server cap of 20 HP per target (the local run config's) would swallow the echo: count hits, not the cap
        double cap = com.runemagic.Config.MAX_DAMAGE_PER_CAST.get();
        com.runemagic.Config.MAX_DAMAGE_PER_CAST.set(1000.0);
        Barrage.scatterForTests = 0.0;
        try {
            cast(h, p, STRIKE);
        } finally {
            Barrage.scatterForTests = null;
            com.runemagic.Config.MAX_DAMAGE_PER_CAST.set(cap);
        }
        int[] drops = {0};
        float[] last = {pig.getHealth()};
        List<Long> when = new ArrayList<>();
        long start = h.getLevel().getGameTime();
        h.onEachTick(() -> {
            pig.clearFire(); // burning would add drops of its own
            if (pig.getHealth() < last[0]) {
                drops[0]++;
                when.add(h.getLevel().getGameTime() - start);
            }
            last[0] = pig.getHealth();
        });
        h.runAfterDelay(29, () -> check(drops[0] == 0, "hit before the first shell: " + when));
        h.runAfterDelay(120, () -> {
            check(drops[0] == 4, "8 shells and their echoes on one creature: 3 Spheres + 1 Echo expected, got " + when);
            h.succeed();
        });
    }

    /** Earth's knockback pushes away from where the shell burst, not away from the caster. */
    @GameTest(template = TEMPLATE, batch = "barrage_push", timeoutTicks = 200)
    public static void barragePushesAwayFromTheImpact(GameTestHelper h) {
        ServerPlayer p = caster(h);
        // beside the spot, across the caster's line: away from the burst is +x, away from the caster mostly +z
        Mob pig = pig(h, SPOT.add(2.5, 0, 0), false);
        aimAt(h, p, SPOT);
        Barrage.scatterForTests = 0.0;
        try {
            cast(h, p, STRIKE);
        } finally {
            Barrage.scatterForTests = null;
        }
        Vec3[] start = new Vec3[1];
        h.runAfterDelay(29, () -> start[0] = pig.position());
        h.runAfterDelay(33, () -> {
            Vec3 moved = pig.position().subtract(start[0]);
            check(moved.x > 0.5 && moved.x > Math.abs(moved.z), "pushed away from the burst: " + moved);
            h.succeed();
        });
    }

    /** No ground or creature in reach (here: the sky), or one too close: refused before any honey is spent. */
    @GameTest(template = TEMPLATE, batch = "barrage_fizzle", timeoutTicks = 40)
    public static void barrageWithNothingToStrikeCostsNoHoney(GameTestHelper h) {
        ServerPlayer p = caster(h);
        p.setXRot(-90);
        // the plot is encased: open its ceiling above the caster, so the aim meets nothing within throw_range
        BlockPos head = p.blockPosition();
        for (int dy = 1; dy <= 30; dy++) {
            if (!h.getLevel().getBlockState(head.above(dy)).isAir()) h.getLevel().setBlockAndUpdate(head.above(dy), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        ItemStack sky = prepare(p, STRIKE);
        WandItem.reset();
        check(!((WandItem) sky.getItem()).castNow(p, sky), "a barrage at the sky is refused");
        check(sky.getOrDefault(ModContent.MANA.get(), 0) == MANA, "no honey for a barrage at the sky");
        aimAt(h, p, CASTER.add(0, 0, 3));
        ItemStack close = prepare(p, STRIKE);
        WandItem.reset();
        check(!((WandItem) close.getItem()).castNow(p, close), "a barrage inside min_range is refused");
        check(close.getOrDefault(ModContent.MANA.get(), 0) == MANA, "no honey for a barrage inside min_range");
        h.succeed();
    }

    /** Shells interleave their Spheres, and at most 10 fall: every Sphere keeps at least one. */
    @GameTest(template = TEMPLATE, batch = "barrage_order")
    public static void barrageInterleavesAndStopsAtTen(GameTestHelper h) {
        List<Spell.Effect> effects = List.of(sphere(0, 4), sphere(1, 4), sphere(2, 1));
        List<Spell.Effect> order = Barrage.order(effects);
        check(order.size() == Barrage.MAX_SHELLS, "clamped to 10: " + order.size());
        check(order.subList(0, 3).equals(effects), "the first round has one shell of each Sphere");
        check(Collections.frequency(order, effects.get(2)) == 2, "Split 1 gives its Sphere 2 shells");
        List<Vec3> spread = Barrage.scatter(Vec3.ZERO, 6, 8, 42);
        check(spread.equals(Barrage.scatter(Vec3.ZERO, 6, 8, 42)), "the scatter depends only on its seed");
        for (Vec3 v : spread) check(v.length() <= 6 + 1e-9, "inside the disc: " + v);
        h.succeed();
    }

    // ---- fixture ----

    private static void unsink() {
        CastFxServer.sink = null;
        CastFxServer.players = ServerLevel::players;
    }

    private static Spell.Effect sphere(int col, double projectiles) {
        return new Spell.Effect(new Cell(0, col), "runemagic:sphere", 32, Map.of("projectiles", projectiles, "radius", 3.8),
                List.of(), List.of());
    }

    private static ServerPlayer caster(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "gametest");
        ServerPlayer p = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(level.getServer(), connection, p, CommonListenerCookie.createInitial(profile, false));
        p.setGameMode(GameType.SURVIVAL);
        Vec3 at = h.absoluteVec(CASTER);
        p.moveTo(at.x, at.y, at.z, 0, 0);
        return p;
    }

    private static void aimAt(GameTestHelper h, ServerPlayer p, Vec3 relative) {
        p.lookAt(EntityAnchorArgument.Anchor.EYES, h.absoluteVec(relative));
    }

    /** A pig standing on the floor at {@code relative}; {@code still}: it does not fall or drift. */
    private static Mob pig(GameTestHelper h, Vec3 relative, boolean still) {
        Mob m = h.spawnWithNoFreeWill(EntityType.PIG, relative);
        m.setNoGravity(still);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(2 * HEALTH);
        m.setHealth(HEALTH);
        return m;
    }

    private static ItemStack prepare(ServerPlayer p, String text) {
        String[] rows = text.split(" / ");
        List<String> cells = new ArrayList<>();
        for (String row : rows) {
            for (String c : row.trim().split(" +")) cells.add(c.equals(".") ? "" : c.equals("core") ? Grid.CORE_ID : "runemagic:" + c);
        }
        ItemStack wand = new ItemStack(ModContent.WANDS.get("artillery_wand").get());
        wand.set(ModContent.GRID.get(), new WandGrid(rows[0].trim().split(" +").length, rows.length, cells));
        wand.set(ModContent.MANA.get(), MANA);
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        return wand;
    }

    private static ItemStack cast(GameTestHelper h, ServerPlayer p, String text) {
        ItemStack wand = prepare(p, text);
        WandItem.reset();
        check(((WandItem) wand.getItem()).castNow(p, wand), "artillery_wand cast " + text);
        return wand;
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new GameTestAssertException(what);
    }
}
