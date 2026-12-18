package com.runemagic;

import com.runemagic.DeliveryFx.Kind;
import com.runemagic.SpellCaster.Cast;
import com.runemagic.engine.Escapement;
import com.runemagic.engine.Spell;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The Sentinel's drone. It hovers by its owner and fires the spell's core effects one after another at the nearest
 * hostile it can see. After the last one it reloads, each new volley paid in honey like a cast, up to {@code volleys}.
 * It is not a living entity (no spell selects it), but blows and projectiles bring it down.
 */
public class DroneEntity extends Entity implements ItemSupplier {

    /** One drone per caster entity (a Deployer shares its owner's UUID): launching another replaces it. */
    private static final Map<ServerPlayer, DroneEntity> ACTIVE = new HashMap<>();

    private Cast cast;
    private List<Spell.Effect> shots = List.of();
    /** Takes the honey of one more volley; false when there is none left. */
    private BooleanSupplier reload = () -> false;
    private int next, life, interval, cooldown, volleys;
    /** Ticks until the last beat of the shot being fired (an Escapement on the core). */
    private int beating;
    private double seek, health;

    public DroneEntity(EntityType<? extends DroneEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static void reset() {
        ACTIVE.clear();
    }

    static boolean active(ServerPlayer caster) {
        DroneEntity d = ACTIVE.get(caster);
        return d != null && !d.isRemoved();
    }

    /** Connects the caster's drone to its honey: {@code pay} takes the price of one volley, or returns false. */
    static void supply(ServerPlayer caster, BooleanSupplier pay) {
        if (active(caster)) ACTIVE.get(caster).reload = pay;
    }

    static void launch(Cast c, Spell.Stage spell) {
        DroneEntity old = ACTIVE.get(c.caster);
        if (old != null) old.leave();
        if (spell.effects().isEmpty()) return;
        DroneEntity d = ModEntities.DRONE.get().create(c.level);
        d.cast = c;
        d.shots = spell.effects();
        double seconds = 0;
        for (Spell.Effect e : d.shots) {
            seconds = Math.max(seconds, e.stat("drone_seconds", 12));
            d.seek = Math.max(d.seek, e.stat("seek_range", 12));
            d.health = Math.max(d.health, e.stat("drone_health", 10));
        }
        Spell.Effect first = d.shots.get(0);
        d.life = (int) Math.max(1, Math.round(seconds * 20));
        d.interval = (int) Math.max(1, Math.round(first.stat("fire_interval_ticks", 15)));
        d.volleys = (int) Math.round(first.stat("volleys", 1));
        d.cooldown = d.interval;
        d.setPos(perch(c.caster));
        c.level.addFreshEntity(d);
        ACTIVE.put(c.caster, d);
        DeliveryFx.fire(Kind.DRONE_UP, d, d.position(), null);
    }

    private static Vec3 perch(Entity owner) {
        return owner.position().add(0, owner.getBbHeight() + 0.7, 0);
    }

    private void leave() {
        if (isRemoved()) return;
        discard();
        ACTIVE.remove(cast.caster, this);
        DeliveryFx.fire(Kind.DRONE_DOWN, this, position(), null);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (cast == null) {
            discard();
            return;
        }
        if (beating > 0) beating--;
        if (!Deliveries.present(cast) || --life < 0 && beating <= 0 || beating <= 0 && next >= shots.size() && volleys <= 1) {
            leave();
            return;
        }
        Vec3 to = perch(cast.caster);
        setPos(position().distanceToSqr(to) > 256 ? to : position().lerp(to, 0.25));
        if (--cooldown > 0) return;
        LivingEntity target = target();
        if (target == null) return;
        // Paid only with a target in sight, so an idle drone drinks nothing.
        if (next >= shots.size()) {
            if (!reload.getAsBoolean()) {
                leave();
                return;
            }
            volleys--;
            next = 0;
            cast = new Cast(cast);
        }
        Spell.Effect shot = shots.get(next++);
        fire(cast, shot, target, 1);
        int burst = (Escapement.beats(shot.stats()) - 1) * Escapement.ticks(shot.stats());
        if (burst > 0) {
            beating = burst + 1;
            SpellCaster.repeat(cast, shot, (c, strength) -> {
                LivingEntity now = isRemoved() ? null : target();
                if (now != null) fire(c, shot, now, strength);
            });
        }
        cooldown = burst + interval;
    }

    private LivingEntity target() {
        Vec3 eye = position().add(0, 0.3, 0);
        return level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye).inflate(seek),
                        x -> hostile(x) && SpellCaster.center(x).distanceTo(eye) <= seek && SpellCaster.clear(cast, eye, SpellCaster.center(x)))
                .stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(this))).orElse(null);
    }

    /** Monsters, mobs hunting the owner, and whoever last hurt the owner. Players only in that last case, and only under PvP. */
    private boolean hostile(LivingEntity x) {
        if (!SpellCaster.valid(cast, x) || SpellCaster.ally(cast, x) || !SpellCaster.harmAllowed(cast, x)) return false;
        if (x == cast.caster.getLastHurtByMob()) return true;
        if (x instanceof Player) return false;
        return x instanceof Enemy || x instanceof Mob m && m.getTarget() == cast.caster;
    }

    private void fire(Cast c, Spell.Effect e, LivingEntity target, double strength) {
        Vec3 eye = position().add(0, 0.3, 0), at = SpellCaster.center(target);
        Vec3 aim = at.subtract(eye).normalize();
        DeliveryFx.fire(Kind.DRONE_SHOT, this, at, e);
        if (Zenith.applies(e)) {
            // from above the drone onto its target
            SpellCaster.resolve(c, e, eye, aim, new Zenith.FromAbove(at, target), 1, strength);
            return;
        }
        switch (Deliveries.shape(e)) {
            case "sphere" -> SpellCaster.resolve(c, e, at, aim, null, 1, strength);
            case "trap" -> SpellCaster.resolve(c, e, eye, new Vec3(0, -1, 0), null, 1, strength);
            case "chain" -> SpellCaster.resolve(c, e, eye, aim,
                    (o, d) -> SpellCaster.chainFrom(c, e, Deliveries.only(target), SpellCaster.look(e), false), 1, strength);
            case "point" -> SpellCaster.resolve(c, e, eye, aim, (o, d) -> Deliveries.only(target), 1, strength);
            case "pillar" -> SpellCaster.resolve(c, e, at, aim, SpellCaster.LANDED, 1, strength);
            default -> SpellCaster.resolve(c, e, eye, aim, null, 1, strength);
        }
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || cast == null || amount <= 0) return false;
        Entity by = source.getEntity();
        // The owner's side cannot bring it down, so its own sweeping blows and spells pass.
        if (by instanceof LivingEntity le && SpellCaster.ally(cast, le)) return false;
        health -= amount;
        if (health <= 0) leave();
        return true;
    }

    @Override
    public ItemStack getItem() {
        return new ItemStack(Items.COPPER_INGOT);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
