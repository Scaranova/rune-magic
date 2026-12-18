package com.runemagic.client.vfx;

import com.runemagic.client.post.ScreenFx;
import com.runemagic.vfx.BlastForce;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The explosion of a spell built on Power or on a burst ({@link BlastForce}), on top of what its shape and element draw:
 * spikes of light, a ball of the element's matter, thrown debris, smaller blasts round it, a rising cloud, a glowing
 * crater. Decoration, not a tell: the spikes and the ring of a burst end at its real radius, while those of a bolt, a column
 * or a set piece are wider than what they hit (the gear circles show the reach). The screen's share is
 * {@link ScreenFx#blast}.
 */
public final class BlastFx {

    /** Own particles of one blast by size: small, medium, massive, set piece. */
    private static final int[] BUDGET = {70, 160, 320, 480};
    /** A caster's blasts closer together than this (a barrage, a split) are one, unless the later is clearly bigger. */
    private static final int GAP = 8;
    private static final double BIGGER = 1.4;
    private static final Map<Integer, Last> last = new HashMap<>();

    /** A caster's last blast: when, and how big it looked. */
    private record Last(long tick, double size) {
    }


    /** Dev only (client/VfxShoot): blasts shown so far, and the force of the last. */
    public static int debugBlasts;
    public static float debugForce;

    /** An element's matter: the fireball's sprite, its colours, what flies out, and the cloud. */
    private record Matter(VfxSprite ball, int[] ramp, boolean light, VfxSprite chunk, int[] chunkRamp, int[] cloud, VfxSprite mark) {
        boolean stone() {
            return chunk == VfxTextures.ROCK_SLAB;
        }
    }

    private BlastFx() {
    }

    /**
     * @param shape  "sphere", "pillar", "well", "point", ...
     * @param radius the hit's real radius
     * @param weaker 1, or less for a second beat
     */
    public static void play(String element, String shape, int rgb, Vec3 at, double radius, float weaker, FxSource source) {
        float force = BlastForce.ofHit(source.force(), element, shape) * weaker;
        var level = Minecraft.getInstance().level;
        if (force < BlastForce.THRESHOLD * weaker || force <= 0 || level == null) return;
        long now = level.getGameTime();
        Last before = last.get(source.caster());
        double size = force * Math.max(1, radius);
        if (before != null && now >= before.tick && now - before.tick < GAP && size < before.size * BIGGER) return;
        if (last.size() > 64) last.clear();
        last.put(source.caster(), new Last(now, size));
        debugBlasts++;
        debugForce = force;
        ScreenFx.blast(element, rgb, at, force, source);
        double beauty = FxClient.beauty(source.caster(), at);
        if (beauty <= 0) return;
        int tier = Math.max(0, Math.min(3, source.tier()));
        FxContext ctx = new FxContext(at.hashCode() ^ source.caster() * 31, Math.min(2, tier), beauty, FxClient.smoke(), (int) (BUDGET[tier] * (0.5 + 0.5 * force)));
        ctx.pools = new FxPools(tier);
        world(ctx, matter(element), rgb, at, Math.max(1.4, Math.min(8, radius)), force, tier);
    }

    private static Matter matter(String element) {
        return switch (element) {
            case "fire" -> new Matter(VfxTextures.FIRE_CORE, FxLook.FIRE, true, VfxTextures.EMBER, FxLook.EMBER, FxLook.SMOKE, VfxTextures.SCORCH);
            case "frost" -> new Matter(VfxTextures.STEAM_PUFF, FxLook.FROST, false, VfxTextures.ICE_SHARD, FxLook.FROST, FxLook.STEAM, VfxTextures.FROST_FERN);
            case "storm" -> new Matter(VfxTextures.PLASMA_BALL, FxLook.STORM, true, VfxTextures.SPARK_STREAK, FxLook.STORM, new int[]{0x6A6A88, 0x3A3A50}, VfxTextures.LICHTENBERG);
            case "earth" -> new Matter(VfxTextures.SMOKE_PUFF, FxLook.DUST, false, VfxTextures.ROCK_SLAB, new int[]{0xFFFFFF, 0xC8B8A0}, FxLook.DUST, VfxTextures.CRACK_WEB);
            case "void" -> new Matter(VfxTextures.VOID_SWIRL, new int[]{0xD4B5FF, 0x7B3FD1, 0x2A0F4F}, true, VfxTextures.VOID_SHARD, FxLook.VOID, new int[]{0x3A2058, 0x160A28}, VfxTextures.VOID_STAIN);
            default -> new Matter(VfxTextures.EMBER, FxLook.NEUTRAL, true, VfxTextures.EMBER, FxLook.NEUTRAL, FxLook.SMOKE, VfxTextures.CRACK_WEB);
        };
    }

    private static Vec3 ball(FxContext ctx, double up) {
        double a = ctx.geo.nextDouble() * Math.PI * 2, y = ctx.geo.nextDouble() * (1 + up) - up, r = Math.sqrt(Math.max(0, 1 - y * y));
        return new Vec3(Math.cos(a) * r, y, Math.sin(a) * r);
    }

    private static void world(FxContext ctx, Matter m, int rgb, Vec3 at, double r, float force, int tier) {
        Vec3 found = FxContext.ground(at, 4);
        Vec3 g = found != null && at.y - found.y < 3 ? found : null;
        double k = 0.6 + 0.4 * force;

        // a blast round the viewer's own head goes off round them, low and at arm's length: they still have to see
        boolean inside = Minecraft.getInstance().options.getCameraType().isFirstPerson() && FxClient.cameraDistance(at) < Math.min(3, r * 0.7);

        // the first instant: a white heart and spikes of light to the edge
        if (!inside && !m.stone()) {
            if (FxClient.flashesOn()) ctx.flash(at, (float) Math.min(4.9, r * 1.1 * k), 0xFFFFFF, 0.85f, 4);
            ctx.flash(at, (float) (r * 1.6 * k), rgb, 0.6f, 9);
        }
        int spikes = 7 + (int) (7 * force);
        for (int i = 0; i < spikes; i++) {
            Vec3 d = ball(ctx, 0.15);
            double len = r * (0.65 + 0.35 * ctx.geo.nextDouble()) * k;
            VfxRibbon s = new VfxRibbon(List.of(at.add(d.scale(r * (inside ? 0.4 : 0.12))), at.add(d.scale(len * 0.5)), at.add(d.scale(len))), (float) (0.10 + 0.05 * r), 7);
            s.ramp = m.stone() ? FxLook.DUST : new int[]{0xFFFFFF, rgb};
            s.additive = !m.stone();
            s.alpha = m.stone() ? 0.55f : 0.85f;
            s.growTicks = 2;
            s.fadeTicks = 4;
            s.widthAt = t -> 1 - t;
            s.headAlpha = 0.2f;
            ctx.add(s, false);
        }
        ctx.ring(at, HitFx.toCamera(at), (float) (r * 0.9), false, m.stone() ? rgb : 0xFFFFFF, !m.stone(), 6, 0.8f);

        // the ball of matter: fast out, then it hangs and cools
        int n = ctx.count(16 + (int) (10 * force), 1);
        for (int i = 0; i < n; i++) {
            Vec3 d = ball(ctx, 0.2);
            if (inside) d = new Vec3(d.x, 0, d.z).normalize();
            VfxParticle p = ctx.particle(at.add(d.scale(r * (inside ? 0.6 : 0.15))).add(0, inside ? -0.9 : 0, 0), m.ball, m.ramp, m.light, (float) (0.28 + 0.16 * r * k), 12 + ctx.geo.nextInt(8));
            FxContext.velocity(p, d.scale(r * (inside ? 0.07 : 0.15) * (0.5 + 0.5 * ctx.geo.nextDouble())));
            p.drag = 0.8;
            p.gravity = 0.006;
            p.turbulence = 0.008;
            p.roll = (float) (ctx.geo.nextDouble() * Math.PI * 2);
            if (!m.light) p.alpha = 0.7f;
            if (!ctx.add(p, false)) break;
        }

        // debris on long arcs, bouncing where it lands
        int chunks = ctx.count(10 + (int) (12 * force), 1);
        for (int i = 0; i < chunks; i++) {
            Vec3 d = ball(ctx, 0);
            VfxParticle p = ctx.particle(at, m.chunk, m.chunkRamp, m.light, 0.1f + 0.05f * tier + 0.08f * (float) ctx.geo.nextDouble(), 26 + ctx.geo.nextInt(18));
            double v = (0.16 + 0.05 * r) * (0.6 + 0.6 * ctx.geo.nextDouble());
            FxContext.velocity(p, new Vec3(d.x * v, 0.2 + 0.3 * ctx.geo.nextDouble() * k, d.z * v));
            p.gravity = -0.032;
            p.drag = 0.97;
            p.rollSpeed = (float) (ctx.geo.nextDouble() - 0.5) * 0.7f;
            if (m.chunk.frames() > 1 && !m.light) p.frame = ctx.geo.nextInt(m.chunk.frames());
            if (m.light) p.stretch = 0.5f;
            if (g != null) p.bounce(g.y + 0.05, 0.4);
            if (!ctx.add(p, false)) break;
        }

        // smaller blasts set off round the first
        int pops = force >= BlastForce.HEAVY ? 2 + tier : force >= 0.55f ? 1 + tier / 2 : 0;
        for (int i = 0; i < pops; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, far = r * (inside ? 0.8 : 0.4 + 0.35 * ctx.geo.nextDouble());
            Vec3 to = at.add(Math.cos(a) * far, 0.2 + 0.5 * ctx.geo.nextDouble(), Math.sin(a) * far);
            int delay = 4 + 3 * i;
            VfxEmitter.later(delay, () -> pop(ctx, m, rgb, to, r * 0.4));
        }

        if (g != null) crater(ctx, m, rgb, g, r, force);
        // the cloud climbs out of it
        if (!inside && ctx.afterLayers) VfxEmitter.later(4, () -> cloud(ctx, m, g != null ? g : at, r, k));

        FxSound.play("minecraft:entity.generic.explode", at, 1.2f + 0.8f * tier * force, 0.75f - 0.2f * force);
        if (force >= BlastForce.HEAVY) FxSound.play("minecraft:item.mace.smash_ground_heavy", at, 1f + 0.5f * tier, 0.55f);
    }

    private static void pop(FxContext ctx, Matter m, int rgb, Vec3 at, double r) {
        if (!m.stone()) ctx.flash(at, (float) Math.min(2.5, r * 1.6), rgb, 0.7f, 5);
        for (int i = 0; i < 6; i++) {
            Vec3 d = ball(ctx, 0.3);
            VfxParticle p = ctx.particle(at, m.ball, m.ramp, m.light, (float) (0.18 + 0.2 * r), 10);
            FxContext.velocity(p, d.scale(r * 0.16));
            p.drag = 0.8;
            if (!m.light) p.alpha = 0.7f;
            if (!ctx.add(p, false)) return;
        }
        FxSound.play("minecraft:entity.firework_rocket.large_blast", at, 1, 0.6f);
    }

    private static void crater(FxContext ctx, Matter m, int rgb, Vec3 g, double r, float force) {
        ctx.ring(g.add(0, 0.07, 0), null, (float) r, false, rgb, !m.stone(), 9, 0.9f);
        VfxDecal mark = VfxDecal.flat(g.add(0, 0.03, 0), (float) (r * 0.75), m.mark, 0xFFFFFF);
        mark.alpha = 0.6f;
        mark.popTicks = 3;
        mark.holdTicks = 50;
        mark.fadeTicks = 40;
        ctx.add(mark, false);
        if (!m.stone()) {
            // still hot in the cracks
            VfxDecal glow = VfxDecal.flat(g.add(0, 0.05, 0), (float) (r * 0.7), VfxTextures.CRACK_WEB, rgb);
            glow.additive = true;
            glow.alpha = 0.5f + 0.4f * force;
            glow.popTicks = 3;
            glow.holdTicks = 24;
            glow.fadeTicks = 36;
            ctx.add(glow, false);
        }
        // dust driven out low along the ground, as far as the ring
        int n = ctx.afterLayers ? ctx.count(12, 1) : 0;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + ctx.geo.nextDouble() * 0.5) / n;
            VfxParticle p = ctx.particle(g.add(Math.cos(a) * r * 0.2, 0.25, Math.sin(a) * r * 0.2), VfxTextures.SMOKE_PUFF, m.cloud, false, (float) (0.25 + 0.06 * r), 20);
            FxContext.velocity(p, new Vec3(Math.cos(a), 0.06, Math.sin(a)).scale(r * 0.14));
            p.drag = 0.83;
            p.alpha = 0.5f;
            p.emissive = false;
            p.sizeCurve = VfxParticle.SizeCurve.GROW;
            p.growTo = 1.8f;
            if (!ctx.add(p, false)) return;
        }
    }

    /** A stem, then a cap that rolls outward at the top. */
    private static void cloud(FxContext ctx, Matter m, Vec3 from, double r, double k) {
        double height = r * 0.9 * k;
        int n = ctx.count(14, 1);
        for (int i = 0; i < n; i++) {
            boolean cap = i % 5 < 3;
            double a = ctx.geo.nextDouble() * Math.PI * 2;
            VfxParticle p = ctx.particle(from.add(Math.cos(a) * r * 0.1, 0.4, Math.sin(a) * r * 0.1), cap ? VfxTextures.SMOKE_CAP : VfxTextures.SMOKE_PUFF,
                    m.cloud, false, (float) (cap ? 0.3 + 0.11 * r : 0.22 + 0.07 * r), 34 + ctx.geo.nextInt(14));
            // with this drag a puff climbs about ten times its first speed
            double up = height * (cap ? 1 : ctx.geo.nextDouble()) * 0.1, out = cap ? r * 0.035 : 0.005;
            FxContext.velocity(p, new Vec3(Math.cos(a) * out, up, Math.sin(a) * out));
            p.drag = 0.91;
            p.alpha = 0.55f;
            p.emissive = false;
            p.sizeCurve = VfxParticle.SizeCurve.GROW;
            p.growTo = 1.9f;
            p.rollSpeed = (float) (ctx.geo.nextDouble() - 0.5) * 0.05f;
            if (!ctx.add(p, false)) return;
        }
    }
}
