package com.runemagic.client.vfx;

import com.runemagic.client.post.ScreenFx;
import com.runemagic.vfx.FxWell;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * A Gravity Well: a black heart inside a thin ring of bent light, a tilted disc of glowing matter turning round it, and
 * everything loose near it spiralling in. The ground shows how far it reaches. A clockwise well shudders and implodes
 * (a breath in, a flash, a shockwave); a counter-clockwise one lets go softly.
 */
public final class WellFx {

    private static final int VIOLET = 0x9B6BFF, PALE = 0xE9DCFF;
    /** The black heart, a unit ball. */
    private static final float[] BALL = new SculptGeom().egg(0, 0, 0, 1, 1, 1, 0, (u, v) -> 0x05030A).vertices();
    /** Ticks the heart takes to swallow itself before an implosion. */
    private static final int BREATH = 5;

    /** Debug (screenshots): wells opened. */
    public static int debugWells;

    private WellFx() {
    }

    public static void start(FxWell p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        debugWells++;
        double beauty = FxClient.beauty(p.caster(), p.at());
        FxContext ctx = new FxContext(p.at().hashCode() ^ p.caster(), p.scale(), beauty, true, FxMath.BUDGET[p.scale()]);
        FxLook look = FxLook.of(p.element(), p.cw());
        int tint = p.element().isEmpty() || look.dark() ? VIOLET : look.tint();
        FxSource source = FxClient.source(p.caster(), p.scale()).withForce(p.force());
        // it hangs over the crowd it gathers, or their bodies would hide it; a massive one is a small black sun
        boolean massive = p.scale() == 2;
        Vec3 at = p.at().add(0, massive ? 1.4 : 1.5, 0);
        int life = Math.max(8, p.ticks());
        float size = massive ? 1.35f : 0.42f + 0.16f * p.scale() + 0.02f * p.radius();

        heart(ctx, at, size, life, p.crush());
        disc(ctx, at, size, life, tint);
        Vec3 g = FxContext.ground(at, 4);
        if (g != null) ground(ctx, g.add(0, 0.03, 0), p.radius(), life, tint);
        ctx.flash(at, size * 5, VIOLET, 0.8f, 6);
        FxSound.play("minecraft:block.beacon.deactivate", at, 1.6f, 0.55f);
        FxSound.play("minecraft:entity.warden.sonic_charge", at, 1.2f, p.crush() ? 1.5f : 0.9f);
        ScreenFx.play(ScreenFx.Filter.VOID_SWIRL, 0.6f, Math.min(life, 24), tint, at, source);

        VfxRenderer.add(VfxEmitter.of(age -> {
            if (age >= life) return false;
            double t = age / (double) life;
            infall(ctx, at, g, p.radius(), tint, t, p.crush());
            // the pull, felt: rings run in along the ground, faster toward the end of a crushing well
            int every = p.crush() ? Math.max(4, 9 - (int) (6 * t)) : 12;
            if (age % every == 0 && g != null) ctx.ring(g.add(0, 0.06, 0), null, p.radius() * 0.95f, true, tint, true, 12, 0.5f);
            if (age % 8 == 0) CameraShake.rumble(p.crush() ? 0.10f + 0.12f * (float) t : 0.06f, at, p.radius() + 6, source);
            if (age % 20 == 10) FxSound.play("minecraft:block.portal.ambient", at, 0.7f, 0.5f + (p.crush() ? 0.5f * (float) t : 0));
            return true;
        }));
        VfxEmitter.later(life, () -> {
            if (p.crush()) implode(ctx, at, g, p, size, tint, source);
            else letGo(ctx, at, size, tint);
        });
    }

    private static void heart(FxContext ctx, Vec3 at, float size, int life, boolean crush) {
        VfxSculpt ball = new VfxSculpt(BALL, life + 2, time -> {
            double s = size * (1 + 0.04 * Math.sin(time * 0.9));
            // the breath before an implosion: it swells, then swallows itself
            double left = life - time;
            if (crush && left < BREATH) s *= Math.max(0.05, left > BREATH - 2 ? 1.25 : left / BREATH);
            return new VfxSculpt.Pose(at, new Vec3(0, 1, 0), new Vec3(0, 0, 1), s);
        });
        ball.growTicks = 4;
        ball.fadeTicks = crush ? 1 : 8;
        ball.hotRgb = VIOLET;
        ball.rimRgb = PALE;
        ball.underRgb = VIOLET;
        ball.under = 0.15f;
        ball.rim = 0.55f;
        ctx.add(ball);
        // light bent round it: a thin bright ring and a soft halo, both turned to the viewer
        halo(ctx, at, VfxTextures.SHOCKWAVE_RING, PALE, size * 3.1f, 0.95f, life);
        halo(ctx, at, VfxTextures.SHOCKWAVE_RING, VIOLET, size * 4.0f, 0.45f, life);
        halo(ctx, at, VfxTextures.SOFT_DOT, VIOLET, size * 6.5f, 0.35f, life);
    }

    private static void halo(FxContext ctx, Vec3 at, VfxSprite sprite, int rgb, float size, float alpha, int life) {
        VfxParticle h = ctx.particle(at, sprite, new int[]{rgb}, true, size, life);
        h.alpha = alpha;
        h.alphaCurve = VfxParticle.AlphaCurve.HARD;
        h.flicker = true;
        ctx.add(h, true);
    }

    /** Matter circling the heart, hot near it and in the element's colour further out. */
    private static void disc(FxContext ctx, Vec3 at, float size, int life, int tint) {
        double a = ctx.geo.nextDouble() * Math.PI * 2;
        Vec3 axis = new Vec3(0.34 * Math.cos(a), 1, 0.34 * Math.sin(a)).normalize();
        float[][] rings = {{2.2f, 0.95f, 26}, {3.3f, 0.6f, 17}, {4.6f, 0.35f, 11}};
        int[] colours = {PALE, VfxParticle.lerpRgb(PALE, tint, 0.6f), tint};
        for (int i = 0; i < rings.length; i++) {
            VfxMesh m = new VfxMesh(VfxMesh.Shape.DISC, at, size * rings[i][0], VfxTextures.HEAT_RIBBON, life + 4, 28, 2, 0.5);
            m.axis = axis;
            m.rgb = colours[i];
            m.alpha = rings[i][1];
            m.rim = 0;
            m.uRepeat = 5 - i;
            m.uScroll = 0.02f;
            m.spin = rings[i][2];
            m.growTicks = 6 + 2 * i;
            m.fadeTicks = 6;
            ctx.add(m, i == 0);
        }
    }

    private static void ground(FxContext ctx, Vec3 g, float radius, int life, int tint) {
        // how far it reaches: never left out, it tells who should run
        VfxDecal edge = VfxDecal.flat(g, radius, VfxTextures.GROUND_CIRCLE, tint);
        edge.additive = true;
        edge.alpha = 0.55f;
        edge.spin = -3;
        edge.popTicks = 5;
        edge.holdTicks = Math.max(1, life - 5);
        edge.fadeTicks = 6;
        ctx.add(edge, true);
        VfxDecal dark = VfxDecal.terrain(g, radius * 0.6f, VfxTextures.VOID_STAIN, 0xFFFFFF, 60);
        dark.alpha = 0.55f;
        dark.popTicks = 8;
        dark.scaleFrom = 0.2f;
        dark.holdTicks = Math.max(1, life - 4);
        dark.fadeTicks = 14;
        dark.edgeFade = true;
        ctx.add(dark, false);
    }

    /** What it swallows this tick: streaks of light from the edge, and grit off the ground. */
    private static void infall(FxContext ctx, Vec3 at, Vec3 g, float radius, int tint, double t, boolean crush) {
        // paced over the well's life, so that a long one does not run dry half-way
        int n = (int) Math.round((2 + 2 * ctx.scale) * Math.min(1, ctx.beauty) * (crush ? 1.6 : 1));
        if (ctx.beauty > 0) n = Math.max(1, n);
        for (int i = 0; i < n; i++) {
            double a0 = ctx.geo.nextDouble() * Math.PI * 2, r0 = radius * (0.55 + 0.45 * ctx.geo.nextDouble());
            boolean grit = g != null && i % 3 == 2;
            double h0 = grit ? g.y - at.y + 0.1 : (ctx.geo.nextDouble() - 0.35) * radius * 0.5;
            int life = ctx.life(crush ? 13 : 19);
            VfxParticle s = ctx.particle(at, grit ? VfxTextures.PEBBLE : VfxTextures.SPARK_STREAK,
                    grit ? FxLook.EARTH : new int[]{tint, VIOLET, 0xFFFFFF}, !grit, grit ? 0.12f : 0.14f, life);
            s.x = s.px = at.x + Math.cos(a0) * r0;
            s.y = s.py = at.y + h0;
            s.z = s.pz = at.z + Math.sin(a0) * r0;
            s.mover = q -> {
                double k = Math.min(1, (q.age + 1) / (double) q.life), r = r0 * (1 - k * k), a = a0 + k * k * Math.PI * 2.2;
                q.vx = at.x + Math.cos(a) * r - q.x;
                q.vy = at.y + h0 * (1 - k * k) - q.y;
                q.vz = at.z + Math.sin(a) * r - q.z;
            };
            s.alphaCurve = VfxParticle.AlphaCurve.HARD;
            if (!grit) s.stretch = 0.5f;
            if (VfxRenderer.room() > 0) {
                s.tell = false;
                VfxRenderer.add(s);
            }
            if (!grit && i == 0) ctx.add(VfxRibbon.trailOf(s, 6, 0.09f), false);
        }
    }

    private static void implode(FxContext ctx, Vec3 at, Vec3 g, FxWell p, float size, int tint, FxSource source) {
        boolean massive = p.scale() == 2;
        ctx.flash(at, 2.4f + 2.2f * p.scale(), 0xFFFFFF, 0.95f, 5);
        ctx.flash(at, 4.5f + 2.5f * p.scale(), tint, 0.7f, 9);
        ctx.ring(at, null, p.radius() * 0.8f, false, PALE, true, 9, 1);
        ctx.ring(at, new Vec3(0.5, 0.6, 0.3), p.radius() * 0.6f, false, tint, true, 8, 0.8f);
        if (g != null) {
            ctx.ring(g.add(0, 0.08, 0), null, p.radius() * 1.1f, false, tint, true, 13, 0.9f);
            VfxDecal crack = VfxDecal.flat(g.add(0, 0.04, 0), Math.min(3.2f, p.radius() * 0.5f), VfxTextures.CRACK_WEB, tint);
            crack.additive = true;
            crack.popTicks = 2;
            crack.holdTicks = 14;
            crack.fadeTicks = 18;
            ctx.add(crack, false);
        }
        int n = ctx.count(22, 1);
        for (int i = 0; i < n; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, up = ctx.geo.nextDouble() * 1.4 - 0.4, v = 0.25 + 0.4 * ctx.geo.nextDouble();
            VfxParticle s = ctx.particle(at, i % 2 == 0 ? VfxTextures.SPARK_STREAK : VfxTextures.VOID_SHARD, new int[]{0xFFFFFF, tint, VIOLET},
                    true, i % 2 == 0 ? 0.2f : 0.28f, ctx.life(16));
            FxContext.velocity(s, new Vec3(Math.cos(a), up, Math.sin(a)).normalize().scale(v));
            s.drag = 0.86;
            s.stretch = 0.4f;
            ctx.add(s, false);
        }
        FxSound.play("minecraft:entity.warden.sonic_boom", at, massive ? 2.2f : 1.3f, 1.25f);
        FxSound.play("minecraft:entity.generic.explode", at, 1.4f, 0.6f);
        CameraShake.rumble(0.3f + 0.2f * p.scale(), at, p.radius() + 12, source);
        ScreenFx.play(ScreenFx.Filter.RIPPLE, 1, 16, tint, at, source);
        ScreenFx.play(ScreenFx.Filter.ABERRATION, 0.8f, 8, tint, at, source);
        String el = p.element().substring(p.element().indexOf(':') + 1);
        if (!FxClient.spectacle(p.caster())) BlastFx.play(el.isEmpty() ? "void" : el, "well", tint, at, p.radius() * 0.6, 1, source);
        if (massive) ScreenFx.play(ScreenFx.Filter.IMPACT_FRAME, 1, 3, tint, at, source);
    }

    private static void letGo(FxContext ctx, Vec3 at, float size, int tint) {
        ctx.ring(at, null, size * 5, false, PALE, true, 12, 0.6f);
        ctx.flash(at, size * 4, tint, 0.5f, 8);
        FxSound.play("minecraft:block.beacon.power_select", at, 0.9f, 0.6f);
    }
}
