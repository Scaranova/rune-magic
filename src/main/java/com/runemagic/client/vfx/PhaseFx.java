package com.runemagic.client.vfx;

import com.runemagic.client.vfx.style.ElementStyle;
import com.runemagic.vfx.CastFx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The phases of a cast (docs/VFX-PASS2.md section 2): P2 beat, P3 release, P5 impact, P6 second, P7
 * linger (P1, the charge, is {@link ChargeShow}; P4, travel, belongs to the shapes). Each phase has its share of the cast's particles. Decoration only: it
 * stays inside the server's geometry and draws no hit that did not happen.
 */
final class PhaseFx {

    /** What one cast has left and what its runes add. */
    static final class State {
        final int[] impact;
        final int[] linger;
        final FxPools pools;
        final int scale;
        boolean longLinger, power, range;
        /** A set piece plays this cast's screen filters and shake. */
        boolean spectacle;
        int splits;

        State(int scale) {
            this.scale = scale;
            impact = new int[]{share(scale, 1) + share(scale, 2)};
            linger = new int[]{share(scale, 3)};
            pools = new FxPools(scale);
        }
    }

    private static final Map<Integer, State> casts = new LinkedHashMap<>(16, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, State> eldest) {
            return size() > 32;
        }
    };

    private PhaseFx() {
    }

    private static int share(int scale, int phase) {
        return (int) (FxMath.BUDGET[scale] * FxMath.PHASE_SHARE[phase]);
    }

    static State state(int seed, int scale) {
        return casts.computeIfAbsent(seed, k -> new State(Math.max(0, Math.min(2, scale))));
    }

    static ElementStyle.Spell spell(FxContext ctx, ShapeFx.Layer l) {
        return new ElementStyle.Spell(ctx, l.look(), l.cw(), l.element() == null ? 32 : l.element().rpm());
    }

    static ElementStyle style(ShapeFx.Layer l) {
        return ElementStyle.of(l.element() == null ? "" : l.element().id());
    }

    // ---- P2 beat and P3 release ----

    static void release(CastFx fx, Vec3 tip, Vec3 look, State s, int rgb, double beauty) {
        FxContext ctx = new FxContext(fx.seed() ^ 0x3E1, s.scale, beauty, false, share(s.scale, 0));
        ctx.pools = s.pools;
        ShapeFx.Frame f = ShapeFx.Frame.of(look);
        Vec3 wand = tip.add(look.scale(0.3));
        if (s.scale >= 2) VfxClock.hitStop(2);
        ctx.flash(wand, 0.7f + 0.5f * s.scale, rgb, 0.8f, 2 + s.scale);
        // the recoil ring at the wand
        ctx.ring(tip, look, 0.55f + 0.35f * s.scale + (s.power ? 0.25f : 0), false, rgb, true, 5, 0.85f);
        if (s.power) ctx.ring(wand, look, 0.9f + 0.35f * s.scale, false, 0xFFFFFF, true, 7, 0.6f);
        int lines = ctx.count(6, 1);
        for (int i = 0; i < lines; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, r = 0.15 + 0.45 * ctx.geo.nextDouble();
            Vec3 from = wand.add(f.right().scale(Math.cos(a) * r)).add(f.up().scale(Math.sin(a) * r));
            VfxParticle p = ctx.particle(from, VfxTextures.SPEED_LINE, new int[]{0xFFFFFF, rgb}, true, 0.05f, 5 + s.scale);
            FxContext.velocity(p, look.scale(s.range ? 1.1 : 0.6));
            p.stretch = s.range ? 1.6f : 1f;
            ctx.add(p, false);
        }
        // split: one planet cog per copy, round the wand
        for (int i = 0; i < Math.min(8, s.splits); i++) {
            double a = Math.PI * 2 * i / s.splits;
            Vec3 at = wand.add(f.right().scale(Math.cos(a) * 0.55)).add(f.up().scale(Math.sin(a) * 0.55));
            VfxDecal cog = new VfxDecal(at, f.right(), f.up(), 0.14f, VfxTextures.PLANET_COG, 0xFFFFFF);
            cog.spin = -14;
            cog.holdTicks = 8;
            ctx.add(cog, false);
        }
    }

    // ---- P5 impact, P6 second, P7 linger ----

    /**
     * The layers shared by every impact, after the shape and element have drawn their own.
     *
     * @param delay  ticks until the shape arrives
     * @param later  whether a real second beat follows (delayed stage or echo), so no decorative bloom is added
     * @param radius the effect's real radius at {@code at}
     */
    static void impact(FxContext ctx, State s, ShapeFx.Layer primary, java.util.List<ShapeFx.Layer> layers,
                       Vec3 at, float radius, int delay, boolean later, boolean stage) {
        int rgb = primary.look().tint();
        ElementStyle style = style(primary);
        VfxEmitter.later(delay, () -> {
            Vec3 g = FxContext.ground(at, 4);
            Vec3 ground = g != null && at.y - g.y < 3 ? g : null;
            // the ground ring and the vertical ring round the hit
            if (ground != null) ctx.ring(ground.add(0, 0.05, 0), null, radius, !primary.cw(), rgb, !primary.look().dark(), 8 + 2 * s.scale, 0.8f);
            Vec3 view = HitFx.toCamera(at);
            ctx.ring(at, new Vec3(view.x, 0, view.z), Math.min(2.5f, radius * 0.6f), !primary.cw(), 0xFFFFFF, true, 5 + s.scale, 0.5f);
            // P7: what the ground keeps, from the linger share
            int budget = FxMath.take(s.linger, s.scale, 0);
            if (ground == null || budget <= 0 && !s.longLinger) return;
            FxContext after = new FxContext(ctx.seed ^ 0x71, s.scale, ctx.beauty, true, budget);
            after.pools = s.pools;
            if (after.beauty <= 0) return;
            float size = Math.min(radius, 1.2f + 1.3f * s.scale);
            VfxEmitter.later(4, () -> {
                style.residue(spell(after, primary), ground, size);
                // the other elements leave their own mark beside it
                for (ShapeFx.Layer l : layers) {
                    if (l != primary && l.element() != null) style(l).residue(spell(after, l), ground, size * 0.6f);
                }
                glints(after, ground, size, rgb, (s.longLinger ? 2 : 1) * (s.scale == 0 ? 20 : s.scale == 1 ? 36 : 100));
            });
        });
        // a small clutch gear engages where a triggered stage leaves from
        if (stage) {
            VfxDecal gear = VfxDecal.flat(at.add(0, 0.1, 0), 0.6f, VfxTextures.GLYPH_INNER, rgb);
            gear.spin = 12;
            gear.holdTicks = 8;
            ctx.add(gear, false);
            FxSound.play("create:mechanical_press_activation", at, 0.7f, 1.3f);
        }
        // P6: a decorative second bloom when no real stage follows (medium and up)
        if (!later && !stage && s.scale >= 1) {
            VfxEmitter.later(delay + (s.scale == 1 ? 5 : 10), () -> {
                ctx.ring(at, HitFx.toCamera(at), radius * 0.45f, !primary.cw(), rgb, true, 6, 0.55f);
                ctx.flash(at, Math.min(3, radius * 0.7f), rgb, 0.4f, 5);
            });
        }
    }

    private static void glints(FxContext ctx, Vec3 ground, float radius, int rgb, int ticks) {
        VfxRenderer.add(VfxEmitter.of(age -> {
            if (age % 6 == 0) {
                double a = ctx.geo.nextDouble() * Math.PI * 2, r = radius * ctx.geo.nextDouble();
                VfxParticle p = ctx.particle(ground.add(Math.cos(a) * r, 0.15 + ctx.geo.nextDouble(), Math.sin(a) * r),
                        VfxTextures.GLINT, new int[]{0xFFFFFF, rgb}, true, 0.05f, 14);
                p.vy = 0.01;
                p.flicker = true;
                ctx.add(p, false);
            }
            return age < ticks && Minecraft.getInstance().level != null;
        }));
    }
}
