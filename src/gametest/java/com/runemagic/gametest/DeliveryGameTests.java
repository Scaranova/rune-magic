package com.runemagic.gametest;

import com.mojang.authlib.GameProfile;
import com.runemagic.Deliveries;
import com.runemagic.DroneEntity;
import com.runemagic.ModContent;
import com.runemagic.ShellEntity;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.engine.Grid;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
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
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The four delivering wands, cast on a real server. Each test has its own batch: their reach crosses plots. */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class DeliveryGameTests {

    static final String TEMPLATE = "empty";
    static final Vec3 CASTER = new Vec3(12.5, 2, 4.5);
    static final float HEALTH = 100;

    private static final String SHELL = ". . core . . / . . point . . / . . fire . . / . . . . . / . . . . . / . . . . . / . . . . . / . . . . .";
    private static final String DOME = ". . core . . / . . sphere . . / . . fire . . / . . . . . / . . . . . / . . . . . / . . . . .";
    private static final String WALL = ". . core . . / . . line . . / . . fire . . / . . . . . / . . . . . / . . . . . / . . . . .";
    private static final String EDGE = ". core . / . point . / . fire . / . . . / . . . / . . . / . . .";
    private static final String DRONE_BOLT = ". . core . . / . . point . . / . . fire . . / . . . . . / . . . . .";
    private static final String BOLT = ". . core . . / . . point . . / . . fire . . / . . . . . / . . . . . / . . . . . / . . . . .";

    /** A split Pillar delivered by a shell stands where the shell landed, its two columns side by side. */
    @GameTest(template = TEMPLATE, batch = "delivery_shell_pillar", timeoutTicks = 160)
    public static void artilleryPillarStandsWhereTheShellLands(GameTestHelper h) {
        ServerPlayer p = caster(h);
        h.setBlock(12, 1, 15, Blocks.OAK_PLANKS);
        Mob pig = target(h, EntityType.PIG, 11);
        List<com.runemagic.vfx.FxPillar> tells = new java.util.ArrayList<>();
        com.runemagic.vfx.CastFxServer.players = l -> List.of(p);
        com.runemagic.vfx.CastFxServer.sink = (to, payload) -> {
            if (payload instanceof com.runemagic.vfx.FxPillar t) tells.add(t);
        };
        Vec3 home = pig.position(); // the columns knock it away afterwards
        cast(h, p, "artillery_wand", ". . core . . / . . pillar split . / . . earth . . / . . . . . / . . . . . / . . . . . / . . . . . / . . . . .");
        h.runAfterDelay(80, () -> {
            com.runemagic.vfx.CastFxServer.sink = null;
            com.runemagic.vfx.CastFxServer.players = net.minecraft.server.level.ServerLevel::players;
            check(tells.size() == 2, "two columns: " + tells.size());
            Vec3 a = tells.get(0).centre(), b = tells.get(1).centre(), mid = a.add(b).scale(0.5);
            check(a.distanceTo(b) > 2, "the columns stand apart: " + a.distanceTo(b));
            check(Math.hypot(mid.x - home.x, mid.z - home.z) < 2, "around the landing point: " + mid + " vs " + home);
            check(pig.getHealth() < HEALTH, "a column rose on the target");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_shell", timeoutTicks = 120)
    public static void artilleryShellActsOnlyWhereItLands(GameTestHelper h) {
        ServerPlayer p = caster(h);
        h.setBlock(12, 1, 15, Blocks.OAK_PLANKS);
        Mob pig = target(h, EntityType.PIG, 11);
        cast(h, p, "artillery_wand", SHELL);
        check(!all(h, ShellEntity.class).isEmpty(), "a shell is in the air");
        check(pig.getHealth() == HEALTH, "nothing is hit before the shell lands");
        h.runAfterDelay(60, () -> {
            check(pig.getHealth() < HEALTH, "the shell hit where it landed");
            check(all(h, ShellEntity.class).isEmpty(), "the shell is gone");
            h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(12, 1, 15));
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_shell_close", timeoutTicks = 120)
    public static void artilleryShellFizzlesUnderMinRange(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 2.5);
        cast(h, p, "artillery_wand", SHELL);
        h.runAfterDelay(60, () -> {
            check(pig.getHealth() == HEALTH, "a landing inside min_range does nothing");
            check(all(h, ShellEntity.class).isEmpty(), "the shell is gone");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_shell_pvp", timeoutTicks = 260)
    public static void artilleryShellSparesPlayersWithoutPvp(GameTestHelper h) {
        ServerPlayer p = caster(h);
        ServerPlayer victim = player(h);
        victim.setNoGravity(true);
        place(h, victim, CASTER.add(0, 0.7, 11));
        h.getLevel().addNewPlayer(victim);
        h.runAfterDelay(80, () -> {
            h.getLevel().getServer().setPvpAllowed(false);
            victim.setHealth(20);
            place(h, victim, CASTER.add(0, 0.7, 11));
            cast(h, p, "artillery_wand", SHELL);
        });
        h.runAfterDelay(150, () -> {
            float health = victim.getHealth();
            boolean burning = victim.getRemainingFireTicks() > 0;
            h.getLevel().removePlayerImmediately(victim, Entity.RemovalReason.DISCARDED);
            h.getLevel().getServer().setPvpAllowed(true);
            check(health == 20 && !burning, "a shell harmed a player with PvP off: " + health);
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_dome", timeoutTicks = 120)
    public static void wardDomeActsOnceOnFirstTouch(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 1.5);
        cast(h, p, "ward_wand", DOME);
        float[] after = new float[1];
        h.runAfterDelay(10, () -> {
            after[0] = pig.getHealth();
            check(after[0] < HEALTH, "a creature inside the dome is touched at once");
            pig.clearFire();
        });
        h.runAfterDelay(50, () -> {
            check(pig.getHealth() == after[0], "the dome hit the same creature twice: " + after[0] + " then " + pig.getHealth());
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_wall", timeoutTicks = 120)
    public static void wardWallStopsArrowsAndCreatures(GameTestHelper h) {
        ServerPlayer p = caster(h);
        h.setBlock(12, 1, 7, Blocks.OAK_PLANKS);
        cast(h, p, "ward_wand", WALL);
        Mob pig = target(h, EntityType.PIG, 6);
        AbstractArrow arrow = EntityType.ARROW.create(h.getLevel());
        h.runAfterDelay(5, () -> {
            Vec3 at = h.absoluteVec(CASTER.add(0.8, 2.5, 6));
            arrow.setPos(at);
            arrow.setNoGravity(true);
            arrow.setBaseDamage(0.5);
            arrow.setDeltaMovement(0, 0, -0.6);
            h.getLevel().addFreshEntity(arrow);
        });
        h.runAfterDelay(25, () -> {
            check(arrow.isRemoved(), "the arrow was stopped");
            check(arrow.getZ() > h.absoluteVec(CASTER).z + 1.5, "the arrow was stopped at the wall, not behind it");
            place(h, pig, CASTER.add(0, 0, 2));
        });
        h.runAfterDelay(30, () -> {
            check(pig.getZ() > h.absoluteVec(CASTER).z + 3, "a hostile creature that crossed was turned back, at " + (pig.getZ() - h.absoluteVec(CASTER).z));
            h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(12, 1, 7));
            h.assertBlockPresent(Blocks.AIR, new BlockPos(12, 3, 7));
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_blade", timeoutTicks = 120)
    public static void bladeChargeFiresOnTheNextMeleeHitOnly(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 2);
        cast(h, p, "blade_wand", EDGE);
        check(Deliveries.charges(p) == 1, "one charge is waiting");
        check(pig.getHealth() == HEALTH, "nothing is hit at cast");
        float[] after = new float[1];
        h.runAfterDelay(5, () -> pig.hurt(h.getLevel().damageSources().playerAttack(p), 2));
        h.runAfterDelay(15, () -> {
            after[0] = pig.getHealth();
            check(after[0] < HEALTH - 2.5, "the blow carried the spell: " + after[0]);
            check(Deliveries.charges(p) == 0, "the charge is spent");
            pig.clearFire();
            pig.invulnerableTime = 0;
            pig.hurt(h.getLevel().damageSources().playerAttack(p), 2);
        });
        h.runAfterDelay(30, () -> {
            check(Math.abs(after[0] - pig.getHealth() - 2) < 0.01, "the second blow is a plain blow");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_charge_life", timeoutTicks = 120)
    public static void bladeChargeIsReplacedAndDiesWithItsCaster(GameTestHelper h) {
        ServerPlayer p = caster(h);
        cast(h, p, "blade_wand", EDGE);
        h.runAfterDelay(2, () -> {
            cast(h, p, "blade_wand", EDGE);
            check(Deliveries.charges(p) == 1, "recasting replaces the charges left");
            Deliveries.tickCharges(p);
            check(Deliveries.charges(p) == 1, "a charge waits without a blow");
            p.discard();
            Deliveries.tickCharges(p);
            check(Deliveries.charges(p) == 0, "charges do not outlive their caster");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_drone", timeoutTicks = 160)
    public static void sentinelDroneFiresAtTheHostile(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 2);
        Mob husk = target(h, EntityType.HUSK, 7);
        husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1); // it would slide out of the drone's sight
        cast(h, p, "sentinel_wand", DRONE_BOLT);
        check(all(h, DroneEntity.class).size() == 1, "one drone is up");
        check(husk.getHealth() == HEALTH, "nothing is hit at cast");
        h.runAfterDelay(90, () -> {
            check(husk.getHealth() < HEALTH, "the drone shot the hostile");
            check(pig.getHealth() == HEALTH, "the drone left the peaceful creature alone");
            check(all(h, DroneEntity.class).isEmpty(), "the drone leaves after its last shot");
            h.succeed();
        });
    }

    /** The drone reloads from the wand: four volleys with honey to spare, one when the tank holds no more. */
    @GameTest(template = TEMPLATE, batch = "delivery_drone_reload", timeoutTicks = 260)
    public static void sentinelDroneReloadsFromTheWand(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob husk = target(h, EntityType.HUSK, 7);
        husk.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1); // it would slide out of the drone's sight
        cast(h, p, "sentinel_wand", DRONE_BOLT);
        ItemStack wand = p.getMainHandItem();
        int cost = 1000 - WandItem.mana(wand);
        check(cost > 0, "the cast drew honey");
        h.runAfterDelay(90, () -> {
            check(WandItem.mana(wand) == 1000 - 4 * cost, "four volleys paid: " + WandItem.mana(wand) + " left, cost " + cost
                    + ", husk " + husk.getHealth() + " alive " + husk.isAlive() + " at " + husk.position().subtract(p.position()));
            check(all(h, DroneEntity.class).isEmpty(), "the drone leaves after its fourth volley");
            float full = HEALTH - husk.getHealth();
            husk.clearFire();
            husk.setHealth(HEALTH);
            cast(h, p, "sentinel_wand", DRONE_BOLT);
            ItemStack dry = p.getMainHandItem();
            dry.set(ModContent.MANA.get(), cost - 1);
            h.runAfterDelay(90, () -> {
                check(WandItem.mana(dry) == cost - 1, "a dry wand pays nothing");
                check(all(h, DroneEntity.class).isEmpty(), "the drone leaves when the honey runs out");
                check(HEALTH - husk.getHealth() < full / 2, "one volley only: " + (HEALTH - husk.getHealth()) + " against " + full);
                h.succeed();
            });
        });
    }

    /** A drone's Pillar stands on the ground under the hostile it shot at, not a Pillar's range beyond it. */
    @GameTest(template = TEMPLATE, batch = "delivery_drone_pillar", timeoutTicks = 160)
    public static void sentinelDronePillarStandsUnderItsTarget(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob husk = target(h, EntityType.HUSK, 7);
        List<com.runemagic.vfx.FxPillar> tells = new java.util.ArrayList<>();
        com.runemagic.vfx.CastFxServer.players = l -> List.of(p);
        com.runemagic.vfx.CastFxServer.sink = (to, payload) -> {
            if (payload instanceof com.runemagic.vfx.FxPillar t) tells.add(t);
        };
        Vec3 home = husk.position();
        cast(h, p, "sentinel_wand", ". . core . . / . . pillar . . / . . earth . . / . . . . . / . . . . .");
        h.runAfterDelay(90, () -> {
            com.runemagic.vfx.CastFxServer.sink = null;
            com.runemagic.vfx.CastFxServer.players = net.minecraft.server.level.ServerLevel::players;
            check(!tells.isEmpty(), "the drone fired a column");
            Vec3 c = tells.get(0).centre();
            check(Math.hypot(c.x - home.x, c.z - home.z) < 1.5, "under the hostile: " + c + " vs " + home);
            check(c.y < home.y, "on the ground below it: " + c.y + " vs " + home.y);
            check(husk.getHealth() < HEALTH, "the column hit the hostile");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_drone_down", timeoutTicks = 120)
    public static void sentinelDroneCanBeShotDown(GameTestHelper h) {
        ServerPlayer p = caster(h);
        cast(h, p, "sentinel_wand", DRONE_BOLT);
        cast(h, p, "sentinel_wand", DRONE_BOLT);
        h.runAfterDelay(5, () -> {
            List<DroneEntity> drones = all(h, DroneEntity.class);
            check(drones.size() == 1, "a second launch replaces the first drone, found " + drones.size());
            DroneEntity d = drones.get(0);
            check(!d.hurt(h.getLevel().damageSources().playerAttack(p), 100) && !d.isRemoved(), "its owner cannot bring it down");
            d.hurt(h.getLevel().damageSources().generic(), 1000);
            check(d.isRemoved(), "enough damage brings it down");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_shell_expiry", timeoutTicks = 120)
    public static void fizzledShellDealsItsOnExpiryDamage(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 2.5);
        cast(h, p, "artillery_wand", ". . core . . / . . point shaft . / . . fire on_expiry . / . . . sphere . / . . . shaft . / . . . fire . / . . . . . / . . . . .");
        h.runAfterDelay(60, () -> {
            check(pig.getHealth() < HEALTH, "OnExpiry of a fizzled shell dealt no damage");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_thrust", timeoutTicks = 120)
    public static void bladeThrustFiresOnAFullStrengthSwing(GameTestHelper h) {
        ServerPlayer p = caster(h);
        Mob pig = target(h, EntityType.PIG, 2);
        cast(h, p, "blade_wand", ". core . / . line . / . fire . / . . . / . . . / . . . / . . .");
        h.runAfterDelay(2, () -> {
            strength(p, 0);
            Deliveries.tickCharges(p);
            swing(p);
            Deliveries.tickCharges(p);
            check(Deliveries.charges(p) == 1 && pig.getHealth() == HEALTH, "a weak swing releases nothing");
            p.swinging = false;
            strength(p, 1000);
            Deliveries.tickCharges(p);
            swing(p);
            Deliveries.tickCharges(p);
            check(Deliveries.charges(p) == 0, "a full swing spends the charge");
            check(pig.getHealth() < HEALTH, "the thrust hit the creature ahead");
            h.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "delivery_parry", timeoutTicks = 260)
    public static void bladeParryStrikesTheAttacker(GameTestHelper h) {
        ServerPlayer p = caster(h);
        p.setNoGravity(true);
        h.getLevel().addNewPlayer(p);
        Mob husk = target(h, EntityType.HUSK, 1.5);
        h.runAfterDelay(80, () -> {
            place(h, p, CASTER);
            cast(h, p, "blade_wand", ". core . / . trap . / . fire . / . . . / . . . / . . . / . . .");
            check(husk.getHealth() == HEALTH, "nothing is hit at cast");
            p.invulnerableTime = 0;
            boolean hurt = p.hurt(h.getLevel().damageSources().mobAttack(husk), 4);
            if (!hurt) h.getLevel().removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
            check(hurt, "the husk's blow landed");
        });
        h.runAfterDelay(90, () -> {
            h.getLevel().removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
            check(husk.getHealth() < HEALTH, "the parry struck the attacker");
            h.succeed();
        });
    }

    static void swing(ServerPlayer p) {
        p.swing(InteractionHand.MAIN_HAND);
        p.swingTime = 0;
    }

    static void strength(ServerPlayer p, int ticks) {
        try {
            var f = net.minecraft.world.entity.LivingEntity.class.getDeclaredField("attackStrengthTicker");
            f.setAccessible(true);
            f.setInt(p, ticks);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- fixture ----

    static ServerPlayer player(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "gametest");
        ServerPlayer p = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(level.getServer(), connection, p, CommonListenerCookie.createInitial(profile, false));
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    static ServerPlayer caster(GameTestHelper h) {
        ServerPlayer p = player(h);
        place(h, p, CASTER);
        return p;
    }

    static void place(GameTestHelper h, Entity e, Vec3 relative) {
        Vec3 at = h.absoluteVec(relative);
        e.moveTo(at.x, at.y, at.z, 0, 0);
        e.setYHeadRot(0);
    }

    /** A motionless creature with its middle at the caster's eye height, {@code dz} blocks ahead. */
    static Mob target(GameTestHelper h, EntityType<? extends Mob> type, double dz) {
        Mob m = h.spawnWithNoFreeWill(type, CASTER.add(0, 1.62 - type.getDimensions().height() / 2, dz));
        m.setNoGravity(true);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(2 * HEALTH);
        if (m.getAttribute(Attributes.ARMOR) != null) m.getAttribute(Attributes.ARMOR).setBaseValue(0);
        m.setHealth(HEALTH);
        return m;
    }

    static void cast(GameTestHelper h, ServerPlayer p, String item, String text) {
        String[] rows = text.split(" / ");
        List<String> cells = new ArrayList<>();
        for (String row : rows) {
            for (String c : row.trim().split(" +")) {
                cells.add(c.equals(".") ? "" : c.equals("core") ? Grid.CORE_ID : "runemagic:" + c);
            }
        }
        ItemStack wand = new ItemStack(ModContent.WANDS.get(item).get());
        wand.set(ModContent.GRID.get(), new WandGrid(rows[0].trim().split(" +").length, rows.length, cells));
        wand.set(ModContent.MANA.get(), 1000);
        p.setItemInHand(InteractionHand.MAIN_HAND, wand);
        WandItem.reset();
        check(((WandItem) wand.getItem()).castNow(p, wand), item + " cast " + text);
    }

    static <T extends Entity> List<T> all(GameTestHelper h, Class<T> type) {
        Vec3 c = h.absoluteVec(CASTER);
        return h.getLevel().getEntitiesOfClass(type, new AABB(c, c).inflate(40), e -> !e.isRemoved());
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new GameTestAssertException(what);
    }
}
