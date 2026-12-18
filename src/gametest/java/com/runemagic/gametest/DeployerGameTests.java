package com.runemagic.gametest;

import com.runemagic.BarrierEntity;
import com.runemagic.Config;
import com.runemagic.DeployerCasting;
import com.runemagic.Deliveries;
import com.runemagic.DroneEntity;
import com.runemagic.ModContent;
import com.runemagic.RuneData;
import com.runemagic.ShellEntity;
import com.runemagic.SpellCard;
import com.runemagic.WandGrid;
import com.runemagic.WandItem;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Grid;
import com.runemagic.engine.SpellCompiler;
import com.simibubi.create.content.kinetics.deployer.DeployerFakePlayer;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Collections;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;

/** A real Create Deployer, driven by a creative motor, casting at a pig down its line of fire. */
@GameTestHolder("runemagic")
@PrefixGameTestTemplate(false)
public final class DeployerGameTests {

    static final BlockPos DEPLOYER = new BlockPos(4, 3, 4);
    private static final BlockPos TANK = DEPLOYER.above();
    /** Core on top of the andesite spine (3 wide, 6 tall), Point and Fire under it. */
    private static final WandGrid FIRE = new WandGrid(3, 6, List.of(
            "", Grid.CORE_ID, "", "", "runemagic:point", "", "", "runemagic:fire", "", "", "", "", "", "", "", "", "", ""));

    @GameTest(template = "empty", batch = "deployer_wand", timeoutTicks = 600)
    public static void deployerCastsFromTheWandsHoney(GameTestHelper h) {
        ItemStack wand = new ItemStack(BuiltInRegistries.ITEM.get(id("runemagic:andesite_wand")));
        wand.set(ModContent.GRID.get(), FIRE);
        wand.set(ModContent.MANA.get(), 1000);
        Pig pig = setUp(h, wand);
        h.succeedWhen(() -> {
            h.assertTrue(pig.getHealth() < pig.getMaxHealth() || !pig.isAlive(), "pig not hit");
            ItemStack held = items(h).getStackInSlot(0);
            h.assertTrue(held.getOrDefault(ModContent.MANA.get(), 0) < 1000, "no honey drawn from the wand");
        });
    }

    @GameTest(template = "empty", batch = "deployer_card", timeoutTicks = 600)
    public static void deployerCastsACardFromAnAdjacentTank(GameTestHelper h) {
        ItemStack card = new ItemStack(BuiltInRegistries.ITEM.get(id("runemagic:spell_card")));
        card.set(ModContent.SPELL_CARD.get(), new SpellCard("runemagic:andesite", FIRE));
        h.setBlock(TANK, block("create:fluid_tank"));
        Pig pig = setUp(h, card);
        boolean[] filled = {false};
        h.succeedWhen(() -> {
            IFluidHandler tank = h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(TANK), null);
            h.assertTrue(tank != null, "tank has no fluid handler yet");
            if (!filled[0]) {
                h.assertTrue(pig.getHealth() == pig.getMaxHealth(), "cast without honey");
                h.assertTrue(h.getTick() > 150, "letting the Deployer cycle dry first");
                int n = tank.fill(new FluidStack(BuiltInRegistries.FLUID.get(id("create:honey")), 1000), IFluidHandler.FluidAction.EXECUTE);
                h.assertTrue(n == 1000, "tank took " + n);
                filled[0] = true;
            }
            h.assertTrue(pig.getHealth() < pig.getMaxHealth() || !pig.isAlive(), "pig not hit");
            h.assertTrue(tank.getFluidInTank(0).getAmount() < 1000, "no honey drawn from the tank");
        });
    }

    @GameTest(template = "empty", batch = "deployer_shell", timeoutTicks = 600)
    public static void deployerFiresAShellFromAnArtilleryWand(GameTestHelper h) {
        deployerDelivers(h, "artillery", ShellEntity.class);
    }

    @GameTest(template = "empty", batch = "deployer_barrier", timeoutTicks = 600)
    public static void deployerRaisesABarrierFromAWardWand(GameTestHelper h) {
        deployerDelivers(h, "ward", BarrierEntity.class);
    }

    private static void deployerDelivers(GameTestHelper h, String wandId, Class<? extends Entity> type) {
        setUp(h, wand(wandId)).discard();
        boolean[] seen = {false};
        h.onEachTick(() -> seen[0] |= !near(h, type).isEmpty());
        h.succeedWhen(() -> {
            h.assertTrue(seen[0], "no " + type.getSimpleName() + " appeared");
            h.assertTrue(items(h).getStackInSlot(0).getOrDefault(ModContent.MANA.get(), 0) < 1000, "no honey drawn from the wand");
            near(h, type).forEach(Entity::discard);
            items(h).extractItem(0, 64, false); // the Deployer would go on casting into the next plots
        });
    }

    @GameTest(template = "empty", batch = "deployer_blade", timeoutTicks = 600)
    public static void deployerRefusesABladeWand(GameTestHelper h) {
        var refusal = DeployerCasting.refusal(RuneData.server().wand("runemagic:blade"));
        h.assertTrue(refusal != null && refusal.getContents() instanceof TranslatableContents t
                && t.getKey().equals("message.runemagic.deployer_no_melee"), "blade not refused with its message: " + refusal);
        h.assertTrue(DeployerCasting.refusal(RuneData.server().wand("runemagic:sentinel")) == null, "sentinel refused");
        ItemStack blade = wand("blade");
        DeployerFakePlayer fake = new DeployerFakePlayer(h.getLevel(), null);
        h.assertFalse(DeployerCasting.castWand(fake, blade, "runemagic:blade"), "blade cast");
        h.assertTrue(blade.getOrDefault(ModContent.MANA.get(), 0) == 1000 && Deliveries.charges(fake) == 0, "refused blade spent honey or charged");
        Pig pig = setUp(h, blade);
        h.runAfterDelay(200, () -> {
            h.assertTrue(items(h).getStackInSlot(0).getOrDefault(ModContent.MANA.get(), 0) == 1000, "a real Deployer drew honey for a blade");
            h.assertTrue(pig.getHealth() == pig.getMaxHealth(), "pig hurt by a refused blade");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "deployer_drone", timeoutTicks = 800)
    public static void deployerLaunchesADroneThatShootsAHusk(GameTestHelper h) {
        setUp(h, wand("sentinel")).discard();
        var husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(9, 3, 4));
        boolean[] seen = {false};
        h.onEachTick(() -> seen[0] |= !near(h, DroneEntity.class).isEmpty());
        h.succeedWhen(() -> {
            h.assertTrue(seen[0], "no drone appeared");
            h.assertTrue(husk.getHealth() < husk.getMaxHealth() || !husk.isAlive(), "husk not hit");
            near(h, DroneEntity.class).forEach(Entity::discard);
            items(h).extractItem(0, 64, false); // the Deployer would go on launching drones into the next plots
        });
    }

    @GameTest(template = "empty", batch = "deployer_drone_wait")
    public static void deployerWaitsForItsDrone(GameTestHelper h) {
        ItemStack wand = wand("sentinel");
        DeployerFakePlayer fake = fake(h);
        int cooldown = Config.DEPLOYER_COOLDOWN_TICKS.get();
        h.assertTrue(DeployerCasting.castWand(fake, wand, "runemagic:sentinel"), "first cast failed");
        h.assertTrue(wand.getOrDefault(ModContent.MANA.get(), 0) == 1000, "honey drawn before the charge was ready");
        h.runAfterDelay(cooldown + 60, () -> {
            int left = wand.getOrDefault(ModContent.MANA.get(), 0);
            h.assertTrue(left < 1000, "no honey drawn");
            h.assertFalse(near(h, DroneEntity.class).isEmpty(), "drone gone without a target");
            h.assertFalse(DeployerCasting.castWand(fake, wand, "runemagic:sentinel"), "recast over a live drone");
            h.assertTrue(wand.getOrDefault(ModContent.MANA.get(), 0) == left, "honey drawn while the drone flies");
            near(h, DroneEntity.class).forEach(Entity::discard);
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "deployer_cast_time")
    public static void deployerWaitsOutTheCastTime(GameTestHelper h) {
        ItemStack wand = wand("ward");
        var reg = RuneData.server();
        var spec = reg.wand("runemagic:ward");
        CompileResult result = new SpellCompiler(reg).compile(WandItem.grid(wand, spec), spec);
        int ticks = result.castTicks(reg.rules(), spec, false);
        h.assertTrue(ticks >= 3, "test spell casts too fast to measure: " + ticks);
        DeployerFakePlayer fake = fake(h);
        int old = Config.DEPLOYER_COOLDOWN_TICKS.get();
        Config.DEPLOYER_COOLDOWN_TICKS.set(1);
        boolean first;
        try {
            first = DeployerCasting.castWand(fake, wand, "runemagic:ward");
        } finally {
            Config.DEPLOYER_COOLDOWN_TICKS.set(old);
        }
        h.assertTrue(first, "first cast failed");
        h.runAfterDelay(ticks - 1, () -> {
            h.assertTrue(near(h, BarrierEntity.class).isEmpty() && wand.getOrDefault(ModContent.MANA.get(), 0) == 1000, "fired before ready");
            h.assertFalse(DeployerCasting.castWand(fake, wand, "runemagic:ward"), "cast again inside its cast time");
        });
        h.runAfterDelay(ticks + 2, () -> h.assertTrue(!near(h, BarrierEntity.class).isEmpty()
                && wand.getOrDefault(ModContent.MANA.get(), 0) < 1000, "did not fire by itself at ready"));
        h.runAfterDelay(Math.max(ticks, old) + 3, () -> {
            h.assertTrue(DeployerCasting.castWand(fake, wand, "runemagic:ward"), "no cast after the cast time");
            wand.set(ModContent.MANA.get(), 0); // this second charge is not to fire into other tests
            near(h, BarrierEntity.class).forEach(Entity::discard);
            h.succeed();
        });
    }

    /** The wand with Point and Fire down the spine under its core. */
    private static ItemStack wand(String id) {
        com.runemagic.engine.WandSpec spec = RuneData.server().wand("runemagic:" + id);
        int width = spec.width(), height = spec.height(), core = spec.core().row() * width + spec.core().col();
        List<String> cells = new ArrayList<>(Collections.nCopies(width * height, ""));
        cells.set(core, Grid.CORE_ID);
        cells.set(core + width, "runemagic:point");
        cells.set(core + 2 * width, "runemagic:fire");
        ItemStack wand = new ItemStack(BuiltInRegistries.ITEM.get(id("runemagic:" + id + "_wand")));
        wand.set(ModContent.GRID.get(), new WandGrid(width, height, cells));
        wand.set(ModContent.MANA.get(), 1000);
        return wand;
    }

    private static DeployerFakePlayer fake(GameTestHelper h) {
        DeployerFakePlayer fake = new DeployerFakePlayer(h.getLevel(), null);
        Vec3 at = h.absoluteVec(new Vec3(4.5, 3, 4.5));
        fake.moveTo(at.x, at.y, at.z, -90, 0);
        return fake;
    }

    private static <T extends Entity> List<T> near(GameTestHelper h, Class<T> type) {
        return h.getLevel().getEntitiesOfClass(type, new AABB(h.absolutePos(DEPLOYER)).inflate(24));
    }

    static Pig setUp(GameTestHelper h, ItemStack held) {
        for (int x = 7; x <= 10; x++) h.setBlock(new BlockPos(x, 2, 4), Blocks.STONE);
        BlockState deployer = block("create:deployer").defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        for (var p : deployer.getProperties()) {
            if (p.getName().equals("axis_along_first")) deployer = deployer.setValue((net.minecraft.world.level.block.state.properties.BooleanProperty) p, false);
        }
        h.setBlock(DEPLOYER, deployer);
        h.setBlock(DEPLOYER.north(), block("create:creative_motor").defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
        ItemStack left = items(h).insertItem(0, held, false);
        h.assertTrue(left.isEmpty(), "Deployer refused the item");
        return h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(9, 3, 4));
    }

    static IItemHandler items(GameTestHelper h) {
        return h.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(DEPLOYER), null);
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.get(id(id));
    }

    private static ResourceLocation id(String id) {
        return ResourceLocation.parse(id);
    }
}
