package com.runemagic.client.vfx;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.Random;

/**
 * Everything one effect's visuals share: its seeded randomness, scale, particle budget and the quality factors, plus
 * the helpers that spawn particles, rings and glows in the house style (soft stylised: pixel sprites, additive glow
 * under them, smooth ramps).
 */
public final class FxContext {

    /** Geometry randomness: identical on every client (directions, reach, lives). */
    public final Random geo;
    /** Decoration randomness (halos, rolls), separate so decoration never shifts the geometry. */
    public final Random deco;
    public final int seed;
    public final int scale;
    /** Beauty multiplier: quality x distance x others' spells x vanilla particle setting. 0 = tells only. */
    public final double beauty;
    /** After-layers (smoke, steam, dust) allowed. */
    public final boolean afterLayers;
    /** Particles left for this effect. */
    public int budget;
    /** Ribbons, decals and meshes left; share one object between the effects of a cast. */
    public FxPools pools;

    public FxContext(int seed, int scale, double beauty, boolean afterLayers, int budget) {
        this.seed = seed;
        this.geo = new Random(seed);
        this.deco = new Random(seed ^ 0x5bd1e995L);
        this.scale = Math.max(0, Math.min(2, scale));
        this.beauty = beauty;
        this.afterLayers = afterLayers;
        this.pools = new FxPools(this.scale);
        // beauty 0 (minimal quality, others' spells off, too far): tells only
        this.budget = beauty <= 0 ? 0 : Math.min(budget, VfxRenderer.room());
    }

    /** How many of {@code base} particles to spawn at this scale and stack, within the budget. */
    public int count(double base, int stack) {
        return (int) Math.max(0, Math.round(base * FxMath.MULTIPLIER[scale] * FxMath.stackCount(stack) * beauty));
    }

    public double jitter(double v) {
        return v * (0.8 + 0.4 * geo.nextDouble());
    }

    public int life(double ticks) {
        return Math.max(1, (int) Math.round(jitter(ticks)));
    }

    /** Spawns {@code p} if the budget allows; tells pass {@code tell = true} and ignore the budget. */
    public boolean add(VfxParticle p, boolean tell) {
        p.tell = tell;
        if (!tell) {
            if (budget <= 0) return false;
            budget--;
        }
        return VfxRenderer.add(p);
    }

    public VfxParticle particle(Vec3 at, VfxSprite sprite, int[] ramp, boolean additive, float size, int life) {
        VfxParticle p = new VfxParticle(at.x, at.y, at.z, life);
        p.sprite = sprite;
        p.ramp = ramp;
        p.additive = additive;
        p.size = size;
        p.seed = geo.nextInt();
        return p;
    }

    public static void velocity(VfxParticle p, Vec3 v) {
        p.vx = v.x;
        p.vy = v.y;
        p.vz = v.z;
    }

    /** The core layer of a look, with its additive halo every few sprites (the C style's soft light). */
    public VfxParticle core(FxLook look, Vec3 at, Vec3 vel, int life, float size, int index) {
        VfxParticle p = particle(at, look.core(), look.coreRamp(), look.coreAdd(), size, life);
        velocity(p, vel);
        p.flicker = look.coreAdd();
        p.emissive = !look.dark() && look.coreAdd();
        if (look.dark()) p.alpha = 0.85f;
        if (add(p, false) && look.halo() >= 0 && index % 3 == 0) halo(p, look.dark() ? 1.6f : 2.6f, look.dark() ? 0.35f : 0.22f, look.halo());
        return p;
    }

    public VfxParticle spark(FxLook look, Vec3 at, Vec3 vel, int life, float size) {
        VfxParticle p = particle(at, look.spark(), look.sparkRamp(), look.coreAdd() || look.dark(), size, life);
        velocity(p, vel);
        p.gravity = look.sparkGravity();
        p.drag = 0.93;
        p.frame = look.spark().frames() > 1 && look.spark() == VfxTextures.PEBBLE ? geo.nextInt(4) : -1;
        p.emissive = p.additive;
        p.roll = (float) (deco.nextDouble() * Math.PI * 2);
        p.rollSpeed = (float) ((deco.nextDouble() - 0.5) * 0.3);
        add(p, false);
        return p;
    }

    /** After-layer puff (smoke, steam, dust): grows, drifts up, not lit. Skipped at reduced quality. */
    public void after(FxLook look, Vec3 at, int life, float size) {
        if (!afterLayers || look.after() == null) return;
        VfxParticle p = particle(at, look.after(), look.afterRamp(), false, size, life);
        p.vx = (geo.nextDouble() - 0.5) * 0.03;
        p.vy = 0.02 + 0.01 * geo.nextDouble();
        p.vz = (geo.nextDouble() - 0.5) * 0.03;
        p.drag = 0.96;
        p.gravity = 0.002;
        p.emissive = false;
        p.alpha = 0.6f;
        p.sizeCurve = VfxParticle.SizeCurve.GROW;
        p.roll = (float) (deco.nextDouble() * Math.PI * 2);
        p.rollSpeed = (float) ((deco.nextDouble() - 0.5) * 0.03);
        add(p, false);
    }

    /** A soft additive glow riding along with a sprite. */
    public void halo(VfxParticle of, float sizeMul, float alpha, int rgb) {
        VfxParticle h = new VfxParticle(of.x, of.y, of.z, of.life);
        h.vx = of.vx;
        h.vy = of.vy;
        h.vz = of.vz;
        h.drag = of.drag;
        h.gravity = of.gravity;
        h.mover = of.mover == null ? null : q -> {
            q.x = of.x;
            q.y = of.y;
            q.z = of.z;
            q.vx = q.vy = q.vz = 0;
        };
        h.sprite = VfxTextures.SOFT_DOT;
        h.size = of.size * sizeMul;
        h.ramp = new int[]{rgb};
        h.additive = true;
        h.alpha = alpha;
        h.flicker = true;
        h.seed = of.seed + 1;
        add(h, false);
    }

    /** A flash of light: a big soft dot for a few ticks (emissive light without light blocks, section 10). */
    public void flash(Vec3 at, float size, int rgb, float alpha, int life) {
        // a big one lights much of the screen: the flashing options hold for it too
        if (size >= 5 && !com.runemagic.client.ClientConfig.FLASHES.get()) return;
        if (size >= 8 && com.runemagic.client.ClientConfig.REDUCE_FLASHING.get()) alpha *= 0.5f;
        VfxParticle p = particle(at, VfxTextures.SOFT_DOT, new int[]{rgb}, true, size, life);
        p.flash = true;
        p.alpha = alpha;
        p.alphaCurve = VfxParticle.AlphaCurve.FADE;
        add(p, true);
    }

    /** Adds a ribbon if the cast's segment pool allows; a tell always. */
    public boolean add(VfxRibbon r, boolean tell) {
        r.tell = tell;
        if (!tell && (beauty <= 0 || !pools.takeRibbon(Math.max(1, Math.max(r.maxSegments, r.points.size() - 1))))) return false;
        VfxRenderer.add(r);
        return true;
    }

    /** Adds a decal if the cast's quad pool allows; a tell always. */
    public boolean add(VfxDecal d, boolean tell) {
        d.tell = tell;
        if (!tell) {
            if (beauty <= 0) return false;
            if (d.sprite == VfxTextures.CRACK_WEB) {
                int limit = pools.chipStrips(Math.min(d.traceLimit, scale == 0 ? 9 : 18));
                if (limit == 0) return false;
                d.trace = new GroundTrace(GroundTrace.Kind.CHIP, limit, surface(d.centre.y));
                d.trace.fracture(seed, new GroundTrace.Point(d.centre.x, d.centre.z), d.halfSize);
                // Small cracks cool into the surface, even where several impacts overlap.
                d.rgb = d.additive ? SculptGeom.mix(0x281914, d.rgb, 0.7) : 0x392920;
                d.additive = false;
            }
            if (d.quads() == 0 || !pools.takeDecal(d.quads())) return false;
        }
        VfxRenderer.add(d);
        return true;
    }

    static TileMath.Height surface(double y) {
        return (x, z) -> {
            Vec3 g = ground(new Vec3(x, y + 0.9, z), 4);
            return g == null ? Double.NaN : g.y;
        };
    }

    /** The old ground ribbons pay for both the cut and its inlay, now batched in a single decal. */
    boolean trace(GroundTrace trace, Vec3 at, float radius, int rgb, int accent, int grow, int life, int fade) {
        if (beauty <= 0 || trace.strips.isEmpty()) return false;
        VfxDecal d = VfxDecal.flat(at, radius, VfxTextures.WHITE, rgb);
        d.trace = trace;
        d.traceAccent = accent;
        d.spectacle = trace.kind == GroundTrace.Kind.FRACTURE;
        d.popTicks = grow;
        d.holdTicks = life - grow - fade;
        d.fadeTicks = fade;
        if (trace.kind == GroundTrace.Kind.FURROW) {
            if (!pools.takeFurrow(d.quads())) return false;
        }
        // a FRACTURE is drawn once per massive cast and bounded by its own limit: the set piece cannot starve it
        VfxRenderer.add(d);
        return true;
    }

    /** Adds a solid shape, unless effects are off. */
    public boolean add(VfxSculpt s) {
        if (beauty <= 0) return false;
        VfxRenderer.add(s);
        return true;
    }

    /** Adds a mesh if the cast's quad pool allows; a tell always. */
    public boolean add(VfxMesh m, boolean tell) {
        m.tell = tell;
        if (!tell && (beauty <= 0 || !pools.takeMesh(m.quads()))) return false;
        VfxRenderer.add(m);
        return true;
    }

    /** The ground height under a point (within {@code depth} blocks), or null over the void. */
    public static Vec3 ground(Vec3 at, double depth) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        BlockHitResult hit = level.clip(new ClipContext(at.add(0, 0.5, 0), at.add(0, -depth, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().add(0, 0.03, 0) : null;
    }

    /** An additive glow decal on the ground under {@code at}: the spell's light on the floor. */
    public void groundGlow(Vec3 at, float radius, int rgb, float alpha, int hold, boolean dark) {
        if (rgb < 0 || beauty <= 0) return;
        Vec3 g = ground(at, 6);
        if (g == null) return;
        VfxDecal d = VfxDecal.flat(g, radius, VfxTextures.GROUND_GLOW, rgb);
        // never a dark blot on the ground: a dark element only tints it faintly
        d.additive = true;
        d.alpha = dark ? alpha * 0.7f : alpha;
        d.popTicks = 2;
        d.holdTicks = hold;
        d.fadeTicks = 10;
        d.curve = VfxDecal.Curve.BURST;
        d.scaleFrom = 0.4f;
        VfxRenderer.add(d);
    }

    /**
     * A shockwave ring: flat on the ground (or facing {@code normal}), growing from 0 to {@code radius} (CW, burst,
     * over {@code ticks}) or collapsing from {@code radius} to 0 (CCW, collapse). A tell: never dropped.
     */
    public void ring(Vec3 centre, Vec3 normal, float radius, boolean collapse, int rgb, boolean additive, int ticks, float alpha) {
        Vec3 n = normal == null ? new Vec3(0, 1, 0) : normal.normalize();
        Vec3 u = n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 v = n.cross(u).normalize();
        VfxDecal d = new VfxDecal(centre, u, v, Math.max(0.05f, radius), VfxTextures.SHOCKWAVE_RING, rgb);
        d.additive = additive;
        d.alpha = alpha;
        d.curve = collapse ? VfxDecal.Curve.COLLAPSE : VfxDecal.Curve.BURST;
        d.scaleFrom = 0;
        d.popTicks = ticks;
        d.holdTicks = 0;
        d.fadeTicks = 4;
        d.fadeWithGrowth = true;
        d.tell = true;
        VfxRenderer.add(d);
    }

    /** A jagged electric arc from a to b (two ribbons: white core and glow), re-struck once at tick 2. */
    public void arc(Vec3 a, Vec3 b, double rpm, int[] glowRamp, float thickness, int life) {
        int segs = 6 + geo.nextInt(7);
        double jitter = FxMath.arcJitter(rpm);
        long sub = geo.nextLong();
        VfxRibbon core = new VfxRibbon(FxGeom.arc(a, b, segs, jitter, new Random(sub)), 0.06f * thickness, life);
        core.ramp = new int[]{0xFFFFFF, glowRamp[Math.min(1, glowRamp.length - 1)]};
        core.flicker = true;
        core.fadeTicks = 2;
        VfxRibbon glow = new VfxRibbon(core.points, 0.2f * thickness, life);
        glow.ramp = new int[]{glowRamp[Math.min(2, glowRamp.length - 1)]};
        glow.alpha = 0.32f;
        glow.fadeTicks = 2;
        core.onTick = r -> {
            if (r.age == 2) {
                r.points = FxGeom.arc(a, b, segs, jitter, new Random(sub + 1));
                glow.points = r.points;
            }
        };
        VfxRenderer.add(glow);
        VfxRenderer.add(core);
        // Attach each fork to a vertex, not a position saved before the second strike.
        int forks = 1 + geo.nextInt(2);
        double length = a.distanceTo(b);
        for (int i = 0; i < forks && length > 1.5; i++) {
            int joint = i == 0 ? segs / 3 : 2 * segs / 3;
            Vec3 dir = b.subtract(a).normalize();
            Vec3 side = new Vec3(geo.nextDouble() - 0.5, geo.nextDouble() - 0.5, geo.nextDouble() - 0.5).normalize();
            Vec3 reach = dir.add(side).normalize().scale(length * (i == 0 ? 0.28 : 0.16));
            long forkSeed = sub + 7 + i;
            VfxRibbon fork = new VfxRibbon(FxGeom.fork(core.points, joint, reach, jitter, forkSeed),
                    0.045f * thickness, Math.max(2, life - 1));
            fork.ramp = new int[]{glowRamp[Math.min(1, glowRamp.length - 1)], glow.ramp[0]};
            fork.taper(1, 0.08f);
            fork.alpha = 0.8f;
            fork.headAlpha = 0.45f;
            fork.fadeTicks = 2;
            fork.onTick = r -> {
                if (r.age == 2) r.points = FxGeom.fork(core.points, joint, reach, jitter, forkSeed + 1);
            };
            VfxRenderer.add(fork);
        }
    }
}
