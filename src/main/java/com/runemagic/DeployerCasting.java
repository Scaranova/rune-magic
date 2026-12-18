package com.runemagic;

import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Grid;
import com.runemagic.engine.ManaDraw;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.WandSpec;
import com.simibubi.create.content.kinetics.deployer.DeployerBlockEntity;
import com.simibubi.create.content.kinetics.deployer.DeployerFakePlayer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Casting by a Create Deployer holding a wand or a written spell card. The Deployer's fake player calls Item.use;
 * the cast runs on the server, aims along the Deployer's facing, affects entities only, and pays in honey: a wand
 * from its own reserve first then adjacent fluid tanks, a card from adjacent tanks only. Players are spared unless
 * the server config allows it, and each Deployer casts at most once per {@code deployerCooldownTicks}.
 * <p>
 * Known limitation: Create tries to interact with an entity directly in front of the Deployer before it calls
 * Item.use. If that entity consumes the click (a villager opening its trades, for example), no cast happens.
 */
public final class DeployerCasting {

    /** Game time of each Deployer's next allowed cast. */
    private static final Map<Player, Long> NEXT_CAST = new WeakHashMap<>();

    private static final int REFUSED_RETRY_TICKS = 200;

    private DeployerCasting() {
    }

    public static boolean isDeployer(Player player) {
        return player instanceof DeployerFakePlayer;
    }

    /** A Deployer's cast spares players unless the server config says otherwise. */
    public static boolean sparesPlayers(Player caster) {
        return isDeployer(caster) && !Config.DEPLOYER_TARGETS_PLAYERS.get();
    }

    /** Wand held by a Deployer: honey from the wand first, then adjacent tanks. */
    public static boolean castWand(Player player, ItemStack wand, String specId) {
        RuneRegistry reg = RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        if (spec == null) return false;
        return cast((DeployerFakePlayer) player, reg, spec, WandItem.grid(wand, spec), wand);
    }

    /** Written card held by a Deployer: honey from adjacent tanks only. */
    public static boolean castCard(Player player, SpellCard card) {
        RuneRegistry reg = RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(card.wand());
        if (spec == null || !card.grid().valid() || card.grid().width() != spec.width() || card.grid().height() != spec.height()) {
            return false;
        }
        return cast((DeployerFakePlayer) player, reg, spec, card.grid().toGrid(), null);
    }

    private static boolean cast(DeployerFakePlayer fake, RuneRegistry reg, WandSpec spec, Grid grid, ItemStack wand) {
        ServerLevel level = fake.serverLevel();
        long now = level.getGameTime();
        Long next = NEXT_CAST.get(fake);
        if (next != null && now < next) return false;
        int cooldown = Config.DEPLOYER_COOLDOWN_TICKS.get();
        // Stamped on the attempt: an invalid spell or an empty tank must not recompile and scan tanks every tick.
        NEXT_CAST.put(fake, now + cooldown);

        Component refusal = refusal(spec);
        if (refusal != null) {
            // Said once in a while: every attempt would hold the action bar of everyone around.
            NEXT_CAST.put(fake, now + REFUSED_RETRY_TICKS);
            tellNearby(fake, level, refusal);
            return false;
        }
        // A new drone replaces the old one, so a Deployer waits for its drone instead of cutting it short.
        if (DroneEntity.active(fake)) return false;

        CompileResult result = new SpellCompiler(reg).compile(grid, spec);
        if (!result.ok()) return false;

        if (Charging.charging(fake) || draw(fake, level, result, wand, false) == null) return false;

        // A player holds use until ready; a Deployer charges the same time and fires by itself.
        boolean flagged = RuneData.isMassiveTemplate(spec.id(), grid);
        int ticks = result.castTicks(reg.rules(), spec, flagged);
        // an overcharged spell rests longer on top of its charge, like a player's wand
        NEXT_CAST.put(fake, now + Math.max(cooldown, ticks) + result.cooldownTicks(reg.rules(), cooldown) - cooldown);
        ItemStack held = fake.getMainHandItem();
        boolean carried = !held.isEmpty();
        var deployer = level.getBlockEntity(deployerPos(fake));
        Charging.start(fake, reg, spec, grid, result, ticks,
                () -> fake.getMainHandItem() == held && !(carried && held.isEmpty()) && (deployer == null || !deployer.isRemoved()),
                () -> fire(fake, reg, spec, grid, result, wand));
        return true;
    }

    /** The end of a Deployer's charge: the honey is drawn and the spell goes; false if it could not. */
    private static boolean fire(DeployerFakePlayer fake, RuneRegistry reg, WandSpec spec, Grid grid,
                                CompileResult result, ItemStack wand) {
        ServerLevel level = fake.serverLevel();
        if (DroneEntity.active(fake) || draw(fake, level, result, wand, true) == null) return false;
        com.runemagic.vfx.CastFxServer.begin(fake, spec, result, reg.rules());
        try {
            SpellCaster.cast(fake, result.spell(), spec, reg.rules().isMassive(result.stress(), result.capacity())
                    || RuneData.isMassiveTemplate(spec.id(), grid));
        } finally {
            com.runemagic.vfx.CastFxServer.end();
        }
        if (spec.traits().delivery().equals("drone")) {
            ItemStack held = fake.getMainHandItem();
            DroneEntity.supply(fake, () -> !held.isEmpty() && fake.getMainHandItem() == held
                    && draw(fake, level, result, wand, true) != null);
        }
        return true;
    }

    /** Where the cast's honey comes from, or null if there is not enough; taken only if {@code take}. */
    private static ManaDraw draw(DeployerFakePlayer fake, ServerLevel level, CompileResult result, ItemStack wand, boolean take) {
        List<IFluidHandler> tanks = adjacentTanks(fake, level);
        FluidStack honey = new FluidStack(Honey.fluid(), 1);
        int stock = 0;
        for (IFluidHandler t : tanks) {
            stock += t.drain(honey.copyWithAmount(result.manaCost()), IFluidHandler.FluidAction.SIMULATE).getAmount();
            if (stock >= result.manaCost()) break;
        }
        ManaDraw draw = ManaDraw.plan(wand == null ? 0 : WandItem.mana(wand), stock, result.manaCost());
        if (draw == null || !take) return draw;

        if (draw.fromReserve() > 0) wand.set(ModContent.MANA.get(), WandItem.mana(wand) - draw.fromReserve());
        int owed = draw.fromStock();
        for (IFluidHandler t : tanks) {
            if (owed <= 0) break;
            owed -= t.drain(honey.copyWithAmount(owed), IFluidHandler.FluidAction.EXECUTE).getAmount();
        }
        return draw;
    }

    /** Why a Deployer cannot cast with this wand at all, or null if it can. */
    public static Component refusal(WandSpec spec) {
        return spec.traits().delivery().equals("imbue") ? Component.translatable("message.runemagic.deployer_no_melee") : null;
    }

    /** A Deployer has no chat of its own: the players around it get the message. */
    private static void tellNearby(DeployerFakePlayer fake, ServerLevel level, Component message) {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(fake) <= 16 * 16) p.displayClientMessage(message.copy().withStyle(ChatFormatting.RED), true);
        }
    }

    private static BlockPos deployerPos(DeployerFakePlayer fake) {
        Vec3 look = fake.getLookAngle();
        Direction facing = Direction.getNearest(look.x, look.y, look.z);
        return BlockPos.containing(fake.getX(), fake.getY(), fake.getZ()).relative(facing, -2);
    }

    /**
     * Fluid handlers on the Deployer's sides and back. The fake player stands two blocks in front of the Deployer
     * (Create's DeployerHandler: deployer centre + facing * 1.515625), and faces along the Deployer's facing.
     */
    private static List<IFluidHandler> adjacentTanks(DeployerFakePlayer fake, ServerLevel level) {
        List<IFluidHandler> out = new ArrayList<>();
        Vec3 look = fake.getLookAngle();
        Direction facing = Direction.getNearest(look.x, look.y, look.z);
        BlockPos deployer = deployerPos(fake);
        if (!(level.getBlockEntity(deployer) instanceof DeployerBlockEntity)) return out;
        for (Direction d : Direction.values()) {
            if (d == facing) continue;
            IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, deployer.relative(d), d.getOpposite());
            if (h != null) out.add(h);
        }
        return out;
    }
}
