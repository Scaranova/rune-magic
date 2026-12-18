package com.runemagic;

import com.runemagic.cinematic.CinematicServer;
import com.runemagic.vfx.CastFxServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.UseAnim;

import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Grid;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.SpellError;
import com.runemagic.engine.SpellRules;
import com.runemagic.engine.WandSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A wand. Use: cast. Sneak + use: refill mana from a refill item in the other hand, otherwise open the grid screen.
 * The server compiles the stored grid itself on every cast.
 */
public class WandItem extends Item {

    /** Ticks after a refused cast (no honey, broken grid) before the next try. */
    static final int FAILED_CAST_COOLDOWN = 10;
    /** No cast waits longer; a timer further ahead than this is left from another world's clock. */
    private static final int MAX_COOLDOWN = 1200;
    /** Per player, not per item type: switching wands does not skip the cooldown. Game time of the next allowed cast. */
    private static final Map<UUID, Long> NEXT_CAST = new HashMap<>();

    /** Last compiled cast time, one per side: the client asks every frame while the wand is held. */
    private record CastTime(RuneRegistry reg, String specId, WandGrid grid, int ticks) {
    }

    private static volatile CastTime clientCastTime, serverCastTime;

    private final String specId;

    public WandItem(Properties props, String specId) {
        super(props);
        this.specId = specId;
    }

    public String specId() {
        return specId;
    }

    /**
     * The wand's grid, or an empty one if missing, of another size or with runes on a wall (e.g. after a datapack
     * change); such runes come back to the player at the next edit ({@link Net#applyGrid}).
     */
    public static Grid grid(ItemStack stack, WandSpec spec) {
        WandGrid g = stack.get(ModContent.GRID.get());
        if (g == null || !g.valid() || g.width() != spec.width() || g.height() != spec.height()) {
            return Grid.empty(spec.width(), spec.height());
        }
        Grid grid = g.toGrid();
        return spec.fits(grid) ? grid : Grid.empty(spec.width(), spec.height());
    }

    public static int mana(ItemStack stack) {
        return stack.getOrDefault(ModContent.MANA.get(), 0);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (DeployerCasting.isDeployer(player)) {
            if (level.isClientSide) return InteractionResultHolder.pass(stack);
            return DeployerCasting.castWand(player, stack, specId) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.fail(stack);
        }
        if (player.isShiftKeyDown()) {
            ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            boolean refillItem = !other.isEmpty() && (level.isClientSide ? RuneData.clientRefills() : RuneData.refills())
                    .containsKey(BuiltInRegistries.ITEM.getKey(other.getItem()));
            if (refillItem) {
                if (!level.isClientSide) refill((ServerPlayer) player, stack, other);
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
            }
            if (other.getItem() instanceof SpellCardItem && !other.has(ModContent.SPELL_CARD.get())) {
                if (!level.isClientSide) SpellCardItem.write(player, other, stack, this);
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
            }
            if (level.isClientSide) ClientHooks.openWandScreen(hand);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        // Spells charge: the player holds use until ready, aims as long as they like and lets go to cast.
        int castTicks = castTicks(stack, level.isClientSide);
        if (castTicks > 0) {
            // a repeated "use" during a hold neither restarts the count nor sends the charge again
            if (!level.isClientSide && player.isUsingItem() && Charging.charging((ServerPlayer) player)) {
                return InteractionResultHolder.consume(stack);
            }
            if (!level.isClientSide && !ready((ServerPlayer) player, stack)) return InteractionResultHolder.fail(stack);
            if (!level.isClientSide) charge((ServerPlayer) player, stack, castTicks);
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
        if (level.isClientSide) return InteractionResultHolder.consume(stack);
        return castNow((ServerPlayer) player, stack) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.fail(stack);
    }

    /** Starts the server's count and, when the cast will get one, the caster's cinematic. */
    private void charge(ServerPlayer player, ItemStack stack, int castTicks) {
        RuneRegistry reg = RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        if (spec == null) return;
        Grid grid = grid(stack, spec);
        CompileResult r = new SpellCompiler(reg).compile(grid, spec);
        if (!r.ok()) return;
        Charging.start(player, reg, spec, grid, r, castTicks,
                () -> player.isAlive() && !player.isRemoved() && player.isUsingItem() && player.getUseItem().getItem() == this,
                null);
        CinematicServer.charge(player, reg.rules(), spec, r, castTicks, RuneData.isMassiveTemplate(specId, grid));
    }

    /** Ticks the wand's grid charges before it is ready, from the side's own data; 0 if it does not compile. */
    public int castTicks(ItemStack stack, boolean client) {
        RuneRegistry reg = client ? RuneData.client() : RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        if (spec == null) return 0;
        WandGrid key = stack.get(ModContent.GRID.get());
        CastTime last = client ? clientCastTime : serverCastTime;
        if (last != null && last.reg() == reg && last.specId().equals(specId) && java.util.Objects.equals(last.grid(), key)) return last.ticks();
        Grid grid = grid(stack, spec);
        CompileResult r = new SpellCompiler(reg).compile(grid, spec);
        int ticks = r.ok() ? r.castTicks(reg.rules(), spec,
                RuneData.isMassiveTemplate(client ? RuneData.clientExtras() : RuneData.extras(), specId, grid)) : 0;
        if (client) clientCastTime = new CastTime(reg, specId, key, ticks);
        else serverCastTime = new CastTime(reg, specId, key, ticks);
        return ticks;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        // no limit: a ready spell waits for the caster to let go
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (level.isClientSide || !(entity instanceof ServerPlayer p) || remaining % 5 != 0) return;
        RuneRegistry reg = RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        if (spec == null) return;
        // The Colossus Wand slows its caster while casting.
        var slow = spec.traits().deliveryStats().get("caster_slow");
        if (slow != null) p.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 10, Math.max(0, (int) Math.round(slow.base() * 5) - 1), false, false));
    }

    /** The caster let go: the spell launches if it was ready, else nothing happens and no honey is spent. */
    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (level.isClientSide || !(entity instanceof ServerPlayer p)) return;
        // The stack or its grid may have changed during the hold: a spell that takes longer needs its own hold.
        Charging.release(p, charged -> castTicks(stack, false) <= charged && castNow(p, stack));
    }

    /** Any other end of the hold (another item drawn, death): no cast. */
    @Override
    public void onStopUsing(ItemStack stack, LivingEntity entity, int count) {
        if (!entity.level().isClientSide && entity instanceof ServerPlayer p) Charging.cancel(p);
    }

    /** Cooldown and silence checks before a cast starts. */
    private boolean ready(ServerPlayer player, ItemStack stack) {
        long now = player.level().getGameTime();
        Long next = NEXT_CAST.get(player.getUUID());
        if (next != null && now < next && next - now <= MAX_COOLDOWN) return false;
        if (SpellCaster.silenced(player)) {
            fail(player, Component.translatable("message.runemagic.silenced"));
            return false;
        }
        return true;
    }

    /** Casts at once, with every server check (also the entry point for GameTests and Deployers). */
    public boolean castNow(ServerPlayer player, ItemStack stack) {
        if (!ready(player, stack)) return false;
        long now = player.level().getGameTime();
        CompileResult cast = cast(player, stack);
        int cooldown = cast == null ? FAILED_CAST_COOLDOWN
                : Math.min(MAX_COOLDOWN, cast.cooldownTicks(RuneData.server().rules(), Config.CAST_COOLDOWN_TICKS.get()));
        NEXT_CAST.put(player.getUUID(), now + cooldown);
        player.getCooldowns().addCooldown(this, cooldown);
        return cast != null;
    }

    /** Forgets cast timers; called when the server stops. */
    public static void forget(UUID player) {
        NEXT_CAST.remove(player);
    }

    public static void reset() {
        NEXT_CAST.clear();
    }

    private void refill(ServerPlayer player, ItemStack wand, ItemStack source) {
        RuneRegistry reg = RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        RuneData.Refill refill = RuneData.refills().get(BuiltInRegistries.ITEM.getKey(source.getItem()));
        if (spec == null || refill == null) return;
        SpellRules rules = reg.rules();
        int have = mana(wand);
        if (have + refill.amount() > spec.manaCapacity()) {
            player.displayClientMessage(Component.translatable("message.runemagic.no_room", rules.manaLabel(), have, spec.manaCapacity(),
                    rules.manaUnit(), refill.amount()).withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        wand.set(ModContent.MANA.get(), have + refill.amount());
        if (!player.getAbilities().instabuild) {
            source.shrink(1);
            if (refill.returns() != null) {
                ItemStack back = new ItemStack(BuiltInRegistries.ITEM.get(refill.returns()));
                if (!player.getInventory().add(back)) player.drop(back, false);
            }
        }
        player.displayClientMessage(Component.translatable("message.runemagic.refilled", rules.manaLabel(), have + refill.amount(),
                spec.manaCapacity(), rules.manaUnit()).withStyle(ChatFormatting.GOLD), true);
    }

    /** The spell that was cast, or null if none was. */
    private CompileResult cast(ServerPlayer player, ItemStack wand) {
        RuneRegistry reg = RuneData.server();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        if (spec == null) {
            fail(player, Component.translatable("message.runemagic.no_wand_data", specId));
            return null;
        }
        String delivery = spec.traits().delivery();
        if (!Deliveries.BUILT.contains(delivery)) {
            fail(player, Component.translatable("message.runemagic.delivery_unbuilt", spec.name(), delivery));
            return null;
        }
        CompileResult result = new SpellCompiler(reg).compile(grid(wand, spec), spec);
        if (!result.ok()) {
            fail(player, Component.literal(result.errors().get(0).message()));
            return null;
        }
        int have = mana(wand);
        boolean free = player.getAbilities().instabuild;
        SpellError shortMana = free ? null : reg.rules().checkMana(have, result.stress());
        if (shortMana != null) {
            fail(player, Component.literal(shortMana.message()), true);
            return null;
        }
        if (Barrage.noTarget(player, spec, result.spell())) {
            fail(player, Component.translatable("message.runemagic.barrage_no_target"));
            return null;
        }
        if (!free) wand.set(ModContent.MANA.get(), have - result.manaCost());
        List<net.minecraft.world.phys.Vec3> keyMoments;
        // A massive template (the biggest spells) gets the cinematic and the spectacle tier even off brass.
        boolean flagged = RuneData.isMassiveTemplate(specId, grid(wand, spec));
        boolean spectacle = reg.rules().wantsCinematic(result.stress(), result.capacity(), spec.brassClass(), flagged);
        CastFxServer.begin(player, spec, result, reg.rules(), spectacle);
        try {
            keyMoments = SpellCaster.cast(player, result.spell(), spec,
                    flagged || reg.rules().isMassive(result.stress(), result.capacity()));
        } finally {
            CastFxServer.end();
        }
        // A drone's further volleys drink from the same wand, as long as the caster still carries it.
        if (delivery.equals("drone")) {
            DroneEntity.supply(player, () -> {
                if (player.getAbilities().instabuild) return true;
                int left = mana(wand);
                if (left < result.manaCost() || !carries(player, wand)) return false;
                wand.set(ModContent.MANA.get(), left - result.manaCost());
                return true;
            });
        }
        CinematicServer.afterCast(player, reg.rules(), spec, result, keyMoments, flagged);
        return result;
    }

    private static boolean carries(ServerPlayer player, ItemStack wand) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i) == wand) return true;
        }
        return false;
    }

    private static void fail(ServerPlayer player, net.minecraft.network.chat.MutableComponent message) {
        fail(player, message, false);
    }

    /**
     * A failed cast says why and fizzles at the wand tip for everyone near: a puff of smoke and a sputter of sparks,
     * and when the honey ran short, the last drops dribbling out of the empty wand.
     */
    private static void fail(ServerPlayer player, net.minecraft.network.chat.MutableComponent message, boolean honey) {
        player.displayClientMessage(message.withStyle(ChatFormatting.RED), true);
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        net.minecraft.world.phys.Vec3 right = new net.minecraft.world.phys.Vec3(-look.z, 0, look.x).normalize();
        net.minecraft.world.phys.Vec3 tip = player.getEyePosition().add(look.scale(0.7)).add(right.scale(0.28)).add(0, -0.3, 0);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, tip.x, tip.y, tip.z, 22, 0.12, 0.1, 0.12, 0.03);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, tip.x, tip.y, tip.z, 3, 0.06, 0.06, 0.06, 0.02);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, tip.x, tip.y, tip.z, 10, 0.08, 0.08, 0.08, 0.12);
        if (honey) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.DRIPPING_HONEY, tip.x, tip.y - 0.05, tip.z, 8, 0.08, 0.02, 0.08, 0);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.FALLING_HONEY, tip.x, tip.y - 0.1, tip.z, 6, 0.1, 0.02, 0.1, 0);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.WHITE_SMOKE, tip.x, tip.y, tip.z, 10, 0.1, 0.08, 0.1, 0.02);
        }
        level.playSound(null, tip.x, tip.y, tip.z, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.35f, honey ? 1.7f : 1.4f);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        RuneRegistry reg = RuneData.client();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        if (spec == null) return;
        SpellRules rules = reg.rules();
        lines.add(Component.translatable("tooltip.runemagic.wand.stats", spec.width(), spec.height(), RuneItem.fmt(spec.rpm()),
                spec.capacity()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.runemagic.wand.mana", RuneItem.capitalize(rules.manaLabel()), mana(stack),
                spec.manaCapacity(), rules.manaUnit()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("tooltip.runemagic.wand.edit").withStyle(ChatFormatting.DARK_GRAY));
    }
}
