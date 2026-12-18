package com.runemagic;

import com.runemagic.SpellCaster.Cast;
import com.runemagic.SpellCaster.Reach;
import com.runemagic.engine.Direction;
import com.runemagic.engine.Spell;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxBounce;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Ricochet modifier: a Point, Line, Chain or Cone that meets a block bounces off it as light off a mirror and flies
 * on, up to {@code bounces} times, {@code bounce_gain} stronger each time. A Point or Chain stops at the first creature it
 * reaches; a Line goes through creatures until its last bounce. One effect still hits a creature at most once. The
 * effect's triggers fire once: OnHit at the first hit, the others where the flight ends. An artillery shell bounces
 * itself instead. Sphere, Trap and Pillar, a wand that locks on (Mender) and the Ward Wand's barriers have nothing to
 * bounce and ignore it.
 */
final class Ricochet {

    static final String ID = "runemagic:ricochet";
    /** Ticks between a bounce and the next leg: the eye can follow the zigzag. */
    static final int LEG_TICKS = 3;
    /** Range of every leg after the first, as a share of the effect's own. */
    static final double LEG_RANGE = 0.8;

    private Ricochet() {
    }

    static int bounces(Spell.Effect e) {
        return (int) Math.round(Math.max(0, e.stat("bounces", 0)));
    }

    /** Strength after {@code n} bounces. */
    static double gain(Spell.Effect e, int n) {
        return 1 + n * e.stat("bounce_gain", 0);
    }

    static Vec3 reflect(Vec3 d, Vec3 n) {
        return d.subtract(n.scale(2 * d.dot(n)));
    }

    static boolean applies(Cast c, Spell.Effect e, String shape, int depth) {
        if (bounces(e) <= 0 || SpellCaster.attends(c, e, shape)) return false;
        // a shell has used its bounces on the way
        if (depth == 0 && c.traits.delivery().equals("shell")) return false;
        return shape.equals("point") || shape.equals("line") || shape.equals("chain") || shape.equals("cone");
    }

    /** The first leg, from the wand (or where a trigger fired). */
    static void start(Cast c, Spell.Effect e, String shape, ParticleOptions look, Vec3 o, Vec3 d, int depth, double strength,
                      boolean echo) {
        leg(c, e, shape, look, o, d, depth, strength, echo, 0, new boolean[1]);
    }

    private static double range(Spell.Effect e, String shape) {
        return e.stat("range", switch (shape) {
            case "cone" -> 6;
            case "line" -> 12;
            case "chain" -> 10;
            default -> 16;
        });
    }

    private static void leg(Cast c, Spell.Effect e, String shape, ParticleOptions look, Vec3 o, Vec3 d, int depth, double strength,
                            boolean echo, int k, boolean[] fired) {
        double length = range(e, shape) * (k == 0 ? 1 : LEG_RANGE), gain = gain(e, k), before = c.bounceGain;
        Reach r = SpellCaster.select(c, e, shape, o, d, look, length);
        if (depth == 0 && k == 0 && !echo) c.keyMoments.add(r.end());
        // later legs start at the wall, not at the wand: drawn as a deeper stage
        CastFxServer.effect(depth + (k == 0 ? 0 : 1), e, o, d, r.end(), SpellCaster.targets(r));
        c.bounceGain = before * gain;
        SpellCaster.applyReach(c, e, r, o, d, strength * gain, echo);
        c.bounceGain = before;
        after(c, e, shape, look, o, d, length, r, depth, strength, echo, k, fired);
    }

    /** What follows leg {@code k}: the next one off the block it met, or the end of the flight. */
    static void after(Cast c, Spell.Effect e, String shape, ParticleOptions look, Vec3 o, Vec3 d, double length, Reach r, int depth,
                      double strength, boolean echo, int k, boolean[] fired) {
        boolean hit = !r.hits().isEmpty(), stops = hit && (shape.equals("point") || shape.equals("chain"));
        Vec3 aim = d.normalize();
        BlockHitResult wall = stops || k >= bounces(e) ? null : c.level.clip(new ClipContext(o, o.add(aim.scale(length)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.caster));
        if (wall == null || wall.getType() == HitResult.Type.MISS || wall.isInside()) {
            GravityWell.open(c, e, r, d, strength * gain(e, k), echo);
            if (!echo && !fired[0]) SpellCaster.runTriggers(c, e, r, d, depth, true);
            return;
        }
        if (hit && !echo && !fired[0]) {
            fired[0] = true;
            SpellCaster.runTriggers(c, e, r, d, depth, true);
        }
        Vec3 n = Vec3.atLowerCornerOf(wall.getDirection().getNormal()), out = reflect(aim, n);
        tell(c, e, wall.getLocation(), n, out, k + 1);
        Vec3 from = wall.getLocation().add(n.scale(0.06));
        SpellCaster.later(c, LEG_TICKS, () -> leg(c, e, shape, look, from, out, depth, strength, echo, k + 1, fired));
    }

    /** Shows a bounce to everyone near it. */
    static void tell(Cast c, Spell.Effect e, Vec3 at, Vec3 normal, Vec3 out, int n) {
        boolean element = !e.elements().isEmpty();
        CastFxServer.broadcast(c.level, at, c.massive, new FxBounce(c.caster.getId(), at, normal, out, n,
                element ? e.elements().get(0).elementId() : "", element && e.elements().get(0).polarity() == Direction.CW,
                c.massive ? 2 : CastFxServer.currentScale()), true);
    }
}
