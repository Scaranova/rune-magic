package com.runemagic;

import com.runemagic.DeliveryFx.Kind;
import com.runemagic.SpellCaster.Cast;
import com.runemagic.engine.Spell;
import com.runemagic.engine.WandSpec;
import com.runemagic.vfx.FxBarrage;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/**
 * Artillery Strike: on a shell wand, the core Spheres that carry Split do not fly from the
 * wand. The aimed spot is fixed at cast; a flare marks it, and {@code barrage_delay_ticks} later their copies fall one
 * every {@code barrage_interval_ticks}, scattered over {@code scatter_radius} around it. Each shell is one copy of its
 * Sphere at its landing point, through the cast's ledger: copies of one effect share its key, so a creature under
 * several shells of one Sphere takes it once. An Echo fires {@code echo_delay_ticks} after each of its Sphere's shells
 * (they share the echo key, so it too lands once per creature). Entities only: nothing touches a block.
 *
 * <p>Honey is charged once, at cast; with no block or creature on the aim within {@code throw_range}, or one closer than
 * {@code min_range}, the cast is refused before honey is charged. If the caster dies, logs out or changes dimension, the
 * shells still to fall are called off (as for every delayed part of a cast).
 */
public final class Barrage {

    public static final int MAX_SHELLS = 10;
    /** Shells fall from this far above their landing points (visual only: they land on schedule). */
    public static final float FALL_FROM = 24;
    static final double DEFAULT_DELAY = 30, DEFAULT_INTERVAL = 4, DEFAULT_SCATTER = 6;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    /** Tests only: when set, replaces every barrage's scatter radius (0 drops all shells on the aimed spot). */
    public static Double scatterForTests;

    private Barrage() {
    }

    /** A core Sphere with Split and no Zenith, on a shell wand: it falls as a barrage. */
    static boolean applies(Spell.Effect e) {
        return Deliveries.shape(e).equals("sphere") && e.stat("projectiles", 0) > 0 && !Zenith.applies(e);
    }

    static List<Spell.Effect> effects(Spell.Stage spell) {
        return spell.effects().stream().filter(Barrage::applies).toList();
    }

    /** The effects' shells in firing order: interleaved so each effect's shells spread through the barrage, at most 10. */
    public static List<Spell.Effect> order(List<Spell.Effect> effects) {
        List<Spell.Effect> out = new ArrayList<>();
        int[] left = effects.stream().mapToInt(e -> 1 + (int) Math.round(Math.max(0, e.stat("projectiles", 0)))).toArray();
        for (boolean more = true; more && out.size() < MAX_SHELLS; ) {
            more = false;
            for (int i = 0; i < effects.size() && out.size() < MAX_SHELLS; i++) {
                if (left[i]-- > 0) {
                    out.add(effects.get(i));
                    more = true;
                }
            }
        }
        return out;
    }

    /** Even scatter over a disc (golden-angle spiral), turned by the seed; y stays the centre's. */
    public static List<Vec3> scatter(Vec3 centre, double radius, int n, int seed) {
        double phase = new Random(seed).nextDouble() * 2 * Math.PI;
        List<Vec3> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            double r = radius * Math.sqrt((i + 0.5) / n), a = phase + i * GOLDEN_ANGLE;
            out.add(new Vec3(centre.x + r * Math.cos(a), centre.y, centre.z + r * Math.sin(a)));
        }
        return out;
    }

    /** The aimed spot: the creature or block the aim meets within throw_range and beyond min_range, else null. */
    static Vec3 aim(ServerPlayer caster, List<Spell.Effect> effects) {
        double range = effects.stream().mapToDouble(e -> e.stat("throw_range", 24)).max().orElse(24);
        double min = effects.stream().mapToDouble(e -> e.stat("min_range", 5)).max().orElse(5);
        Vec3 eye = caster.getEyePosition(), end = eye.add(caster.getLookAngle().scale(range));
        HitResult block = caster.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        // a block hit sits on the block's face: step back off it, into the open
        Vec3 stop = block.getType() == HitResult.Type.MISS ? null : block.getLocation().subtract(caster.getLookAngle().scale(0.05));
        Vec3 rayEnd = stop == null ? end : stop;
        EntityHitResult on = ProjectileUtil.getEntityHitResult(caster.level(), caster, eye, rayEnd,
                new AABB(eye, rayEnd).inflate(1), x -> SpellCaster.valid(caster, x));
        Vec3 at = on != null ? on.getEntity().position() : stop;
        return at == null || at.distanceTo(eye) < min ? null : at;
    }

    /** Whether a shell wand's cast would fizzle for want of a spot to strike (checked before honey is charged). */
    static boolean noTarget(ServerPlayer caster, WandSpec wand, Spell.Stage spell) {
        if (!wand.traits().delivery().equals("shell")) return false;
        List<Spell.Effect> effects = effects(spell);
        return !effects.isEmpty() && aim(caster, effects) == null;
    }

    /** Starts the barrage of these effects; returns false (nothing happens) if there is no spot to strike. */
    static boolean start(Cast c, List<Spell.Effect> effects) {
        Vec3 centre = aim(c.caster, effects);
        if (centre == null) {
            for (Spell.Effect e : effects) {
                DeliveryFx.fire(Kind.SHELL_FIZZLE, c.caster, c.caster.getEyePosition(), e);
                SpellCaster.expire(c, e, c.caster.position(), c.caster.getLookAngle());
            }
            return false;
        }
        Spell.Effect first = effects.get(0);
        int delay = (int) Math.max(1, Math.round(first.stat("barrage_delay_ticks", DEFAULT_DELAY)));
        int interval = (int) Math.max(1, Math.round(first.stat("barrage_interval_ticks", DEFAULT_INTERVAL)));
        double radius = scatterForTests != null ? scatterForTests : Math.max(0, first.stat("scatter_radius", DEFAULT_SCATTER));
        List<Spell.Effect> shells = order(effects);
        int seed = Objects.hash(c.caster.getUUID(), c.level.getGameTime(), System.identityHashCode(c));
        List<Vec3> landings = new ArrayList<>();
        List<Integer> ticks = new ArrayList<>();
        // a point with no open column (deep in a wall) lands on the aimed spot instead
        Vec3 home = ground(c.level, centre);
        if (home == null) home = centre;
        for (Vec3 p : scatter(centre, radius, shells.size(), seed)) {
            Vec3 at = ground(c.level, p);
            landings.add(at != null ? at : home);
        }
        for (int i = 0; i < shells.size(); i++) ticks.add(delay + i * interval);
        c.keyMoments.add(centre);
        DeliveryFx.fire(Kind.BARRAGE_FLARE, c.caster, centre, null);
        FxBarrage.send(c.level, new FxBarrage(c.caster.getId(), seed, centre, (float) radius, FALL_FROM, landings, ticks, false));
        Vec3 aim = c.caster.getLookAngle();
        for (int i = 0; i < shells.size(); i++) {
            Spell.Effect e = shells.get(i);
            Vec3 at = landings.get(i);
            SpellCaster.later(c, ticks.get(i), () -> {
                DeliveryFx.fire(Kind.SHELL_IMPACT, c.caster, at, e);
                SpellCaster.resolveShell(c, e, at, aim);
            });
        }
        return true;
    }

    /**
     * The first surface under {@code p}, a hand above it so sight lines clear the ground. A point inside terrain (a
     * slope, a wall the scatter crosses) climbs up to 4 blocks to open air first; null if there is none.
     */
    static Vec3 ground(ServerLevel level, Vec3 p) {
        for (int dy = 0; dy <= 4; dy++) {
            // from a little above: a clip that starts on a face steps 1/1000 of its length into the block below
            Vec3 from = p.add(0, dy + 0.1, 0);
            if (solid(level, from)) continue;
            HitResult hit = level.clip(new ClipContext(from, from.add(0, -16, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    net.minecraft.world.phys.shapes.CollisionContext.empty()));
            return (hit.getType() == HitResult.Type.MISS ? from : hit.getLocation()).add(0, 0.25, 0);
        }
        return null;
    }

    /** Whether {@code v} is inside a block's collision shape. */
    public static boolean solid(ServerLevel level, Vec3 v) {
        net.minecraft.core.BlockPos b = net.minecraft.core.BlockPos.containing(v);
        var shape = level.getBlockState(b).getCollisionShape(level, b);
        return !shape.isEmpty() && shape.toAabbs().stream().anyMatch(box -> box.move(b).contains(v));
    }
}
