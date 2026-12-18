package com.runemagic;

import com.runemagic.SpellCaster.Cast;
import com.runemagic.SpellCaster.Hit;
import com.runemagic.SpellCaster.Reach;
import com.runemagic.engine.Spell;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxZenith;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.ProjectileUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zenith: the effect is cast from a point above the caster, down onto what they aim at. The sky point is
 * {@code zenith_height} blocks up and never above the first solid block over the caster, so it cannot fire through a
 * roof; from there a Line, Point or Chain runs down to the target, a Cone opens downwards, and a Sphere is dropped on
 * it. The sight from the sky point is checked as for any shape: a roof between it and the target stops the strike there.
 * A glint at the sky point warns everyone near for {@code zenith_delay_ticks} before the strike. Pillar and Trap already
 * act on the ground and ignore Zenith, as does the Ward Wand's standing barrier. Entities only, through the cast's ledger
 * and PvP rules like any other shape.
 */
public final class Zenith {

    static final double DEFAULT_HEIGHT = 12, DEFAULT_RANGE = 16;
    static final int DEFAULT_DELAY = 8;
    /** Ticks between the shells of one split effect on a shell wand. */
    static final int SHELL_STAGGER = 3;
    /** How far below a roof the sky point stays. */
    static final double ROOF_GAP = 0.3;
    /** A followed creature further than this from where it was chosen (a teleport) has slipped the strike. */
    static final double LEASH = 8;
    /** A Zenith cone's footprint at the target, at most this many times a normal cone's radius at its end. */
    static final double CONE_FOOTPRINT = 1.5;

    private Zenith() {
    }

    /** Whether this effect is cast from above: it carries Zenith and its shape has an origin to move. */
    static boolean applies(Spell.Effect e) {
        if (e.stat("zenith_height", 0) <= 0) return false;
        String shape = Deliveries.shape(e);
        return !shape.equals("pillar") && !shape.equals("trap");
    }

    /**
     * The selector marker of an effect cast from above, and what it comes down on.
     *
     * @param target the spot it comes down on (a triggered stage, a struck creature), or null until {@link #aim} finds it
     * @param follow the creature a blade's blow or a drone chose: the strike moves with it until it lands; else null
     * @param lock   the creature an attending wand locked onto from the eye: the only one this strike reaches, else null
     * @param offset where the strike comes down relative to {@code follow} (the side copies of a Split)
     */
    record FromAbove(Vec3 target, LivingEntity follow, LivingEntity lock, Vec3 offset) implements SpellCaster.Selector {
        FromAbove(Vec3 target) {
            this(target, null, null, Vec3.ZERO);
        }

        FromAbove(Vec3 target, LivingEntity follow) {
            this(target, follow, null, Vec3.ZERO);
        }

        @Override
        public Reach find(Vec3 origin, Vec3 dir) {
            throw new IllegalStateException("a marker, never asked");
        }

        /**
         * With its spot found: the given one, or what the aim from the eye meets. An attending wand's Point or helping
         * Chain locks as it does from the hand, on the creature nearest the crosshair (the caster with none).
         */
        FromAbove aim(Cast c, Spell.Effect e, String shape, Vec3 eye, Vec3 dir) {
            if (target != null) return this;
            double range = e.stat("range", DEFAULT_RANGE);
            if (SpellCaster.attends(c, e, shape)) {
                LivingEntity found = SpellCaster.attendPoint(c, eye, dir, range, lockRadius(e)).hits().get(0).target();
                return new FromAbove(SpellCaster.center(found), null, found, Vec3.ZERO);
            }
            return new FromAbove(aimed(c, eye, dir, range));
        }

        /** Where copy {@code k} of a split effect comes down; only the first keeps the lock. */
        FromAbove beside(Spell.Effect e, Vec3 aim, int k) {
            if (k == 0) return this;
            Vec3 at = Zenith.beside(e, target, aim, k);
            return new FromAbove(at, follow, null, offset.add(at.subtract(target)));
        }

        /** The spot now: it moves with a followed creature, and stays put once that one is gone or out of reach. */
        Vec3 spot(Cast c) {
            if (follow == null || follow.level() != c.level || !SpellCaster.valid(c, follow)) return target;
            Vec3 now = SpellCaster.center(follow).add(offset);
            return now.distanceTo(target) <= LEASH ? now : target;
        }
    }

    private static double lockRadius(Spell.Effect e) {
        return e.stat("lock_radius", 2);
    }

    /** A locked strike: the locked creature if it is still by the spot and in sight of the sky point, else nothing. */
    private static Reach locked(Cast c, Spell.Effect e, String shape, ParticleOptions look, Vec3 sky, Vec3 spot, LivingEntity lock) {
        Vec3 at = SpellCaster.center(lock);
        // the caster's own self-lock holds wherever they run to
        boolean held = lock.isAlive() && lock.level() == c.level && (lock == c.caster || at.distanceTo(spot) <= lockRadius(e))
                && SpellCaster.clear(c, sky, at);
        Reach r = held ? new Reach(List.of(new Hit(lock, 1)), at) : new Reach(List.of(), spot);
        return shape.equals("chain") ? SpellCaster.chainFrom(c, e, r, look, true) : r;
    }

    /**
     * A Zenith cone reaches from the sky point to its target, far past its own range: it is given that length and
     * narrowed (never widened) so that its footprint there is at most {@link #CONE_FOOTPRINT} times the radius a normal
     * cone of its range has at its end. A copy for selecting and drawing only: the ledger knows the effect by identity.
     */
    static Spell.Effect narrowed(Spell.Effect e, double length, double reach) {
        double range = e.stat("range", 6), angle = Math.min(170, e.stat("angle_degrees", 45));
        double tan = Math.tan(Math.toRadians(angle / 2)) * Math.min(1, CONE_FOOTPRINT * range / Math.max(1e-6, length));
        Map<String, Double> stats = new LinkedHashMap<>(e.stats());
        stats.put("range", reach);
        stats.put("angle_degrees", 2 * Math.toDegrees(Math.atan(tan)));
        return new Spell.Effect(e.cell(), e.shapeId(), e.rpm(), stats, e.elements(), e.triggers(), e.synergies());
    }

    /** The point above {@code base}: {@code zenith_height} up, or just under the first solid block on the way there. */
    static Vec3 sky(Cast c, Spell.Effect e, Vec3 base) {
        Vec3 up = base.add(0, e.stat("zenith_height", DEFAULT_HEIGHT), 0);
        HitResult roof = c.level.clip(new ClipContext(base.add(0, 0.1, 0), up, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, c.caster));
        if (roof.getType() == HitResult.Type.MISS) return up;
        return new Vec3(base.x, Math.max(base.y, roof.getLocation().y - ROOF_GAP), base.z);
    }

    /** What the aim meets: the creature or surface within {@code range}, else the point at range. */
    static Vec3 aimed(Cast c, Vec3 eye, Vec3 dir, double range) {
        Vec3 end = SpellCaster.aimEnd(c, eye, dir, range);
        EntityHitResult on = ProjectileUtil.getEntityHitResult(c.level, c.caster, eye, end, new AABB(eye, end).inflate(1),
                x -> SpellCaster.valid(c, x));
        if (on != null) return SpellCaster.center(on.getEntity());
        // a block hit sits on the block's face: step back off it, into the open
        return end.subtract(dir.normalize().scale(0.05));
    }

    /**
     * Where copy {@code k} of a split effect comes down: the first on the aimed spot itself, the others beside it, right
     * and left in turn. The aim is resolved once: copies fanned like a Split would pass the target and land far behind.
     */
    static Vec3 beside(Spell.Effect e, Vec3 spot, Vec3 aim, int k) {
        Vec3 side = new Vec3(-aim.z, 0, aim.x);
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        int step = k % 2 == 1 ? (k + 1) / 2 : -(k / 2);
        return spot.add(side.scale(step * Math.max(2, e.stat("radius", 0))));
    }

    /** One copy of an effect from above: the glint now, the strike {@code zenith_delay_ticks} later. */
    static void run(Cast c, Spell.Effect e, String shape, ParticleOptions look, Vec3 o, FromAbove above, int depth,
                    double strength, boolean echo) {
        Vec3 sky = sky(c, e, o);
        int delay = delay(e);
        Vec3 stop = tell(c, e, sky, above.spot(c), delay, false, above.follow());
        if (depth == 0 && !echo) c.keyMoments.add(stop);
        SpellCaster.later(c, delay, () -> {
            Vec3 spot = above.spot(c), down = spot.subtract(sky);
            double length = down.length();
            Vec3 dir = length < 1e-6 ? new Vec3(0, -1, 0) : down.scale(1 / length);
            Vec3 from = sky;
            // a Sphere is dropped: it bursts on the target, or on whatever is in the way
            if (shape.equals("sphere")) from = SpellCaster.aimEnd(c, sky, dir, length).add(0, 0.25, 0);
            Spell.Effect drawn = shape.equals("cone") ? narrowed(e, length, length + 1) : e;
            Reach r = above.lock() != null ? locked(c, e, shape, look, sky, spot, above.lock())
                    : SpellCaster.select(c, drawn, shape, from, dir, look, length + 1);
            CastFxServer.effect(depth, drawn, from, dir, r.end(), SpellCaster.targets(r));
            SpellCaster.applyReach(c, e, r, from, dir, strength, echo);
            // a beam from the sky skips off the ground it strikes
            if (above.lock() == null && Ricochet.applies(c, e, shape, depth)) {
                Ricochet.after(c, e, shape, look, from, dir, length + 1, r, depth, strength, echo, 0, new boolean[1]);
                return;
            }
            GravityWell.open(c, e, r, dir, strength, echo);
            if (!echo) SpellCaster.runTriggers(c, e, r, dir, depth, true);
        });
    }

    /**
     * A shell wand's effect with Zenith: its shells leave the sky point, one per copy (Split), each onto its own spot
     * (see {@link #beside}), {@link #SHELL_STAGGER} ticks apart. Unlike Artillery Strike's barrage they are aimed shells
     * from above the caster, not a rain over the target.
     */
    static void shells(Cast c, Spell.Effect e, Vec3 eye, Vec3 aim) {
        int n = Math.min(Barrage.MAX_SHELLS, 1 + (int) Math.round(Math.max(0, e.stat("projectiles", 0))));
        Vec3 sky = sky(c, e, eye);
        Vec3 spot = aimed(c, eye, aim, e.stat("throw_range", 24));
        for (int k = 0; k < n; k++) {
            Vec3 target = beside(e, spot, aim, k);
            int delay = delay(e) + k * SHELL_STAGGER;
            Vec3 stop = tell(c, e, sky, target, delay, true, null);
            if (k == 0) c.keyMoments.add(stop);
            SpellCaster.later(c, delay, () -> ShellEntity.drop(c, e, sky, target, eye, aim));
        }
    }

    private static int delay(Spell.Effect e) {
        return (int) Math.max(1, Math.round(e.stat("zenith_delay_ticks", DEFAULT_DELAY)));
    }

    /** Sends the tell; returns where the way down stops: {@code target}, or the first solid block before it. */
    private static Vec3 tell(Cast c, Spell.Effect e, Vec3 sky, Vec3 target, int delay, boolean shell, LivingEntity follow) {
        Vec3 stop = SpellCaster.aimEnd(c, sky, target.subtract(sky), sky.distanceTo(target));
        boolean element = !e.elements().isEmpty();
        FxZenith.send(c.level, new FxZenith(c.caster.getId(), sky, stop, delay, e.shapeId(),
                element ? e.elements().get(0).elementId() : "",
                element && e.elements().get(0).polarity() == com.runemagic.engine.Direction.CW,
                CastFxServer.currentScale(), shell, follow == null ? -1 : follow.getId()));
        return stop;
    }
}
