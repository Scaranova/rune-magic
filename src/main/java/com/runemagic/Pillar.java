package com.runemagic;

import com.runemagic.SpellCaster.Cast;
import com.runemagic.SpellCaster.Hit;
import com.runemagic.SpellCaster.Reach;
import com.runemagic.engine.Spell;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.engine.Direction;
import com.runemagic.vfx.FxPillar;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The Pillar shape: a vertical column {@code height} blocks tall and {@code radius} wide, standing on the
 * ground under the aim (the first block within {@code range}, then straight down). {@code telegraph_ticks} (10) after
 * the cast a gear circle has glowed there, the column fires once on everything inside it. A Pillar launches nothing by
 * itself: it carries its Element, and the Uplift modifier ({@link Uplift}) does the uppercut. Entities only: the column
 * touches no block.
 */
final class Pillar {

    static final double DEFAULT_RADIUS = 2, DEFAULT_HEIGHT = 8, DEFAULT_RANGE = 10;
    static final int DEFAULT_TELEGRAPH = 10;
    /** How far below the aimed point the ground is looked for. */
    static final double DROP = 24;

    private Pillar() {
    }

    /**
     * The ground point under the aim, a little above the surface, or null if there is no ground below it. When the
     * effect was delivered ({@code landed}: a shell or a drone's shot), {@code origin} already is where it landed.
     */
    static Vec3 spot(Cast c, Spell.Effect e, Vec3 origin, Vec3 dir, boolean landed) {
        Vec3 look = dir.normalize();
        Vec3 end = landed ? origin : SpellCaster.aimEnd(c, origin, look, e.stat("range", DEFAULT_RANGE));
        // a block hit sits on the block's face: step back off it, into the open
        Vec3 p = end.subtract(look.scale(0.05));
        for (int dy = 0; dy <= 4; dy++) {
            Vec3 from = p.add(0, dy + 0.1, 0);
            if (Barrage.solid(c.level, from)) continue;
            HitResult hit = c.level.clip(new ClipContext(from, from.add(0, -DROP, 0), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
            return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation().add(0, 0.05, 0);
        }
        return null;
    }

    /** Everything alive inside the column at {@code at}: within the radius of its axis, from the ground up to its height. */
    static Reach reach(Cast c, Spell.Effect e, Vec3 at) {
        double r = Math.max(0.5, e.stat("radius", DEFAULT_RADIUS)), h = Math.max(1, e.stat("height", DEFAULT_HEIGHT));
        List<Hit> out = new ArrayList<>();
        AABB box = new AABB(at.x - r - 1, at.y - 1, at.z - r - 1, at.x + r + 1, at.y + h, at.z + r + 1);
        Vec3 base = at.add(0, 0.5, 0);
        for (LivingEntity t : c.level.getEntitiesOfClass(LivingEntity.class, box, x -> SpellCaster.valid(c, x))) {
            double dx = t.getX() - at.x, dz = t.getZ() - at.z;
            double reach = r + t.getBbWidth() / 2;
            boolean inside = dx * dx + dz * dz <= reach * reach && t.getBoundingBox().maxY > at.y - 0.1
                    && t.getY() < at.y + h;
            if (inside && SpellCaster.clear(c, base, SpellCaster.center(t))) out.add(new Hit(t, 1));
        }
        // a wand that includes its caster helps them too when they stand in the column
        if (c.traits.includeCaster() && out.stream().noneMatch(x -> x.target() == c.caster)
                && Math.hypot(c.caster.getX() - at.x, c.caster.getZ() - at.z) <= r + c.caster.getBbWidth() / 2
                && c.caster.getBoundingBox().maxY > at.y - 0.1 && c.caster.getY() < at.y + h) {
            out.add(new Hit(c.caster, 1));
        }
        out.sort(Comparator.comparingDouble(x -> x.target().distanceToSqr(at)));
        return new Reach(out, at);
    }

    /** One copy of a Pillar effect: the tell now, the column {@code telegraph_ticks} later (through the cast's ledger). */
    static void run(Cast c, Spell.Effect e, ParticleOptions look, Vec3 o, Vec3 d, int depth, double strength, boolean echo,
                    boolean landed) {
        Vec3 at = spot(c, e, o, d, landed);
        if (at == null) {
            // no ground under the aim: the column has nowhere to stand, as for a shot that hit nothing
            if (!echo) {
                Vec3 end = landed ? o : o.add(d.normalize().scale(e.stat("range", DEFAULT_RANGE)));
                SpellCaster.runTriggers(c, e, new Reach(List.of(), end), d, depth, true);
            }
            return;
        }
        double radius = Math.max(0.5, e.stat("radius", DEFAULT_RADIUS)), height = Math.max(1, e.stat("height", DEFAULT_HEIGHT));
        int delay = (int) Math.max(1, Math.round(e.stat("telegraph_ticks", DEFAULT_TELEGRAPH)));
        float lift = (float) (e.stat("uplift", 0) > 0 ? Uplift.launch(c, e) : -e.stat("slam", 0));
        if (depth == 0 && !echo) c.keyMoments.add(at);
        FxPillar.send(c.level, new FxPillar(c.caster.getId(), at, (float) radius, (float) height, delay, lift,
                e.elements().isEmpty() ? "" : e.elements().get(0).elementId(),
                !e.elements().isEmpty() && e.elements().get(0).polarity() == Direction.CW,
                com.runemagic.vfx.CastFxServer.currentScale(), false, Uplift.main(e),
                com.runemagic.vfx.CastFxServer.currentForce()));
        SpellCaster.later(c, delay, () -> {
            Reach r = reach(c, e, at);
            CastFxServer.effect(depth, e, o, d, at, SpellCaster.targets(r));
            SpellCaster.applyReach(c, e, r, at, d, strength, echo);
            GravityWell.open(c, e, r, d, strength, echo);
            if (!echo) SpellCaster.runTriggers(c, e, r, d, depth, true);
        });
    }
}
