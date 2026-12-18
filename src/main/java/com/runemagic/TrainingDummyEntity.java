package com.runemagic;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A straw dummy to try spells on. It cannot die: it measures. Every hit goes into a report shown over its head: the last
 * hit, the total and damage per second since the fighting began, how high it was thrown, and how much of the damage each
 * rune dealt. Spells move it like any creature; left alone for a moment it goes back to its place. Use it with an empty
 * hand to clear the report, sneaking to pick it up.
 */
public class TrainingDummyEntity extends LivingEntity {

    /** Sources that are not runes. */
    public static final String FALL = "~fall", BURN = "~burn", MELEE = "~melee", OTHER = "~other";
    /** Hits further apart than this start a new report. */
    static final int COMBO_TICKS = 100;
    /** Idle time before it returns to its place. */
    static final int RETURN_TICKS = 60;
    private static final double HEALTH = 1000;
    /** Most sources the report lists. */
    private static final int MAX_SOURCES = 6;

    private static final EntityDataAccessor<CompoundTag> REPORT =
            SynchedEntityData.defineId(TrainingDummyEntity.class, EntityDataSerializers.COMPOUND_TAG);

    private Vec3 home;
    private final Map<String, Double> bySource = new LinkedHashMap<>();
    private double total, last, lift;
    private int hits;
    private long firstHit, lastHit = Long.MIN_VALUE / 2;
    private boolean dirty;
    /** What the spell hit about to land is made of, from the cast's batch. */
    private Map<String, Double> expected;

    public TrainingDummyEntity(EntityType<? extends TrainingDummyEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH, HEALTH);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(REPORT, new CompoundTag());
    }

    /** The report as the client draws it: {@code last, total, dps, lift, hits, at} and {@code by: [{id, v}]}; empty before a hit. */
    public CompoundTag report() {
        return entityData.get(REPORT);
    }

    /** Server: the damage measured since the report began. */
    public double total() {
        return total;
    }

    /** Server: the damage one source dealt. */
    public double from(String source) {
        return bySource.getOrDefault(source, 0.0);
    }

    /** Announces the spell hit that {@link #hurt} receives next: raw damage by source, and the share the caps let through. */
    void expect(Map<String, Double> sources, double raw, double dealt) {
        expected = new LinkedHashMap<>();
        if (sources != null && raw > 0) sources.forEach((k, v) -> expected.put(k, v * dealt / raw));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return false;
        Map<String, Double> parts = expected;
        expected = null;
        // /kill and the void still work
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            discard();
            return true;
        }
        setHealth(getMaxHealth());
        boolean hurt = super.hurt(source, amount);
        double took = getMaxHealth() - getHealth();
        setHealth(getMaxHealth());
        if (!hurt || took <= 0) return hurt;
        if (parts == null || parts.isEmpty()) parts = Map.of(label(source), took);
        double sum = parts.values().stream().mapToDouble(v -> v).sum();
        long now = level().getGameTime();
        if (now - lastHit > COMBO_TICKS) clear();
        if (hits == 0) firstHit = now;
        last = now == lastHit ? last + took : took;
        lastHit = now;
        total += took;
        hits++;
        parts.forEach((k, v) -> bySource.merge(k, v * took / sum, Double::sum));
        dirty = true;
        return true;
    }

    private static String label(DamageSource s) {
        if (s.is(DamageTypeTags.IS_FIRE)) return BURN;
        if (s.is(DamageTypeTags.IS_FALL)) return FALL;
        return s.getDirectEntity() instanceof LivingEntity ? MELEE : OTHER;
    }

    private void clear() {
        bySource.clear();
        total = last = lift = 0;
        hits = 0;
        dirty = true;
    }

    /** Never: {@link #hurt} heals it at once. */
    @Override
    public void die(DamageSource source) {
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (home == null) home = position();
        long now = level().getGameTime();
        double up = getY() - home.y;
        if (hits > 0 && up > lift + 0.1) {
            lift = up;
            dirty = true;
        }
        boolean away = position().distanceToSqr(home) > 0.04;
        if (away && onGround() && now - lastHit > RETURN_TICKS || position().distanceToSqr(home) > 64 * 64) goHome();
        if (dirty && tickCount % 2 == 0) {
            dirty = false;
            publish();
        }
    }

    /** It measures where it was put. */
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    private void goHome() {
        puff();
        teleportTo(home.x, home.y, home.z);
        setDeltaMovement(Vec3.ZERO);
        fallDistance = 0;
        puff();
    }

    private void puff() {
        ((ServerLevel) level()).sendParticles(ParticleTypes.POOF, getX(), getY() + 0.9, getZ(), 8, 0.25, 0.5, 0.25, 0.02);
    }

    private void publish() {
        CompoundTag tag = new CompoundTag();
        if (hits > 0) {
            tag.putFloat("last", (float) last);
            tag.putFloat("total", (float) total);
            // at least a second: one big hit is not twenty times its damage per second
            tag.putFloat("dps", (float) (total / Math.max(1, (lastHit - firstHit) / 20.0)));
            tag.putFloat("lift", (float) lift);
            tag.putInt("hits", hits);
            tag.putLong("at", lastHit);
            ListTag by = new ListTag();
            bySource.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(MAX_SOURCES).forEach(e -> {
                CompoundTag t = new CompoundTag();
                t.putString("id", e.getKey());
                t.putFloat("v", e.getValue().floatValue());
                by.add(t);
            });
            tag.put("by", by);
        }
        entityData.set(REPORT, tag);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            if (player.isShiftKeyDown()) {
                ItemStack back = new ItemStack(ModContent.DUMMY.get());
                if (!player.getInventory().add(back)) player.drop(back, false);
                puff();
                discard();
            } else {
                clear();
                clearFire();
                removeAllEffects();
                goHome();
                player.displayClientMessage(Component.translatable("message.runemagic.dummy_reset"), true);
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(ModContent.DUMMY.get());
    }

    // ---- it stands there ----

    @Override
    protected float tickHeadTurn(float yRot, float step) {
        yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = getYRot();
        return 0;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {
    }

    @Override
    protected void doPush(Entity entity) {
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ARMOR_STAND_HIT;
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return List.of();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (home == null) return;
        tag.putDouble("HomeX", home.x);
        tag.putDouble("HomeY", home.y);
        tag.putDouble("HomeZ", home.z);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("HomeX")) home = new Vec3(tag.getDouble("HomeX"), tag.getDouble("HomeY"), tag.getDouble("HomeZ"));
    }
}
