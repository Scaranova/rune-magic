package com.runemagic.gametest;

import com.mojang.authlib.GameProfile;
import com.runemagic.Config;
import com.runemagic.ModContent;
import com.runemagic.Uplift;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.engine.Grid;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxPillar;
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
import net.minecraft.world.entity.Entity;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Pillar and Uplift: the column on the ground, the launch modifier on every shape, the PvP rules around it. */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class UpliftGameTests {

    private static final String TEMPLATE = "empty";
    private static final Vec3 CASTER = new Vec3(12.5, 0, 4.5);
    /** The ground spot the Pillar is aimed at, 8 blocks ahead of the caster. */
    private static final Vec3 SPOT = new Vec3(12.5, 0, 12.5);
    private static final float HEALTH = 100;
    /** A target player's health: Uplift's impact takes the PvP cap (12) per cast, and the tests cast several times. */
    private static final float VICTIM_HEALTH = 200;

    private static final String LANCE = ". core . / . pillar uplift / . earth . / . . . / . . . / . . .";
    /** Two Uplift in one effect (stack of 2: stat past the player cap), the Earth turned clockwise through a shaft. */
    private static final String DOUBLE_LANCE = ". . core . . / . . pillar uplift . / . . uplift . . / . . shaft . . / . . earth . . / . . . . . / . . . . .";
    private static final String SPHERE_UPLIFT = ". core . / . sphere uplift / . earth . / . . . / . . . / . . .";
    private static final String SPHERE_SLAM = ". core . / . sphere . / . earth . / . uplift . / . . . / . . .";
    private static final String ECHO_UPLIFT = ". core . / . point uplift / . earth . / . echo . / . . . / . . .";

    /** A mob in the column is launched after the 10-tick tell, nothing is launched before, and no block changes. */
    @GameTest(template = TEMPLATE, batch = "uplift_pillar", timeoutTicks = 200)
    public static void pillarLaunchesAMobAndChangesNoBlock(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, SPOT);
        double ground = pig.getY();
        double[] top = {ground};
        h.onEachTick(() -> top[0] = Math.max(top[0], pig.getY()));
        aimAt(h, p, SPOT);
        Map<BlockPos, BlockState> before = blocks(h);
        List<CustomPacketPayload> got = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, payload) -> got.add(payload);
        try {
            cast(h, p, "andesite_wand", LANCE);
        } finally {
            unsink();
        }
        List<FxPillar> tells = got.stream().filter(x -> x instanceof FxPillar).map(x -> (FxPillar) x).toList();
        check(tells.size() == 1, "one tell at cast: " + tells.size());
        FxPillar t = tells.get(0);
        check(t.delayTicks() == 10, "a 10-tick telegraph: " + t.delayTicks());
        check(t.centre().distanceTo(h.absoluteVec(SPOT)) < 1, "the tell is on the aimed ground: " + t.centre());
        check(t.radius() >= 1.5 && t.radius() <= 3 && t.height() == 8, "radius " + t.radius() + ", height " + t.height());
        check(t.lift() > 0, "a clockwise Uplift: the column launches: " + t.lift());
        check(t.upliftMain(), "one Uplift and one Earth: Uplift is the main rune, the tell says so");
        check(pig.getHealth() == HEALTH, "nothing happens during the telegraph");
        h.runAfterDelay(8, () -> check(top[0] - ground < 0.5 && pig.getHealth() == HEALTH, "still nothing before the column fires"));
        h.runAfterDelay(60, () -> {
            check(top[0] - ground > 2.5, "the pig was thrown into the air: rose " + (top[0] - ground));
            check(pig.getHealth() < HEALTH, "the column's element hit it");
            check(blocks(h).equals(before), "no block changed");
            h.succeed();
        });
    }

    /** Pillar alone does no launch. */
    @GameTest(template = TEMPLATE, batch = "uplift_pillar", timeoutTicks = 200)
    public static void pillarAloneLaunchesNothing(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, SPOT);
        double ground = pig.getY();
        double[] top = {ground};
        h.onEachTick(() -> top[0] = Math.max(top[0], pig.getY()));
        aimAt(h, p, SPOT);
        cast(h, p, "andesite_wand", ". core . / . pillar . / . earth . / . . . / . . . / . . .");
        h.runAfterDelay(50, () -> {
            check(pig.getHealth() < HEALTH, "the column still hit its target");
            check(top[0] - ground < 0.3, "but did not launch it: rose " + (top[0] - ground));
            h.succeed();
        });
    }

    /** Uplift works on a Sphere too: it is the modifier, not the shape. */
    @GameTest(template = TEMPLATE, batch = "uplift_sphere", timeoutTicks = 100)
    public static void upliftLaunchesWithASphere(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, CASTER.add(0, 0, 2));
        aimAt(h, p, SPOT);
        cast(h, p, "andesite_wand", SPHERE_UPLIFT);
        check(pig.getDeltaMovement().y > 0.7, "launched at once: " + pig.getDeltaMovement().y);
        h.succeed();
    }

    /** Counter-clockwise it slams an airborne target down, and leaves one on the ground alone. */
    @GameTest(template = TEMPLATE, batch = "uplift_sphere", timeoutTicks = 100)
    public static void counterClockwiseUpliftSlamsAirborneTargets(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob high = h.spawnWithNoFreeWill(EntityType.PIG, CASTER.add(0, 2, 2));
        high.setNoGravity(true);
        high.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        high.setDeltaMovement(Vec3.ZERO);
        Mob low = pig(h, CASTER.add(2, 0, 0));
        low.setOnGround(true);
        low.setDeltaMovement(Vec3.ZERO);
        aimAt(h, p, SPOT);
        cast(h, p, "andesite_wand", SPHERE_SLAM);
        check(high.getDeltaMovement().y < -1.0, "the airborne pig is driven down: " + high.getDeltaMovement().y);
        check(low.getDeltaMovement().y >= 0, "the pig on the ground is not pushed into it: " + low.getDeltaMovement().y);
        h.succeed();
    }

    private static final String TRIPLE_LANCE = ". . core . . / . . pillar uplift . / . . uplift . . / . . shaft uplift . / . . earth . . / . . . . . / . . . . .";

    /** Default rules: a player is launched like a mob and takes real, vanilla fall damage, beyond the 12 HP PvP cap. */
    @GameTest(template = TEMPLATE, batch = "uplift_pvp", timeoutTicks = 300)
    public static void aPlayerFacesTheWholeFall(GameTestHelper h) {
        ServerPlayer p = caster(h);
        ServerPlayer victim = victim(h, SPOT);
        aimAt(h, p, SPOT);
        h.runAfterDelay(80, () -> {
            h.getLevel().getServer().setPvpAllowed(true);
            cast(h, p, "brass_wand", TRIPLE_LANCE);
            h.runAfterDelay(11, () -> {
                double v = victim.getDeltaMovement().y;
                double rise = Uplift.heightOf(v);
                check(rise > Uplift.MAX_FALL + 8, "no height cap: the player rises " + rise + " blocks");
                // the column's impact already cost the PvP cap; the fall comes on top, as vanilla fall damage
                victim.invulnerableTime = 0;
                float hurt = victim.getHealth();
                victim.causeFallDamage((float) rise, 1, h.getLevel().damageSources().fall());
                float lost = hurt - victim.getHealth();
                check(lost > Config.PVP_DAMAGE_CAP.get().floatValue(), "the fall cost " + lost + " HP, over the PvP cap");
                check(Math.abs(lost - (rise - 3)) < 1.05 || victim.getHealth() <= 0, "vanilla fall damage: " + lost + " for " + rise);
                level(h).removePlayerImmediately(victim, Entity.RemovalReason.DISCARDED);
                h.succeed();
            });
        });
    }

    /** With both server options on: a player is launched at most four blocks high; its landing goes through the ledger, under the PvP multiplier. */
    // its own batch: it turns server options on, which the tests running beside it would see
    @GameTest(template = TEMPLATE, batch = "uplift_pvp_options", timeoutTicks = 300)
    public static void aPlayersLaunchIsCappedAndItsFallIsCharged(GameTestHelper h) {
        ServerPlayer p = caster(h);
        ServerPlayer victim = victim(h, SPOT);
        Mob pig = pig(h, SPOT.add(1, 0, 0));
        aimAt(h, p, SPOT);
        double[] mob = {0}, player = {0};
        h.runAfterDelay(80, () -> {
            h.getLevel().getServer().setPvpAllowed(true);
            Config.UPLIFT_PLAYER_HEIGHT_CAP.set(true);
            Config.DISPLACEMENT_FALL_UNDER_CAPS.set(true);
            // the impact and a charged landing share the cast's ledger: under the 12 HP PvP cap the impact alone fills
            // it and the landing would cost 0, so the cap is lifted here to see the landing's own charge
            Config.PVP_DAMAGE_CAP.set(1000.0);
            cast(h, p, "brass_wand", DOUBLE_LANCE);
            h.runAfterDelay(11, () -> {
                try {
                player[0] = victim.getDeltaMovement().y;
                mob[0] = pig.getDeltaMovement().y;
                check(player[0] > 0.3, "the player is launched: " + player[0]);
                check(Uplift.heightOf(player[0]) <= Uplift.MAX_FALL + 0.05, "at most four blocks: " + Uplift.heightOf(player[0]));
                check(mob[0] > player[0] + 0.2, "a mob in the same column goes higher (" + mob[0] + " vs " + player[0] + ")");
                victim.invulnerableTime = 0;
                float hurt = victim.getHealth();
                // the landing: vanilla would take 5 blocks - 3 = 2 HP; it is charged as at most 4 blocks (1 HP) x the PvP multiplier
                victim.causeFallDamage(5, 1, h.getLevel().damageSources().fall());
                float lost = hurt - victim.getHealth();
                float expected = Config.PVP_DAMAGE_MULTIPLIER.get().floatValue();
                check(Math.abs(lost - expected) < 0.05, "the landing cost " + lost + ", expected " + expected);
                } finally {
                    Config.UPLIFT_PLAYER_HEIGHT_CAP.set(false);
                    Config.DISPLACEMENT_FALL_UNDER_CAPS.set(false);
                    Config.PVP_DAMAGE_CAP.set(12.0);
                }
                level(h).removePlayerImmediately(victim, Entity.RemovalReason.DISCARDED);
                h.succeed();
            });
        });
    }

    /** Echo + Uplift on a player: the second launch is half as strong, a third within the window is cancelled. */
    @GameTest(template = TEMPLATE, batch = "uplift_pvp", timeoutTicks = 400)
    public static void echoUpliftHitsAPlayerTwiceAndTheSecondIsHalved(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Vec3 at = CASTER.add(0, 0, 3);
        ServerPlayer victim = victim(h, at);
        aimAt(h, p, at.add(0, 0.9, 0));
        double[] y = {0, 0, 0};
        h.runAfterDelay(80, () -> {
            h.getLevel().getServer().setPvpAllowed(true);
            victim.setDeltaMovement(Vec3.ZERO);
            cast(h, p, "andesite_wand", ECHO_UPLIFT);
            y[0] = victim.getDeltaMovement().y;
            check(y[0] > 0.3, "the first launch: " + y[0]);
            h.runAfterDelay(14, () -> {
                victim.setDeltaMovement(Vec3.ZERO);
                victim.fallDistance = 0;
            });
            h.runAfterDelay(17, () -> {
                y[1] = victim.getDeltaMovement().y;
                check(y[1] > 0.1, "the echo launches again: " + y[1]);
                check(Math.abs(y[1] / y[0] - 0.5) < 0.03, "the second launch is half the first: " + y[1] + " vs " + y[0]);
                victim.setDeltaMovement(Vec3.ZERO);
                cast(h, p, "andesite_wand", ECHO_UPLIFT);
                y[2] = victim.getDeltaMovement().y;
                check(y[2] < 0.05, "a third launch within the window is cancelled: " + y[2]);
                level(h).removePlayerImmediately(victim, Entity.RemovalReason.DISCARDED);
                h.succeed();
            });
        });
    }

    /** Mobs have no diminishing returns: the echo launches a pig as hard as the first hit. */
    @GameTest(template = TEMPLATE, batch = "uplift_sphere", timeoutTicks = 100)
    public static void echoUpliftLaunchesAMobTwiceAsHard(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, CASTER.add(0, 0, 3));
        aimAt(h, p, CASTER.add(0, 0.45, 3));
        cast(h, p, "andesite_wand", ECHO_UPLIFT);
        double first = pig.getDeltaMovement().y;
        check(first > 0.7, "launched: " + first);
        Vec3 home = pig.position();
        h.runAfterDelay(14, () -> {
            // back where the echo's aim finds it (a pig that flew up would be missed)
            pig.moveTo(home.x, home.y, home.z);
            pig.setDeltaMovement(Vec3.ZERO);
        });
        h.runAfterDelay(17, () -> {
            check(pig.getDeltaMovement().y > first * 0.7, "the echo launches it as hard again (a couple of ticks of drag later): " + pig.getDeltaMovement().y);
            h.succeed();
        });
    }

    private static final String COLOSSAL = ". . core . . / . . pillar uplift . / . . earth echo . / . . range uplift . / . . earth . . / . . . . . / . . . . .";
    private static final Vec3 SPOT2 = new Vec3(5.5, 0, 12.5);

    /** Uplift as the main rune is a damage spell: Rising Lance's impact hits harder than any small spell. */
    @GameTest(template = TEMPLATE, batch = "uplift_impact", timeoutTicks = 100)
    public static void risingLanceHitsHardOnItsOwn(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = pig(h, SPOT);
        aimAt(h, p, SPOT);
        cast(h, p, "andesite_wand", LANCE);
        h.runAfterDelay(12, () -> {
            double lost = HEALTH - pig.getHealth();
            // impact 20 + Earth 4 at 32 RPM, x1.63 for the size of the spell, before the pig lands
            check(Math.abs(lost - 39) < 0.1, "the column's impact: " + lost + " HP");
            h.succeed();
        });
    }

    /** Against a player the impact goes through the PvP rules: x0.6, then at most 12 HP per cast. */
    @GameTest(template = TEMPLATE, batch = "uplift_pvp", timeoutTicks = 300)
    public static void theImpactKeepsToThePvpCap(GameTestHelper h) {
        ServerPlayer p = caster(h);
        ServerPlayer victim = victim(h, SPOT);
        aimAt(h, p, SPOT);
        h.runAfterDelay(80, () -> {
            h.getLevel().getServer().setPvpAllowed(true);
            cast(h, p, "andesite_wand", LANCE);
            h.runAfterDelay(12, () -> {
                double lost = VICTIM_HEALTH - victim.getHealth();
                check(Math.abs(lost - Config.PVP_DAMAGE_CAP.get()) < 0.01, "the impact on a player: " + lost + " HP, the PvP cap");
                level(h).removePlayerImmediately(victim, Entity.RemovalReason.DISCARDED);
                h.succeed();
            });
        });
    }

    /**
     * Colossal Lance (a massive template) launches far higher than Rising Lance, at least twice, and its impact and its
     * echo together hit up to the brass cap (215) and no further.
     */
    @GameTest(template = TEMPLATE, batch = "uplift_massive", timeoutTicks = 120)
    public static void colossalLanceLaunchesTwiceAsHighAndHitsMuchHarder(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob small = pig(h, SPOT);
        Mob big = pig(h, SPOT2);
        big.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        big.setHealth(1000);
        List<FxPillar> tells = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, payload) -> {
            if (payload instanceof FxPillar t) tells.add(t);
        };
        double[] v = {0, 0}, first = {0};
        try {
            aimAt(h, p, SPOT);
            cast(h, p, "andesite_wand", LANCE);
            aimAt(h, p, SPOT2);
            cast(h, p, "brass_wand", COLOSSAL);
        } finally {
            unsink();
        }
        Vec3 home = big.position();
        h.runAfterDelay(11, () -> {
            v[0] = small.getDeltaMovement().y;
            v[1] = big.getDeltaMovement().y;
            double low = Uplift.heightOf(v[0]), high = Uplift.heightOf(v[1]);
            check(high >= 2 * low, "Colossal Lance throws " + high + " blocks high, Rising Lance " + low);
            check(tells.size() == 2 && tells.get(1).upliftMain(), "two tells, Uplift the main rune: " + tells);
            check(tells.get(1).lift() > tells.get(0).lift() * 2 - 0.01, "its lift says so too: " + tells);
            double lost = 1000 - big.getHealth();
            check(lost > 100 && lost < 120, "the first rise: " + lost + " HP");
            first[0] = lost;
        });
        h.runAfterDelay(20, () -> {
            // back on the ground for the second rise (in the air, the column would miss it)
            big.moveTo(home.x, home.y, home.z);
            big.setDeltaMovement(Vec3.ZERO);
            big.fallDistance = 0;
        });
        h.runAfterDelay(28, () -> {
            double lost = 1000 - big.getHealth();
            check(Math.abs(lost - 1.6 * first[0]) < 0.1, "the echo adds 60 %: " + lost + " HP");
            h.succeed();
        });
    }

    private static final String ON_HIT_PILLAR = ". core . / . point . / . fire . / . on_hit . / . pillar . / . earth .";
    private static final String DELAYED_PILLAR = ". core . / . point . / . fire . / . after_delay . / . pillar . / . earth .";

    /** A Pillar fired by an on-hit trigger stands under the hit, not a Pillar's range further on. */
    // one batch each: they watch the shared packet sink
    @GameTest(template = TEMPLATE, batch = "uplift_trigger_hit", timeoutTicks = 100)
    public static void anOnHitPillarStandsUnderTheHit(GameTestHelper h) {
        triggeredPillar(h, ON_HIT_PILLAR, 10);
    }

    /** The same for an after-delay trigger. */
    @GameTest(template = TEMPLATE, batch = "uplift_trigger_delay", timeoutTicks = 120)
    public static void aDelayedPillarStandsUnderTheHit(GameTestHelper h) {
        triggeredPillar(h, DELAYED_PILLAR, 30);
    }

    /**
     * A pig on a block 4 ahead is hit by the bolt, a second pig a Pillar's range (10) beyond it. The aim is level, so a
     * Pillar aimed onward from the hit would stand under the far pig.
     */
    private static void triggeredPillar(GameTestHelper h, String grid, int columnTick) {
        ServerPlayer p = caster(h);
        h.setBlock(12, 0, 8, net.minecraft.world.level.block.Blocks.STONE);
        Vec3 nearAt = new Vec3(12.5, 1, 8.5);
        Mob near = pig(h, nearAt);
        Mob far = pig(h, new Vec3(12.5, 0, 18.5));
        aimAt(h, p, nearAt.add(0, 0.45, 0));
        List<FxPillar> tells = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, payload) -> {
            if (payload instanceof FxPillar t) tells.add(t);
        };
        cast(h, p, "andesite_wand", grid);
        h.runAfterDelay(columnTick + 12, () -> {
            unsink();
            check(tells.size() == 1, "one column: " + tells.stream().map(FxPillar::centre).toList());
            Vec3 c = tells.get(0).centre(), want = h.absoluteVec(nearAt);
            check(Math.hypot(c.x - want.x, c.z - want.z) < 1 && Math.abs(c.y - want.y) < 0.2,
                    "the column stands on the block under the hit: " + c + " vs " + want);
            check(far.getHealth() == HEALTH && far.getActiveEffects().isEmpty(), "the pig a Pillar's range further on is untouched");
            check(near.getHealth() < HEALTH, "the hit pig takes the bolt and the column");
            h.succeed();
        });
    }

    // ---- fixture ----

    private static ServerLevel level(GameTestHelper h) {
        return h.getLevel();
    }

    static void unsink() {
        CastFxServer.sink = null;
        CastFxServer.players = ServerLevel::players;
    }

    private static ServerPlayer player(GameTestHelper h, String name) {
        ServerLevel level = h.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        ServerPlayer p = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(level.getServer(), connection, p, CommonListenerCookie.createInitial(profile, false));
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    static ServerPlayer caster(GameTestHelper h) {
        ServerPlayer p = player(h, "gametest");
        Vec3 at = h.absoluteVec(CASTER);
        p.moveTo(at.x, at.y, at.z, 0, 0);
        return p;
    }

    /** A target player in the level (it needs some ticks to lose its spawn invulnerability), held in place. */
    private static ServerPlayer victim(GameTestHelper h, Vec3 relative) {
        ServerPlayer v = player(h, "rm_victim");
        Vec3 at = h.absoluteVec(relative);
        v.moveTo(at.x, at.y, at.z, 0, 0);
        v.setNoGravity(true);
        v.getAttribute(Attributes.MAX_HEALTH).setBaseValue(VICTIM_HEALTH);
        v.setHealth(VICTIM_HEALTH);
        h.getLevel().addNewPlayer(v);
        return v;
    }

    static void aimAt(GameTestHelper h, ServerPlayer p, Vec3 relative) {
        p.lookAt(EntityAnchorArgument.Anchor.EYES, h.absoluteVec(relative));
    }

    static Mob pig(GameTestHelper h, Vec3 relative) {
        Mob m = h.spawnWithNoFreeWill(EntityType.PIG, relative);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(2 * HEALTH);
        m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        m.setHealth(HEALTH);
        return m;
    }

    static Map<BlockPos, BlockState> blocks(GameTestHelper h) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(h.absolutePos(new BlockPos(6, -1, 6)), h.absolutePos(new BlockPos(19, 10, 19)))) {
            out.put(q.immutable(), h.getLevel().getBlockState(q));
        }
        return out;
    }

    static ItemStack cast(GameTestHelper h, ServerPlayer p, String item, String text) {
        com.runemagic.engine.WandSpec spec = com.runemagic.RuneData.server().wand(((WandItem) ModContent.WANDS.get(item).get()).specId());
        int width = spec.width(), height = spec.height();
        String[] rows = text.split(" / ");
        List<String> cells = new ArrayList<>();
        for (int r = 0; r < height; r++) {
            String[] row = r < rows.length ? rows[r].trim().split(" +") : new String[0];
            for (int c = 0; c < width; c++) {
                String id = c < row.length ? row[c] : ".";
                cells.add(id.equals(".") ? "" : id.equals("core") ? Grid.CORE_ID : "runemagic:" + id);
            }
        }
        ItemStack wand = new ItemStack(ModContent.WANDS.get(item).get());
        wand.set(ModContent.GRID.get(), new WandGrid(width, height, cells));
        wand.set(ModContent.MANA.get(), 2000);
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        WandItem.reset();
        check(((WandItem) wand.getItem()).castNow(p, wand), item + " cast " + text);
        return wand;
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new GameTestAssertException(what);
    }
}
