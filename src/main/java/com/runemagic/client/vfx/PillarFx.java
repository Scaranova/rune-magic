package com.runemagic.client.vfx;

import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.post.ScreenFx;
import com.runemagic.vfx.CastFx;
import com.runemagic.vfx.FxPillar;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The Pillar shape and Rising Lance. The tell arrives with the cast: a warm
 * ground glow, a turning brass gear circle the size of the column with a counter-turning inner ring, rings that close
 * in on it and an energy hum that builds (the dodge window, shown to everyone in range, never dropped). When the column
 * fires, the element rises in the column. Earth shows its stone faces in place of the light shaft.
 * Two shockwave rings, rising sparks and a bass punch mark the launch. Targets thrown
 * up by an Uplift column leave a short trail. A massive column is taller and wider, rings climb the beam, and the
 * caster's cinematic frames it. All of it shares one particle budget per column.
 */
public final class PillarFx {

    private static final int BRASS = 0xFFC247, SPARK = 0xFFE6A0;
    /** The beam lives this long, the trail of a launched target this long. */
    private static final int BEAM_TICKS = 18, TRAIL_TICKS = 16;
    /** At most this many launched targets get a trail. */
    private static final int TRAILS = 8;

    /** Debug (screenshots): columns received and fired. */
    public static int debugTells, debugFires;

    private PillarFx() {
    }

    public static void start(FxPillar p) {
        Spectacle.onStage(FxStage.PILLAR, p, p.centre());
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        debugTells++;
        boolean own = FxClient.isLocal(p.caster());
        FxLook look = FxLook.of(p.element(), p.cw());
        int tint = look.tint();
        double beauty = FxClient.barrageBeauty(p.caster(), p.centre());
        int scale = p.scale();
        FxContext ctx = new FxContext(p.centre().hashCode() ^ p.caster(), scale, beauty, true, FxMath.BUDGET[scale]);
        Vec3 floor = floor(p.centre());
        boolean massive = scale == CastFx.MASSIVE;
        tell(p, floor, tint, massive);
        VfxEmitter.later(Math.max(1, p.delayTicks()), () -> fire(p, ctx, look, floor, tint, massive));
        if (own && massive) {
            CinematicDirector.focus(floor.add(0, p.height() * 0.5, 0), p.height() * 0.7 + p.radius() * 2, p.delayTicks() + 34);
        }
    }

    private static Vec3 floor(Vec3 c) {
        Vec3 g = FxContext.ground(c.add(0, 1, 0), 4);
        return (g != null ? g : c).add(0, 0.03, 0);
    }

    // ---- the tell ----

    private static void tell(FxPillar p, Vec3 floor, int tint, boolean massive) {
        float r = Math.max(1, p.radius());
        int hold = p.delayTicks();
        VfxDecal glow = VfxDecal.flat(floor.add(0, 0.01, 0), r * 1.5f, VfxTextures.GROUND_GLOW, BRASS);
        glow.additive = true;
        glow.alpha = 0.45f;
        glow.popTicks = Math.max(2, hold / 2);
        glow.holdTicks = hold;
        glow.fadeTicks = 10;
        glow.curve = VfxDecal.Curve.BURST;
        glow.scaleFrom = 0.3f;
        glow.tell = true;
        VfxRenderer.add(glow);
        VfxDecal circle = VfxDecal.flat(floor.add(0, 0.02, 0), r * 1.15f, VfxTextures.GROUND_CIRCLE, 0xFFFFFF);
        circle.spin = 2.4f;
        circle.popTicks = 4;
        circle.holdTicks = hold;
        circle.fadeTicks = 6;
        circle.alpha = 0.95f;
        circle.tell = true;
        VfxRenderer.add(circle);
        VfxDecal inner = VfxDecal.flat(floor.add(0, 0.03, 0), r * 0.55f, VfxTextures.GLYPH_INNER, tint);
        inner.spin = -4.5f;
        inner.popTicks = 5;
        inner.holdTicks = hold;
        inner.fadeTicks = 6;
        inner.additive = true;
        inner.tell = true;
        VfxRenderer.add(inner);
        // the hum builds: rings close in on the circle faster and brighter as the column nears
        int rings = Math.max(2, Math.min(4, hold / 3));
        for (int i = 0; i < rings; i++) {
            int wait = i * Math.max(2, hold / (rings + 1));
            int life = Math.max(4, hold - wait);
            VfxEmitter.later(wait, () -> {
                VfxDecal ring = VfxDecal.flat(floor.add(0, 0.04, 0), r * (massive ? 2.2f : 1.7f), VfxTextures.SHOCKWAVE_RING, tint);
                ring.curve = VfxDecal.Curve.COLLAPSE;
                ring.scaleFrom = 0.2f;
                ring.popTicks = Math.min(life, 8);
                ring.holdTicks = 0;
                ring.fadeTicks = 2;
                ring.additive = true;
                ring.alpha = 0.55f + 0.1f * (float) rings;
                ring.tell = true;
                VfxRenderer.add(ring);
            });
        }
        FxSound.play("minecraft:block.beacon.ambient", floor, 2.5f, 0.6f);
        FxSound.play("minecraft:block.respawn_anchor.charge", floor, 1.6f, massive ? 0.5f : 0.75f);
        VfxEmitter.later(Math.max(1, hold - 2), () -> FxSound.play("minecraft:block.beacon.power_select", floor, 2f, 1.5f));
    }

    // ---- the column fires ----

    private static void fire(FxPillar p, FxContext ctx, FxLook look, Vec3 floor, int tint, boolean massive) {
        debugFires++;
        float r = Math.max(1, p.radius()), h = Math.max(2, p.height());
        float wide = massive ? 1.35f : 1f;
        Vec3 top = floor.add(0, h, 0);
        // the element's own column; where it replaces the body, the beam behind it stays thin
        ShapeFx.Layer layer = new ShapeFx.Layer(look, p.element().isEmpty() ? null
                : new com.runemagic.vfx.FxEffect.Element(p.element(), p.cw(), 1, 32, java.util.Map.of()), 1, true);
        FxContext body = new FxContext(ctx.seed ^ 0x9A, ctx.scale, ctx.beauty, true, FxMath.BUDGET[ctx.scale] / 2);
        boolean own = !p.element().isEmpty() && PhaseFx.style(layer).pillar(PhaseFx.spell(body, layer), floor, r, h);
        String element = FxLook.path(p.element());
        boolean stone = element.equals("earth");
        boolean fire = element.equals("fire");
        if (fire) {
            // The tongues carry the height. A short pulse below them leaves the next beat room.
            ctx.flash(floor.add(0, 0.6, 0), r, tint, 0.42f, 4);
            ctx.groundGlow(floor, r, tint, 0.35f, 8, false);
        } else if (!stone) {
            beam(ctx, look, floor, top, r, h, wide, tint, massive, own);
        }
        // the shockwave: two rings on the ground, a wide one after a narrow one
        ctx.ring(floor.add(0, 0.05, 0), null, stone ? r : r * (massive ? 4.6f : 3.2f), false, tint, !stone, 10, 0.9f);
        VfxEmitter.later(3, () -> ctx.ring(floor.add(0, 0.06, 0), null, stone ? r : r * (massive ? 6.5f : 4.6f),
                false, stone ? FxLook.DUST[1] : 0xFFFFFF, !stone, 12, 0.6f));
        if (massive) climbingRings(floor, r, h, tint);
        sparks(ctx, look, floor, r, h, massive);
        trails(p, floor, tint, massive);
        // the punch
        FxSound.play("minecraft:entity.generic.explode", floor, 4f, massive ? 0.45f : 0.6f);
        FxSound.play("minecraft:block.beacon.activate", floor, 3f, 1.6f);
        if (massive) FxSound.play("minecraft:entity.lightning_bolt.impact", floor, 3f, 0.7f);
        // a spectacle cast's column is Spectacle's to shake and filter
        if (!FxClient.spectacle(p.caster())) {
            FxSource source = FxClient.source(p.caster(), p.scale()).withForce(p.force());
            ScreenFx.impact(element, "pillar", tint, floor, false, source);
            BlastFx.play(element, "pillar", tint, floor.add(0, 0.6, 0), p.radius() * 1.5, 1, source);
            if (p.upliftMain()) CameraShake.rumble(0.35f, floor, 32, source);
        }
        if (p.upliftMain()) heavy(ctx, floor, r, tint, massive, !stone && !fire);
    }

    private static void beam(FxContext ctx, FxLook look, Vec3 floor, Vec3 top, float r, float h,
                             float wide, int tint, boolean massive, boolean own) {
        float thin = own ? 0.4f : 1;
        // the beam: the element's colour, its core paler but not white, so stacked layers keep their hue
        int[] rimRamp = {tint, look.coreRamp()[look.coreRamp().length - 1]};
        for (int i = 0; i < 2; i++) {
            VfxRibbon rim = new VfxRibbon(List.of(floor, top), r * (i == 0 ? 2.1f : 1.3f) * wide * thin, BEAM_TICKS);
            rim.tiled(VfxTextures.BEAM_GLOW, 0.25f, 0.2f);
            rim.ramp = i == 0 ? rimRamp : new int[]{look.coreRamp()[0], tint};
            rim.alpha = i == 0 ? 0.45f : 0.55f;
            rim.growTicks = 2;
            rim.fadeTicks = 10;
            rim.spectacle = massive;
            VfxRenderer.add(rim);
        }
        VfxRibbon core = new VfxRibbon(List.of(floor, top.add(0, h * 0.25, 0)), r * 0.45f * wide * thin, BEAM_TICKS - 4);
        core.tiled(VfxTextures.BEAM_CORE, 0.3f, 0.35f);
        core.ramp = new int[]{0xFFFFFF, look.coreRamp()[0], tint};
        core.alpha = 0.75f;
        core.growTicks = 2;
        core.fadeTicks = 9;
        core.spectacle = massive;
        VfxRenderer.add(core);
        // light: a flash at the foot and one at the top of the column
        ctx.flash(floor.add(0, 0.6, 0), r * 3.2f * wide, tint, 0.9f, 7);
        ctx.flash(floor.add(0, 1.2, 0), r * 1.2f, look.coreRamp()[0], 0.6f, 4);
        ctx.flash(top, r * 2.2f * wide, tint, 0.7f, 8);
        ctx.groundGlow(floor, r * 2.2f, tint, 0.7f, 18, look.dark());
    }

    /** Uplift is the main rune: the launch is the spell, so the ground bursts and debris goes up with it. */
    private static void heavy(FxContext ctx, Vec3 floor, float r, int tint, boolean massive, boolean bright) {
        if (bright) {
            ctx.ring(floor.add(0, 0.08, 0), null, r * (massive ? 8.5f : 6f), false, 0xFFFFFF, true, 14, 0.95f);
            VfxEmitter.later(5, () -> ctx.ring(floor.add(0, 0.09, 0), null, r * (massive ? 10f : 7.2f), false, tint, true, 16, 0.6f));
            ctx.flash(floor.add(0, 0.8, 0), r * 3f, tint, 0.6f, 4);
        }
        Minecraft mc = Minecraft.getInstance();
        BlockState state = mc.level == null ? null : mc.level.getBlockState(BlockPos.containing(floor.subtract(0, 0.1, 0)));
        int rgb = 0x8A7A62;
        if (state != null && !state.isAir()) {
            int col = state.getMapColor(mc.level, BlockPos.containing(floor.subtract(0, 0.1, 0))).col;
            if (col != 0) rgb = col;
        }
        // slabs of the ground it stands on, on their own allowance so the sparks cannot starve them
        ctx.budget += massive ? 48 : 30;
        int bits = massive ? 40 : 24;
        if (ctx.beauty <= 0) bits = 0;
        for (int i = 0; i < bits; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, d = r * ctx.geo.nextDouble();
            VfxParticle q = ctx.particle(floor.add(Math.cos(a) * d, 0.2, Math.sin(a) * d), VfxTextures.ROCK_SLAB, new int[]{rgb}, false,
                    (float) (0.3 + 0.4 * ctx.geo.nextDouble() * (i % 3 == 0 ? 1.5 : 1)), ctx.life(44));
            FxContext.velocity(q, new Vec3(Math.cos(a) * 0.12, (massive ? 0.75 : 0.5) + 0.35 * ctx.geo.nextDouble(), Math.sin(a) * 0.12));
            // VfxParticle.tick adds gravity. A positive value sent the debris accelerating into the sky.
            q.gravity = -0.065;
            q.drag = 0.97;
            q.frame = ctx.geo.nextInt(4);
            q.emissive = false;
            q.bounce(floor.y, 0.3);
            q.rollSpeed = (float) ((ctx.deco.nextDouble() - 0.5) * 0.5);
            ctx.add(q, false);
        }
        FxSound.play("minecraft:entity.generic.explode", floor, 5f, 0.35f);
        FxSound.play("minecraft:item.mace.smash_ground_heavy", floor, 4f, 0.7f);
    }

    /** A massive column: rings climb the beam, one every other tick, a little wider as they rise. */
    private static void climbingRings(Vec3 floor, float r, float h, int tint) {
        int steps = 9;
        VfxRenderer.add(VfxEmitter.of(age -> {
            float f = (age + 1) / (float) steps;
            VfxDecal ring = VfxDecal.flat(floor.add(0, h * f, 0), r * (1.6f + 0.5f * f), VfxTextures.SHOCKWAVE_RING, f > 0.5f ? 0xFFFFFF : tint);
            ring.additive = true;
            ring.curve = VfxDecal.Curve.BURST;
            ring.scaleFrom = 0.6f;
            ring.popTicks = 5;
            ring.holdTicks = 0;
            ring.fadeTicks = 3;
            ring.alpha = 0.9f;
            ring.spectacle = true;
            ring.tell = true;
            VfxRenderer.add(ring);
            return age + 1 < steps;
        }));
    }

    /** Streaks shoot up from the circle's edge and the beam's body, within the column's own budget. */
    private static void sparks(FxContext ctx, FxLook look, Vec3 floor, float r, float h, boolean massive) {
        int n = ctx.count(18, 1);
        int[] ramp = {0xFFFFFF, look.tint(), look.coreRamp()[look.coreRamp().length - 1]};
        for (int i = 0; i < n; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, d = r * (0.2 + 0.9 * ctx.geo.nextDouble());
            Vec3 at = floor.add(Math.cos(a) * d, 0.2, Math.sin(a) * d);
            VfxParticle s = ctx.particle(at, VfxTextures.SPARK_STREAK, ramp, true, massive ? 0.34f : 0.26f, ctx.life(22));
            FxContext.velocity(s, new Vec3(Math.cos(a) * 0.04, h * (0.025 + 0.02 * ctx.geo.nextDouble()), Math.sin(a) * 0.04));
            s.drag = 0.95;
            s.gravity = 0.004;
            ctx.add(s, false);
        }
        int dust = ctx.count(5, 1);
        for (int i = 0; i < dust && look.after() != null; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2;
            Vec3 at = floor.add(Math.cos(a) * r, 0.2, Math.sin(a) * r);
            VfxParticle puff = ctx.particle(at, look.after(), look.afterRamp(), false, 0.6f, ctx.life(24));
            puff.alpha = 0.5f;
            puff.sizeCurve = VfxParticle.SizeCurve.GROW;
            puff.growTo = 2.4f;
            puff.emissive = false;
            FxContext.velocity(puff, new Vec3(Math.cos(a) * 0.1, 0.04, Math.sin(a) * 0.1));
            puff.drag = 0.9;
            ctx.add(puff, false);
        }
    }

    /** Targets thrown up by the column (Uplift, clockwise) leave a short trail, for a few ticks after it fires. */
    private static void trails(FxPillar p, Vec3 floor, int tint, boolean massive) {
        int ticks = massive ? TRAIL_TICKS * 2 : TRAIL_TICKS;
        if (p.lift() <= 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double r = p.radius() + 0.5;
        AABB box = new AABB(floor.x - r, floor.y - 1, floor.z - r, floor.x + r, floor.y + p.height(), floor.z + r);
        List<LivingEntity> hit = mc.level.getEntitiesOfClass(LivingEntity.class, box);
        List<LivingEntity> picked = new ArrayList<>(hit.subList(0, Math.min(TRAILS, hit.size())));
        if (picked.isEmpty()) return;
        Vec3[] prev = new Vec3[picked.size()];
        for (int i = 0; i < prev.length; i++) prev[i] = picked.get(i).position().add(0, picked.get(i).getBbHeight() * 0.4, 0);
        VfxRenderer.add(VfxEmitter.of(age -> {
            for (int i = 0; i < prev.length; i++) {
                LivingEntity e = picked.get(i);
                if (!e.isAlive()) continue;
                Vec3 now = e.position().add(0, e.getBbHeight() * 0.4, 0);
                if (now.distanceToSqr(prev[i]) > 0.01) {
                    VfxRibbon t = new VfxRibbon(List.of(prev[i], now), Math.max(0.3f, e.getBbWidth() * 0.7f), massive ? 18 : 7);
                    t.ramp = new int[]{0xFFFFFF, tint};
                    t.alpha = 0.7f;
                    t.fadeTicks = massive ? 14 : 6;
                    VfxRenderer.add(t);
                }
                prev[i] = now;
            }
            return age + 1 < ticks;
        }));
    }
}
