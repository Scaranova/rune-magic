package com.runemagic.gametest;

import com.runemagic.Deliveries;
import com.runemagic.ModContent;
import com.runemagic.ShellEntity;
import com.runemagic.engine.Grid;
import com.runemagic.WandGrid;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxBarrage;
import com.runemagic.vfx.FxBundle;
import com.runemagic.vfx.FxImpact;
import com.runemagic.vfx.FxPillar;
import com.runemagic.vfx.FxZenith;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

import static com.runemagic.gametest.DeliveryGameTests.*;

/** Zenith: the spell comes from a point above the caster. Each test has its own batch (shared packet sink). */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class ZenithGameTests {

    private static final String LINE = ". core . / . line zenith / . fire . / . . . / . . . / . . .";
    private static final String BALL = ". core . / . sphere zenith / . fire . / . . . / . . . / . . .";
    private static final String PILLAR = ". core . / . pillar zenith / . earth . / . . . / . . . / . . .";
    private static final String BATTERY = ". . core . . / . . sphere zenith . / . split fire . . / . . . . . / . . . . . / . . . . . / . . . . . / . . . . .";

    @GameTest(template = TEMPLATE, batch = "zenith_line", skyAccess = true, timeoutTicks = 100)
    public static void aLineFromAboveStrikesTheTargetAfterItsTell(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 8), behind = target(h, EntityType.PIG, 11);
        h.setBlock(12, 1, 15, Blocks.OAK_PLANKS);
        List<CustomPacketPayload> sent = listen(p);
        step(() -> {
            cast(h, p, "andesite_wand", LINE);
            List<FxZenith> tells = of(sent, FxZenith.class);
            check(tells.size() == 1 && !tells.get(0).shell(), "one tell, not a shell: " + tells.size());
            Vec3 sky = tells.get(0).sky(), eye = p.getEyePosition();
            check(Math.abs(sky.y - eye.y - 12) < 0.01 && Math.hypot(sky.x - eye.x, sky.z - eye.z) < 0.01,
                    "12 above the caster: " + sky + " vs " + eye);
            check(tells.get(0).target().distanceTo(pig.getBoundingBox().getCenter()) < 1, "onto the aimed pig");
        });
        h.runAfterDelay(4, () -> step(() -> check(pig.getHealth() == HEALTH, "nothing is hit during the tell")));
        h.runAfterDelay(20, () -> finish(h, () -> {
            check(pig.getHealth() < HEALTH, "the ray struck the target");
            // a line from the wand pierces both; one from above ends at the target
            check(behind.getHealth() == HEALTH, "the pig behind is not on the downward ray");
            h.assertBlockPresent(Blocks.OAK_PLANKS, 12, 1, 15);
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_roof", skyAccess = true, timeoutTicks = 100)
    public static void aRoofClampsTheSkyPointAndShelters(GameTestHelper h) {
        ServerPlayer p = caster(h);
        for (int x = 11; x <= 13; x++) {
            for (int z = 3; z <= 5; z++) h.setBlock(x, 6, z, Blocks.STONE); // over the caster
            for (int z = 6; z <= 13; z++) h.setBlock(x, 5, z, Blocks.STONE); // over the target, across the downward ray
        }
        Mob pig = target(h, EntityType.PIG, 8);
        List<CustomPacketPayload> sent = listen(p);
        step(() -> {
            cast(h, p, "andesite_wand", LINE);
            Vec3 sky = of(sent, FxZenith.class).get(0).sky(), stop = of(sent, FxZenith.class).get(0).target();
            check(stop.z < h.absoluteVec(new Vec3(0, 0, 6)).z + 0.01 && stop.distanceTo(pig.getBoundingBox().getCenter()) > 5,
                    "the tell stops at the roof: " + stop);
            double roof = h.absoluteVec(new Vec3(0, 6, 0)).y;
            check(sky.y < roof && sky.y > roof - 1, "just under the roof: " + sky.y + " vs " + roof);
        });
        h.runAfterDelay(20, () -> finish(h, () -> {
            check(pig.getHealth() == HEALTH, "the roof over the pig stops the ray");
            h.assertBlockPresent(Blocks.STONE, 12, 5, 12);
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_sphere", skyAccess = true, timeoutTicks = 100)
    public static void aSphereIsDroppedOnTheTarget(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob near = target(h, EntityType.PIG, 1.5), far = target(h, EntityType.PIG, 10);
        // the near pig stands beside the aim, so the sight passes it
        near.setPos(near.getX() + 2, near.getY(), near.getZ());
        listen(p);
        cast(h, p, "andesite_wand", BALL);
        h.runAfterDelay(20, () -> finish(h, () -> {
            check(far.getHealth() < HEALTH, "the sphere burst on the target");
            check(near.getHealth() == HEALTH, "not around the caster");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_pillar", timeoutTicks = 100)
    public static void aPillarIgnoresZenith(GameTestHelper h) {
        ServerPlayer p = caster(h);
        h.setBlock(12, 1, 10, Blocks.STONE);
        List<CustomPacketPayload> sent = listen(p);
        cast(h, p, "andesite_wand", PILLAR);
        h.runAfterDelay(20, () -> finish(h, () -> {
            check(of(sent, FxPillar.class).size() == 1, "the column as usual");
            check(of(sent, FxZenith.class).isEmpty(), "no sky tell");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_battery", skyAccess = true, timeoutTicks = 120)
    public static void artilleryShellsLeaveTheSkyPoint(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 12);
        List<CustomPacketPayload> sent = listen(p);
        step(() -> {
            cast(h, p, "artillery_wand", BATTERY);
            List<FxZenith> tells = of(sent, FxZenith.class);
            check(tells.size() == 2 && tells.stream().allMatch(FxZenith::shell), "a tell per shell: " + tells.size());
            check(tells.get(0).target().distanceTo(tells.get(1).target()) > 1, "each its own spot");
            check(all(h, ShellEntity.class).isEmpty(), "no shell during the tell");
        });
        h.runAfterDelay(13, () -> step(() -> {
            List<ShellEntity> shells = all(h, ShellEntity.class);
            check(shells.size() == 2, "both shells in the air: " + shells.size());
            check(shells.stream().allMatch(s -> s.getY() > p.getEyeY() + 4), "coming down from above");
        }));
        h.runAfterDelay(60, () -> finish(h, () -> {
            check(of(sent, FxBarrage.class).isEmpty(), "not Artillery Strike's barrage");
            check(all(h, ShellEntity.class).isEmpty(), "both landed");
            check(pig.getHealth() < HEALTH, "the shells hit around the aim");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_shell_roof", skyAccess = true, timeoutTicks = 120)
    public static void shellsUnderALowRoofStillReachTheirSpot(GameTestHelper h) {
        ServerPlayer p = caster(h);
        for (int x = 9; x <= 15; x++) {
            for (int z = 2; z <= 23; z++) h.setBlock(x, 6, z, Blocks.STONE);
        }
        Mob pig = target(h, EntityType.PIG, 18);
        listen(p);
        cast(h, p, "artillery_wand", BATTERY);
        h.runAfterDelay(40, () -> finish(h, () -> {
            check(pig.getHealth() < HEALTH, "the shells flew level under the roof to the far target");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_split", skyAccess = true, timeoutTicks = 100)
    public static void splitStrikesTheAimAndBesideIt(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 8);
        List<CustomPacketPayload> sent = listen(p);
        step(() -> {
            cast(h, p, "andesite_wand", ". core . / split line zenith / . fire . / . . . / . . . / . . .");
            List<FxZenith> tells = of(sent, FxZenith.class);
            check(tells.size() == 2, "a tell per copy: " + tells.size());
            Vec3 at = pig.getBoundingBox().getCenter();
            check(tells.get(0).target().distanceTo(at) < 1, "one strike on the aimed pig: " + tells.get(0).target());
            check(Math.abs(tells.get(1).target().distanceTo(at) - 2) < 0.5, "the other beside it: " + tells.get(1).target());
        });
        h.runAfterDelay(20, () -> finish(h, () -> {
            check(pig.getHealth() < HEALTH, "the pig was struck");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_uplift", skyAccess = true, timeoutTicks = 100)
    public static void upliftStillLaunchesOnAHitFromAbove(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 8);
        listen(p);
        cast(h, p, "andesite_wand", ". core . / uplift line zenith / . fire . / . . . / . . . / . . .");
        h.runAfterDelay(10, () -> finish(h, () -> {
            check(pig.getHealth() < HEALTH, "struck from above");
            check(pig.getDeltaMovement().y > 0.7, "and launched upwards: " + pig.getDeltaMovement().y);
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_drone", skyAccess = true, timeoutTicks = 160)
    public static void theSentinelDroneStrikesFromAboveItself(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob husk = target(h, EntityType.HUSK, 8);
        List<CustomPacketPayload> sent = listen(p);
        cast(h, p, "sentinel_wand", ". . core . . / . . point zenith . / . . fire . . / . . . . . / . . . . .");
        h.runAfterDelay(100, () -> finish(h, () -> {
            check(of(sent, FxZenith.class).size() >= 1, "the shot has a sky tell");
            check(of(sent, FxZenith.class).get(0).follow() == husk.getId(), "the drone's strike follows its target");
            check(husk.getHealth() < HEALTH, "the shot from above hit");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_blade", skyAccess = true, timeoutTicks = 100)
    public static void aBladeThrustComesFromAbove(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 2);
        List<CustomPacketPayload> sent = listen(p);
        cast(h, p, "blade_wand", ". core . / . line zenith / . fire . / . . . / . . . / . . . / . . .");
        h.runAfterDelay(2, () -> step(() -> {
            strength(p, 1000);
            Deliveries.tickCharges(p);
            swing(p);
            Deliveries.tickCharges(p);
            check(Deliveries.charges(p) == 0 && pig.getHealth() == HEALTH, "the swing starts the tell");
        }));
        h.runAfterDelay(20, () -> finish(h, () -> {
            check(of(sent, FxZenith.class).size() == 1, "one sky tell");
            check(pig.getHealth() < HEALTH, "struck from above");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_cone", skyAccess = true, timeoutTicks = 100)
    public static void aConeFromAboveCarriesItsRealLengthAndANarrowedFootprint(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 5), inside = target(h, EntityType.PIG, 5), outside = target(h, EntityType.PIG, 5);
        inside.setPos(inside.getX() + 3, inside.getY(), inside.getZ());
        outside.setPos(outside.getX() + 5, outside.getY(), outside.getZ());
        List<CustomPacketPayload> sent = listen(p);
        step(() -> cast(h, p, "andesite_wand", ". core . / . cone zenith / . fire . / . . . / . . . / . . ."));
        h.runAfterDelay(20, () -> finish(h, () -> {
            FxZenith tell = of(sent, FxZenith.class).get(0);
            double length = tell.sky().distanceTo(tell.target());
            FxImpact cone = of(sent, FxBundle.class).stream().flatMap(b -> b.impacts().stream()).findFirst().orElseThrow();
            double range = cone.effect().stats().get("range"), angle = cone.effect().stats().get("angle_degrees");
            check(Math.abs(range - length - 1) < 0.1, "the packet carries the real length: " + range + " vs " + length);
            double footprint = length * Math.tan(Math.toRadians(angle / 2));
            check(footprint <= 1.5 * 6 * Math.tan(Math.toRadians(22.5)) + 0.01, "footprint " + footprint);
            check(pig.getHealth() < HEALTH && inside.getHealth() < HEALTH, "hit inside the narrowed cone: " + pig.getHealth() + " " + inside.getHealth()
                    + " angle " + angle + " length " + length + " at " + inside.position() + " " + tell.target() + " " + tell.sky());
            check(outside.getHealth() == HEALTH, "not beyond the capped footprint");
        }));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_mender", skyAccess = true, timeoutTicks = 100)
    public static void aMenderLocksFromTheEyeAsFromTheHand(GameTestHelper h) {
        ServerPlayer p = caster(h);
        var ally = (net.minecraft.world.entity.animal.Wolf) target(h, EntityType.WOLF, 8);
        ally.setOwnerUUID(p.getUUID()); // a Mender only helps allies
        ally.setPos(ally.getX() + 1.5, ally.getY(), ally.getZ()); // beside the crosshair, within lock_radius
        List<CustomPacketPayload> sent = listen(p);
        step(() -> {
            cast(h, p, "mender_wand", ". core . / . point zenith / . life . / . . . / . . . / . . . / . . .");
            Vec3 stop = of(sent, FxZenith.class).get(0).target();
            check(stop.distanceTo(ally.getBoundingBox().getCenter()) < 0.6, "the strike is aimed at the locked ally: " + stop);
        });
        h.runAfterDelay(20, () -> finish(h, () -> check(ally.getHealth() > HEALTH, "the locked ally was healed: " + ally.getHealth())));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_dodge", skyAccess = true, timeoutTicks = 100)
    public static void aManualCastKeepsItsSpotSoTheTargetCanDodge(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 8);
        listen(p);
        step(() -> cast(h, p, "andesite_wand", LINE));
        h.runAfterDelay(2, () -> step(() -> pig.setPos(pig.getX() + 3, pig.getY(), pig.getZ())));
        h.runAfterDelay(20, () -> finish(h, () -> check(pig.getHealth() == HEALTH, "stepped off the spot: " + pig.getHealth())));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_follow", skyAccess = true, timeoutTicks = 100)
    public static void aBladeBlowsStrikeFollowsTheCreature(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 2);
        List<CustomPacketPayload> sent = listen(p);
        step(() -> cast(h, p, "blade_wand", ". core . / . point zenith / . fire . / . . . / . . . / . . . / . . ."));
        h.runAfterDelay(5, () -> step(() -> pig.hurt(h.getLevel().damageSources().playerAttack(p), 2)));
        h.runAfterDelay(8, () -> step(() -> {
            check(of(sent, FxZenith.class).size() == 1 && of(sent, FxZenith.class).get(0).follow() == pig.getId(),
                    "a tell that follows the struck pig");
            pig.setPos(pig.getX() + 3, pig.getY(), pig.getZ());
        }));
        h.runAfterDelay(30, () -> finish(h, () -> check(pig.getHealth() < HEALTH - 2.5, "the strike followed: " + pig.getHealth())));
    }

    @GameTest(template = TEMPLATE, batch = "zenith_player", skyAccess = true, timeoutTicks = 200)
    public static void aPlayerIsStruckFromAboveOnlyUnderPvp(GameTestHelper h) {
        ServerPlayer p = caster(h), again = caster(h), victim = player(h);
        victim.setNoGravity(true);
        place(h, victim, CASTER.add(0, 0.7, 8));
        h.getLevel().addNewPlayer(victim);
        var server = h.getLevel().getServer();
        Runnable leave = () -> {
            quiet();
            server.setPvpAllowed(true);
            h.getLevel().removePlayerImmediately(victim, Entity.RemovalReason.DISCARDED);
        };
        listen(p);
        // past the spawn invulnerability of a new player
        h.runAfterDelay(80, () -> guard(leave, () -> {
            server.setPvpAllowed(true);
            place(h, victim, CASTER.add(0, 0.7, 8));
            cast(h, p, "andesite_wand", LINE);
        }));
        h.runAfterDelay(100, () -> guard(leave, () -> {
            float lost = 20 - victim.getHealth();
            check(lost > 0 && lost < 20, "struck from above, within the PvP cap: " + lost);
            victim.setHealth(20);
            victim.clearFire();
            victim.invulnerableTime = 0;
            victim.setDeltaMovement(Vec3.ZERO);
            place(h, victim, CASTER.add(0, 0.7, 8));
            server.setPvpAllowed(false);
            cast(h, again, "andesite_wand", LINE);
        }));
        h.runAfterDelay(125, () -> {
            try {
                check(victim.getHealth() == 20 && victim.getRemainingFireTicks() <= 0, "harmed with PvP off: " + victim.getHealth());
            } finally {
                leave.run();
            }
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "zenith_split_total", skyAccess = true, timeoutTicks = 300)
    public static void splitShellsDoNotStackOnOneTarget(GameTestHelper h) {
        ServerPlayer p = caster(h);
        target(h, EntityType.PIG, 12);
        Mob both = target(h, EntityType.PIG, 12), one = target(h, EntityType.PIG, 12);
        both.setPos(both.getX() - 1.5, both.getY(), both.getZ());
        one.setPos(one.getX() - 4.5, one.getY(), one.getZ());
        List<CustomPacketPayload> sent = listen(p);
        step(() -> {
            cast(h, p, "artillery_wand", BATTERY);
            List<FxZenith> tells = of(sent, FxZenith.class);
            Vec3 a = tells.get(0).target(), b = tells.get(1).target(), mid = a.add(b).scale(0.5), out = b.add(b.subtract(a).scale(0.5));
            both.setPos(mid.x, both.getY(), mid.z);
            one.setPos(out.x, one.getY(), out.z);
        });
        h.runAfterDelay(240, () -> finish(h, () -> {
            float inBoth = HEALTH - both.getHealth(), inOne = HEALTH - one.getHealth();
            check(inOne > 0 && Math.abs(inBoth - inOne) < 0.01, "two bursts cost what one does: " + inBoth + " vs " + inOne);
        }));
    }

    @GameTest(template = "empty", batch = "zenith_deployer", skyAccess = true, timeoutTicks = 600)
    public static void aDeployerCastsFromAboveItself(GameTestHelper h) {
        List<String> cells = new ArrayList<>(java.util.Collections.nCopies(18, ""));
        cells.set(1, Grid.CORE_ID);
        cells.set(4, "runemagic:line");
        cells.set(5, "runemagic:zenith");
        cells.set(7, "runemagic:fire");
        ItemStack wand = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("runemagic:andesite_wand")));
        wand.set(ModContent.GRID.get(), new WandGrid(3, 6, cells));
        wand.set(ModContent.MANA.get(), 1000);
        ServerPlayer watcher = caster(h);
        List<CustomPacketPayload> sent = listen(watcher);
        var pig = DeployerGameTests.setUp(h, wand);
        h.runAfterDelay(590, ZenithGameTests::quiet); // a failure by timeout
        double above = h.absolutePos(DeployerGameTests.DEPLOYER).getY() + 8;
        h.succeedWhen(() -> {
            h.assertTrue(!of(sent, FxZenith.class).isEmpty(), "no sky tell yet");
            h.assertTrue(of(sent, FxZenith.class).get(0).sky().y > above, "sky point: " + of(sent, FxZenith.class).get(0).sky());
            h.assertTrue(pig.getHealth() < pig.getMaxHealth() || !pig.isAlive(), "pig not hit");
            quiet();
            DeployerGameTests.items(h).extractItem(0, 64, false);
        });
    }

    /** A step of a listening test: a failed check must not leave the packet sink on. */
    private static void step(Runnable r) {
        guard(ZenithGameTests::quiet, r);
    }

    private static void guard(Runnable cleanUp, Runnable r) {
        boolean ok = false;
        try {
            r.run();
            ok = true;
        } finally {
            if (!ok) cleanUp.run();
        }
    }

    /** The last step: its checks, the sink cleared whatever they say, then success. */
    private static void finish(GameTestHelper h, Runnable checks) {
        try {
            checks.run();
        } finally {
            quiet();
        }
        h.succeed();
    }

    private static List<CustomPacketPayload> listen(ServerPlayer p) {
        List<CustomPacketPayload> sent = new ArrayList<>();
        CastFxServer.players = l -> List.of(p);
        CastFxServer.sink = (to, payload) -> sent.add(payload);
        return sent;
    }

    private static void quiet() {
        CastFxServer.sink = null;
        CastFxServer.players = ServerLevel::players;
    }

    private static <T> List<T> of(List<CustomPacketPayload> sent, Class<T> type) {
        return sent.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
