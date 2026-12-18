package com.runemagic;

import com.runemagic.DeliveryFx.Kind;
import com.runemagic.SpellCaster.Cast;
import com.runemagic.SpellCaster.Reach;
import com.runemagic.engine.Spell;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/** An artillery shell: flies an arc to the aimed spot and resolves its effect where it comes down. Harmless itself. */
public class ShellEntity extends Entity implements ItemSupplier {

    private static final double GRAVITY = 0.06;
    private static final int MAX_TICKS = 200;

    private Cast cast;
    private Spell.Effect effect;
    /** {@code from}: the caster's eye at cast, which min_range is measured from. */
    private Vec3 from = Vec3.ZERO, aim = Vec3.ZERO;
    /** A shell of a split Zenith effect: the copies are the shells themselves, so it resolves a single one. */
    private boolean single;
    /** A Zenith shell bursts on reaching its spot, after this many ticks; 0: it flies on until it hits something. */
    private int fuse;

    /** Ricochet: bounces off blocks still to come, and those done. */
    private int bouncesLeft, bounced;

    public ShellEntity(EntityType<? extends ShellEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static void launch(Cast c, Spell.Effect e, Vec3 eye, Vec3 aim) {
        double range = e.stat("throw_range", 24);
        Vec3 target = SpellCaster.aimEnd(c, eye, aim, range);
        EntityHitResult on = ProjectileUtil.getEntityHitResult(c.level, c.caster, eye, target, new AABB(eye, target).inflate(1),
                x -> SpellCaster.valid(c, x));
        if (on != null) target = SpellCaster.center(on.getEntity());
        fire(c, e, eye, target, eye, aim, false);
    }

    /** A Zenith shell: it leaves the sky point for {@code target}; min_range still counts from the caster. */
    static void drop(Cast c, Spell.Effect e, Vec3 sky, Vec3 target, Vec3 eye, Vec3 aim) {
        fire(c, e, sky, target, eye, aim, true);
    }

    private static void fire(Cast c, Spell.Effect e, Vec3 start, Vec3 target, Vec3 eye, Vec3 aim, boolean single) {
        ShellEntity shell = ModEntities.SHELL.get().create(c.level);
        shell.cast = c;
        shell.effect = e;
        shell.from = eye;
        shell.aim = aim;
        shell.single = single;
        shell.bouncesLeft = Ricochet.bounces(e);
        shell.setPos(start);
        int ticks = Math.max(6, (int) Math.ceil(target.distanceTo(start) / 1.2));
        if (single) {
            // no lob from the sky point: it would carry the shell into the roof that clamped that point. The longest
            // flight that starts level or downwards has ticks * (ticks - 1) <= 2 * drop / g.
            double drop = Math.max(0, start.y - target.y);
            ticks = Math.min(ticks, Math.max(4, (int) ((1 + Math.sqrt(1 + 8 * drop / GRAVITY)) / 2)));
            shell.fuse = ticks;
        }
        // Position after n ticks of "move, then fall": n*v - g*n*(n-1)/2.
        shell.setDeltaMovement(target.subtract(start).scale(1.0 / ticks).add(0, GRAVITY * (ticks - 1) / 2, 0));
        c.level.addFreshEntity(shell);
        DeliveryFx.fire(Kind.SHELL_LAUNCH, shell, target, e);
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement(), here = position(), next = here.add(v);
        if (level().isClientSide) {
            setPos(next);
            setDeltaMovement(v.add(0, -GRAVITY, 0));
            return;
        }
        if (cast == null || !Deliveries.present(cast)) {
            discard();
            return;
        }
        HitResult block = level().clip(new ClipContext(here, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = block.getType() == HitResult.Type.MISS ? next : block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level(), this, here, end, new AABB(here, end).inflate(1),
                x -> SpellCaster.valid(cast, x));
        if (hit != null) land(hit.getLocation(), (LivingEntity) hit.getEntity());
        else if (block.getType() != HitResult.Type.MISS && bouncesLeft > 0 && tickCount <= MAX_TICKS) bounce((net.minecraft.world.phys.BlockHitResult) block, v);
        else if (block.getType() != HitResult.Type.MISS || tickCount > MAX_TICKS) land(end.subtract(v.normalize().scale(0.3)), null);
        else if (fuse > 0 && tickCount >= fuse) land(next, null);
        else {
            setPos(next);
            setDeltaMovement(v.add(0, -GRAVITY, 0));
        }
    }

    /** Off a block: it keeps three quarters of its speed and flies on, stronger. */
    private void bounce(net.minecraft.world.phys.BlockHitResult block, Vec3 v) {
        Vec3 n = Vec3.atLowerCornerOf(block.getDirection().getNormal()), out = Ricochet.reflect(v, n).scale(0.75);
        bouncesLeft--;
        bounced++;
        // the timed burst belongs to the first flight only
        fuse = 0;
        setPos(block.getLocation().add(n.scale(0.1)));
        setDeltaMovement(out);
        hasImpulse = true;
        hurtMarked = true;
        Ricochet.tell(cast, effect, block.getLocation(), n, out.normalize(), bounced);
    }

    private void land(Vec3 at, LivingEntity struck) {
        discard();
        Cast c = cast;
        Spell.Effect e = effect;
        if (at.distanceTo(from) < e.stat("min_range", 5)) {
            DeliveryFx.fire(Kind.SHELL_FIZZLE, this, at, e);
            SpellCaster.expire(c, e, at, aim);
            return;
        }
        DeliveryFx.fire(Kind.SHELL_IMPACT, this, at, e);
        SpellCaster.Selector selector = switch (Deliveries.shape(e)) {
            case "point" -> (o, d) -> strike(c, e, o, struck);
            case "chain" -> (o, d) -> SpellCaster.chainFrom(c, e, strike(c, e, o, struck), SpellCaster.look(e), false);
            case "pillar" -> SpellCaster.LANDED;
            default -> null;
        };
        double gain = Ricochet.gain(e, bounced);
        if (single) SpellCaster.resolveShell(c, e, at, aim, selector, gain);
        else SpellCaster.resolve(c, e, at, aim, selector, gain);
    }

    /** The entity the shell struck, or the nearest one within strike_radius of the landing point. */
    private static Reach strike(Cast c, Spell.Effect e, Vec3 at, LivingEntity struck) {
        if (struck != null && struck.isAlive()) return Deliveries.only(struck);
        double r = e.stat("strike_radius", 1.5);
        return c.level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r + 2),
                        x -> SpellCaster.valid(c, x) && SpellCaster.center(x).distanceTo(at) <= r + x.getBbWidth() / 2 && SpellCaster.clear(c, at, SpellCaster.center(x)))
                .stream().min(Comparator.comparingDouble(x -> SpellCaster.center(x).distanceToSqr(at)))
                .map(Deliveries::only).orElse(new Reach(List.of(), at));
    }

    @Override
    public ItemStack getItem() {
        return new ItemStack(Items.FIRE_CHARGE);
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
