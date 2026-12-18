package com.runemagic.client.vfx;

import com.runemagic.vfx.FxEffect;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Shape geometry (docs/VFX.md section 6). The shape decides where and when; the element looks decide what is
 * drawn there. Every length comes from the server's stats.
 */
final class ShapeFx {

    private ShapeFx() {
    }

    /**
     * An element riding on the effect, with its share of the budget. The element with the most runes draws the core
     * layer; the others draw sparks only, so colours never blend into mud (section 7).
     */
    record Layer(FxLook look, FxEffect.Element element, double share, boolean primary) {
        int stack() {
            return element == null ? 1 : Math.max(1, element.count());
        }

        boolean cw() {
            return element == null || element.cw();
        }
    }

    static List<Layer> layers(FxEffect effect) {
        List<Layer> out = new ArrayList<>();
        if (effect.elements().isEmpty()) {
            out.add(new Layer(FxLook.of("none", true), null, 1, true));
            return out;
        }
        int total = 0, best = 0;
        for (int i = 0; i < effect.elements().size(); i++) {
            total += Math.max(1, effect.elements().get(i).count());
            if (effect.elements().get(i).count() > effect.elements().get(best).count()) best = i;
        }
        for (int i = 0; i < effect.elements().size(); i++) {
            FxEffect.Element el = effect.elements().get(i);
            out.add(new Layer(FxLook.of(el.id(), el.cw()), el, Math.max(1, el.count()) / (double) total, i == best));
        }
        return out;
    }

    static Layer primary(List<Layer> layers) {
        for (Layer l : layers) if (l.primary()) return l;
        return layers.get(0);
    }

    /** Orthonormal frame around an aim. */
    record Frame(Vec3 look, Vec3 right, Vec3 up) {
        static Frame of(Vec3 look) {
            look = look.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : look.normalize();
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
            return new Frame(look, right, right.cross(look).normalize());
        }

        Vec3 off(double theta, double phi) {
            return FxGeom.off(look, right, up, theta, phi);
        }
    }

    // ---- Cone ----

    /**
     * Apex at the wand, full angle {@code angle_degrees}, length {@code range}. A seeded fan that exactly fills the
     * cone and reaches the range in 8 ticks (CW), or converges from the rim into the wand (CCW); after-layer 6 ticks
     * later; a faint arc on the ground at the edge.
     */
    static final class Cone extends VfxEmitter {
        private static final int EMIT = 9;
        private final FxContext ctx;
        private final List<Layer> layers;
        private final Vec3 tip;
        private final Frame f;
        private final double range, half;
        private final int[][] counts; // per layer: core, spark, after
        private final int[][] done;

        Cone(FxContext ctx, List<Layer> layers, Vec3 tip, Vec3 dir, double range, double angleDeg) {
            this.ctx = ctx;
            this.layers = layers;
            this.tip = tip;
            this.f = Frame.of(dir);
            this.range = Math.max(0.5, range);
            this.half = Math.toRadians(Math.max(1, Math.min(180, angleDeg)) / 2);
            counts = new int[layers.size()][];
            done = new int[layers.size()][3];
            int perLayer = ctx.budget;
            for (int i = 0; i < layers.size(); i++) {
                Layer l = layers.get(i);
                int core = l.primary() ? ctx.count(16, l.stack()) : 0;
                int spark = ctx.count(l.primary() ? 10 : 14, l.stack());
                int after = l.primary() ? ctx.count(12, l.stack()) : 0;
                counts[i] = FxMath.fit((int) (perLayer * l.share()), 1, core, spark, after);
            }
            Layer p = primary(layers);
            if (ctx.scale >= 1) ctx.groundGlow(tip.add(f.look.scale(this.range * 0.45)), (float) Math.min(4, this.range * 0.4),
                    p.look().glow(), p.look().glowAlpha(), 8, p.look().dark());
            edgeArc(p.look());
        }

        private void edgeArc(FxLook look) {
            List<Vec3> pts = new ArrayList<>();
            for (int i = 0; i <= 12; i++) {
                double phi = -half + 2 * half * i / 12.0;
                Vec3 flat = new Vec3(f.look.x, 0, f.look.z);
                if (flat.lengthSqr() < 1e-6) return;
                Vec3 d = flat.normalize().yRot((float) phi);
                Vec3 at = tip.add(d.scale(range));
                Vec3 g = FxContext.ground(at, 4);
                if (g == null) return;
                pts.add(g.add(0, 0.05, 0));
            }
            VfxRibbon r = new VfxRibbon(pts, 0.08f, 16);
            r.ramp = new int[]{look.tint()};
            r.alpha = 0.35f;
            r.additive = !look.dark();
            r.growTicks = 8;
            r.fadeTicks = 6;
            VfxRenderer.add(r);
        }

        @Override
        protected boolean step(int age) {
            for (int i = 0; i < layers.size(); i++) {
                Layer l = layers.get(i);
                if (age < EMIT) {
                    int coreTarget = counts[i][0] * (age + 1) / EMIT, sparkTarget = counts[i][1] * (age + 1) / EMIT;
                    while (done[i][0] < coreTarget) core(l, done[i][0]++);
                    while (done[i][1] < sparkTarget) {
                        spark(l);
                        done[i][1]++;
                    }
                }
                if (age >= 6 && age < 6 + EMIT) {
                    int afterTarget = counts[i][2] * (age - 5) / EMIT;
                    while (done[i][2] < afterTarget) {
                        Vec3 d = f.off(FxMath.fanTheta(half, ctx.geo), ctx.geo.nextDouble() * Math.PI * 2);
                        ctx.after(l.look(), tip.add(d.scale(range * (0.45 + 0.5 * ctx.geo.nextDouble()))),
                                ctx.life(FxMath.LINGER[ctx.scale] + 14), 0.32f * (float) FxMath.stackSize(l.stack()));
                        done[i][2]++;
                    }
                }
            }
            return age < 6 + EMIT;
        }

        private void core(Layer l, int index) {
            Vec3 d = f.off(FxMath.fanTheta(half, ctx.geo), ctx.geo.nextDouble() * Math.PI * 2);
            double reach = range * (0.55 + 0.45 * ctx.geo.nextDouble());
            double speed = FxMath.coneSpeed(reach);
            float size = (float) (0.26 * (0.8 + 0.4 * ctx.geo.nextDouble()) * FxMath.stackSize(l.stack()));
            int life = ctx.life(11);
            VfxParticle p;
            if (l.look().inward()) {
                // CCW reads inward: from the rim back into the wand
                p = ctx.core(l.look(), tip.add(d.scale(reach)), d.scale(-speed), life, size, index);
            } else {
                p = ctx.core(l.look(), tip.add(d.scale(0.15 + 0.1 * ctx.geo.nextDouble())), d.scale(speed), life, size, index);
                p.gravity = l.look().core() == VfxTextures.FLAME_LICK ? 0.008 : 0;
            }
            p.drag = FxMath.CONE_DRAG;
        }

        private void spark(Layer l) {
            Vec3 d = f.off(FxMath.fanTheta(half * 1.15, ctx.geo), ctx.geo.nextDouble() * Math.PI * 2);
            double reach = range * (0.4 + 0.6 * ctx.geo.nextDouble());
            float size = (float) (0.08 * FxMath.stackSize(l.stack()));
            if (l.look().inward()) {
                VfxParticle p = ctx.spark(l.look(), tip.add(d.scale(reach)), d.scale(-reach / 7.0), 10, size);
                p.gravity = 0;
            } else {
                ctx.spark(l.look(), tip.add(d.scale(0.2)), d.scale(reach / 7.0).add(0, 0.06, 0), ctx.life(30), size);
            }
        }
    }

    // ---- Sphere ----

    /**
     * Centre and {@code radius}: a shockwave ring (CW grows 0 to r, ease-out-cubic over 6 ticks; CCW collapses r to
     * 0, ease-in-quad over 8) and a shell of particles on the radius, constant density per square metre.
     */
    static final class Sphere extends VfxEmitter {
        private final FxContext ctx;
        private final List<Layer> layers;
        private final Vec3 centre;
        private final double radius;
        private final int ticks;
        private final int[][] counts;
        private final int[][] done;

        Sphere(FxContext ctx, List<Layer> layers, Vec3 centre, double radius) {
            this.ctx = ctx;
            this.layers = layers;
            this.centre = centre;
            this.radius = Math.max(0.3, radius);
            Layer p = primary(layers);
            boolean inward = p.look().inward();
            this.ticks = inward ? 8 : 6;
            Vec3 g = FxContext.ground(centre, this.radius + 1);
            Vec3 ringAt = g != null && centre.y - g.y < this.radius ? new Vec3(centre.x, g.y + 0.05, centre.z) : centre;
            for (Layer l : layers) {
                ctx.ring(ringAt, null, (float) this.radius, l.look().inward(), l.look().tint(), !l.look().dark(),
                        l.look().inward() ? 8 : 6, l.primary() ? 0.9f : 0.5f);
            }
            if (ctx.scale >= 1) ctx.groundGlow(centre, (float) Math.min(4, this.radius), p.look().glow(), p.look().glowAlpha(), 8, p.look().dark());
            counts = new int[layers.size()][];
            done = new int[layers.size()][2];
            double area = 4 * Math.PI * this.radius * this.radius;
            for (int i = 0; i < layers.size(); i++) {
                Layer l = layers.get(i);
                int shell = ctx.count(Math.min(80, area * 0.6), l.stack());
                int after = l.primary() ? ctx.count(Math.min(16, area * 0.15), l.stack()) : 0;
                counts[i] = FxMath.fit((int) (ctx.budget * l.share()), 1, shell, after);
            }
        }

        @Override
        protected boolean step(int age) {
            for (int i = 0; i < layers.size(); i++) {
                Layer l = layers.get(i);
                if (age < ticks) {
                    int target = counts[i][0] * (age + 1) / ticks;
                    double t = (age + 1) / (double) ticks;
                    double r = l.look().inward() ? radius * (1 - FxMath.collapse(t)) : radius * FxMath.burst(t);
                    while (done[i][0] < target) {
                        Vec3 n = randomUnit();
                        Vec3 at = centre.add(n.scale(Math.max(0.2, r)));
                        Vec3 v = n.scale(l.look().inward() ? -0.06 : 0.04);
                        float size = (float) (0.2 * FxMath.stackSize(l.stack()));
                        if (l.primary()) ctx.core(l.look(), at, v, ctx.life(10), size, done[i][0]);
                        else ctx.spark(l.look(), at, v, ctx.life(12), size * 0.5f).gravity = 0;
                        done[i][0]++;
                    }
                }
                if (age >= ticks && age < ticks + 6) {
                    int target = counts[i][1] * (age - ticks + 1) / 6;
                    while (done[i][1] < target) {
                        ctx.after(l.look(), centre.add(randomUnit().scale(radius * 0.8 * ctx.geo.nextDouble())),
                                ctx.life(FxMath.LINGER[ctx.scale] + 10), 0.4f);
                        done[i][1]++;
                    }
                }
            }
            return age < ticks + 6;
        }

        private Vec3 randomUnit() {
            double z = ctx.geo.nextDouble() * 2 - 1, a = ctx.geo.nextDouble() * Math.PI * 2, s = Math.sqrt(1 - z * z);
            return new Vec3(s * Math.cos(a), z, s * Math.sin(a));
        }
    }

    // ---- Point ----

    /**
     * A bolt from the wand to where the server stopped it: head (core sprite + additive halo), a trail whose length
     * follows the speed, a sub-emitter, and an impact burst of 8 / 16 / 32 particles on arrival. The server resolves
     * a Point at once, so the flight is short: at most 6 ticks.
     */
    static final class Point extends VfxEmitter {
        final int flight;
        private final FxContext ctx;
        private final List<Layer> layers;
        private final Vec3 from, to;
        private final double speed;
        private VfxParticle head;
        private VfxRibbon trail;

        Point(FxContext ctx, List<Layer> layers, Vec3 from, Vec3 to, double speed) {
            this.ctx = ctx;
            this.layers = layers;
            this.from = from;
            this.to = to;
            this.speed = Math.max(0.5, speed);
            this.flight = (int) Math.max(1, Math.min(6, Math.ceil(from.distanceTo(to) / Math.max(2, this.speed))));
        }

        static int flightTicks(Vec3 from, Vec3 to, double speed) {
            return (int) Math.max(1, Math.min(6, Math.ceil(from.distanceTo(to) / Math.max(2, Math.max(0.5, speed)))));
        }

        private Vec3 at(double t) {
            return from.add(to.subtract(from).scale(FxMath.clamp01(t)));
        }

        @Override
        protected boolean step(int age) {
            Layer p = primary(layers);
            if (age == 0) {
                head = ctx.particle(from, p.look().core(), p.look().coreRamp(), p.look().coreAdd(), 0.35f * (float) FxMath.stackSize(p.stack()), flight + 1);
                head.alphaCurve = VfxParticle.AlphaCurve.HARD;
                head.emissive = !p.look().dark();
                head.mover = q -> {
                    Vec3 now = at((q.age) / (double) flight);
                    q.x = now.x;
                    q.y = now.y;
                    q.z = now.z;
                    q.vx = q.vy = q.vz = 0;
                };
                if (ctx.add(head, true) && p.look().halo() >= 0) ctx.halo(head, 2.3f, 0.35f, p.look().halo());
                List<Vec3> pts = new ArrayList<>(List.of(from, from));
                trail = new VfxRibbon(pts, 0.12f * (float) Math.sqrt(4 / Math.max(1, speed)), flight + 4);
                trail.ramp = new int[]{p.look().tint()};
                trail.alpha = 0.7f;
                trail.additive = !p.look().dark();
                trail.fadeTicks = 4;
                double trailLen = 0.6 * speed;
                trail.onTick = r -> {
                    double t = Math.min(1, (r.age + 1) / (double) flight);
                    Vec3 h = at(t);
                    Vec3 back = h.subtract(to.subtract(from).normalize().scale(Math.min(trailLen, h.distanceTo(from))));
                    r.points = List.of(back, h);
                };
                VfxRenderer.add(trail);
            }
            if (age < flight) {
                Vec3 now = at((age + 0.5) / flight);
                int sub = ctx.scale == 2 ? 2 : 1;
                for (int i = 0; i < sub; i++) {
                    for (Layer l : layers) {
                        Vec3 jitter = new Vec3(ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() - 0.5).scale(0.08);
                        ctx.spark(l.look(), now, jitter, ctx.life(10), 0.07f);
                    }
                }
            }
            if (age == flight) burst(ctx, layers, to, null);
            return age < flight;
        }
    }

    /** The impact burst: 8 / 16 / 32 particles by scale, spread with ease-out over 6 ticks, plus a flash. */
    static void burst(FxContext ctx, List<Layer> layers, Vec3 at, Vec3 normal) {
        int n = new int[]{8, 16, 32}[ctx.scale];
        for (Layer l : layers) {
            int count = (int) Math.max(2, Math.round(n * l.share() * ctx.beauty));
            for (int i = 0; i < count; i++) {
                Vec3 d = new Vec3(ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() - 0.3, ctx.geo.nextDouble() - 0.5).normalize();
                double reach = 0.6 + 0.8 * ctx.geo.nextDouble();
                // drag 0.7 covers ~3.3 x the start speed: the spread eases out over about 6 ticks
                VfxParticle p = l.primary() && i % 2 == 0
                        ? ctx.core(l.look(), at, d.scale(reach / 3.3), ctx.life(9), 0.2f, i)
                        : ctx.spark(l.look(), at, d.scale(reach / 3.3), ctx.life(14), 0.08f);
                p.drag = 0.7;
            }
            if (l.primary() && !l.look().dark() && l.look().halo() >= 0) ctx.flash(at, 0.9f + 0.4f * ctx.scale, l.look().halo(), 0.35f, 4);
        }
    }

    // ---- Line ----

    /**
     * An instant beam from the wand to the server's end, {@code width} wide: an additive core and glow, and brass gear
     * teeth running down the beam at the rune's rpm. 2-tick grow, hold 4, fade 6; one particle per block.
     */
    static void line(FxContext ctx, List<Layer> layers, Vec3 from, Vec3 to, double width, double rpm) {
        Layer p = primary(layers);
        FxLook look = p.look();
        float w = (float) Math.max(0.15, Math.min(3, width));
        List<Vec3> pts = List.of(from, to);
        boolean storm = p.element() != null && FxLook.path(p.element().id()).equals("storm");
        VfxRibbon glow = new VfxRibbon(pts, w * (storm ? 0.9f : 1.2f), 12);
        glow.sprite = VfxTextures.BEAM_GLOW;
        glow.ramp = new int[]{storm ? FxLook.STORM[3] : look.halo() >= 0 ? look.halo() : look.tint()};
        glow.alpha = storm ? 0.28f : look.dark() ? 0.5f : 0.45f;
        glow.additive = true;
        glow.growTicks = 2;
        glow.fadeTicks = 6;
        glow.vPerBlock = 1 / (w * 4);
        VfxRibbon core = new VfxRibbon(pts, w * (storm ? 0.26f : 0.45f), 12);
        core.sprite = VfxTextures.BEAM_CORE;
        core.ramp = look.dark() ? FxLook.VOID_BODY : new int[]{look.coreRamp()[0], look.coreRamp()[Math.min(1, look.coreRamp().length - 1)]};
        core.additive = !look.dark();
        core.growTicks = 2;
        core.fadeTicks = 6;
        core.vPerBlock = 1 / (w * 4);
        core.flicker = !look.dark();
        VfxRibbon teeth = new VfxRibbon(pts, w * 0.7f, 12);
        teeth.sprite = VfxTextures.BEAM_TEETH;
        teeth.additive = false;
        teeth.alpha = storm ? 0.62f : 0.85f;
        teeth.growTicks = 2;
        teeth.fadeTicks = 6;
        teeth.vPerBlock = 1 / (w * 4);
        teeth.vScroll = (float) (Math.max(1, Math.abs(rpm)) / 32 * 0.25);
        VfxRenderer.add(glow);
        VfxRenderer.add(teeth);
        VfxRenderer.add(core);
        double len = from.distanceTo(to);
        Vec3 d = to.subtract(from).normalize();
        for (Layer l : layers) {
            int n = (int) Math.min(ctx.budget, Math.round(len * l.share() * ctx.beauty * FxMath.MULTIPLIER[ctx.scale] / 2.0));
            for (int i = 0; i < n; i++) {
                Vec3 at = from.add(d.scale(len * ctx.geo.nextDouble()));
                Vec3 v = new Vec3(ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() - 0.5).scale(0.06 * w);
                ctx.spark(l.look(), at, v, ctx.life(12), 0.08f);
            }
        }
        if (ctx.scale >= 1) ctx.groundGlow(from.add(to).scale(0.5), (float) Math.min(4, len / 3), look.glow(), look.glowAlpha() * 0.7f, 6, look.dark());
    }

    // ---- Chain ----

    /**
     * Hops between the real victims, 3 ticks each, each weaker by {@code falloff} (0.8). Storm draws arcs; every other
     * element a ribbon in its ramp with sprites along it.
     */
    static void chain(FxContext ctx, List<Layer> layers, List<Vec3> points, double falloff, double rpm) {
        Layer p = primary(layers);
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            double k = Math.pow(Math.max(0.1, Math.min(1, falloff)), i);
            VfxEmitter.later(3 * i, () -> link(ctx, p, a, b, k, rpm));
        }
    }

    static void link(FxContext ctx, Layer l, Vec3 a, Vec3 b, double intensity, double rpm) {
        String element = l.element() == null ? "" : l.element().id();
        if (element.endsWith("storm")) {
            ctx.arc(a, b, rpm, l.look().coreRamp(), (float) (0.6 + 0.6 * intensity), 4);
        } else {
            VfxRibbon r = new VfxRibbon(sag(a, b, element.endsWith("life") ? 0.25 : 0.05), (float) (0.1 * (0.6 + 0.6 * intensity)), 6);
            r.ramp = l.look().dark() ? FxLook.VOID_RIM : l.look().coreRamp();
            r.alpha = (float) (0.5 + 0.4 * intensity);
            r.additive = true;
            r.flicker = true;
            r.growTicks = 2;
            VfxRenderer.add(r);
            int n = (int) Math.max(2, a.distanceTo(b) * 1.5 * ctx.beauty);
            Vec3 d = b.subtract(a);
            for (int i = 0; i < n; i++) {
                Vec3 at = a.add(d.scale(ctx.geo.nextDouble()));
                ctx.spark(l.look(), at, d.normalize().scale(0.05), ctx.life(10), 0.08f);
            }
        }
        ctx.flash(b, 0.6f, l.look().tint(), (float) (0.3 * intensity), 3);
    }

    /** A slightly sagging line from a to b (tethers). */
    static List<Vec3> sag(Vec3 a, Vec3 b, double sag) {
        List<Vec3> pts = new ArrayList<>(9);
        double len = a.distanceTo(b);
        for (int i = 0; i <= 8; i++) {
            double t = i / 8.0;
            pts.add(a.add(b.subtract(a).scale(t)).add(0, -4 * t * (1 - t) * sag * len / 4, 0));
        }
        return pts;
    }

    // ---- Trap ----

    /** A live trap's visuals, shown until the server says it is gone ({@link #end()}). */
    static final class Trap {
        final List<VfxDecal> decals = new ArrayList<>();
        boolean ended;
        /** The element's layer, the glyph's place and radius: set only for the owner's full view. */
        Layer layer;
        Vec3 at;
        float radius;

        /** Whether it is being removed with life left (triggered), and its element is known. */
        boolean sprang() {
            return !ended && layer != null && !decals.isEmpty() && decals.get(0).age < decals.get(0).holdTicks - 1;
        }

        /** Fades everything out from now. */
        void end() {
            if (ended) return;
            ended = true;
            for (VfxDecal d : decals) if (d.age < d.popTicks + d.holdTicks) d.holdTicks = Math.max(0, d.age - d.popTicks);
        }
    }

    /**
     * The owner's and allies' view: a ground glyph tinted by the element, its cog turning at the rune's rpm. The arming
     * ring fills over {@code armTicks}, then pulses every 2 s while the trap lives.
     */
    static Trap trap(int id, Layer p, Vec3 at, double triggerRadius, int armTicks, int lifeTicks, double rpm) {
        Trap t = new Trap();
        Vec3 c = onGround(at);
        int life = Math.max(1, Math.min(20 * 120, lifeTicks));
        VfxDecal glyph = VfxDecal.flat(c, (float) Math.max(0.5, triggerRadius), VfxTextures.TRAP_GLYPH, p.look().tint());
        glyph.spin = (float) (FxMath.glyphDegPerSecond(rpm) / 20) * (p.cw() ? 1 : -1);
        glyph.holdTicks = life;
        glyph.popTicks = 3;
        glyph.alpha = 0.85f;
        glyph.tell = true;
        t.decals.add(glyph);
        VfxRenderer.add(glyph);
        SignatureFx.stamp(c, (float) Math.max(0.5, triggerRadius), p.look().tint());
        t.layer = p;
        t.at = c;
        t.radius = (float) Math.max(0.5, triggerRadius);
        FxContext ctx = new FxContext(id, 0, 1, false, 0);
        int arm = Math.max(0, armTicks);
        VfxRenderer.add(VfxEmitter.of(age -> {
            if (t.ended) return false;
            if (age == arm) ctx.ring(c.add(0, 0.02, 0), null, (float) triggerRadius, false, p.look().tint(), true, 6, 0.8f);
            else if (age > arm && (age - arm) % 40 == 0) ctx.ring(c.add(0, 0.02, 0), null, (float) triggerRadius, false, p.look().tint(), true, 10, 0.35f);
            return age < life;
        }));
        return t;
    }

    /** The view of players the owner could harm, up close: a faint grey ring, no element, no timing. */
    static Trap faintTrap(Vec3 at, double triggerRadius, int lifeTicks) {
        Trap t = new Trap();
        VfxDecal ring = VfxDecal.flat(onGround(at).add(0, 0.02, 0), (float) Math.max(0.5, triggerRadius), VfxTextures.SHOCKWAVE_RING, 0xC8C8C8);
        ring.alpha = 0.22f;
        ring.holdTicks = Math.max(1, Math.min(20 * 120, lifeTicks));
        ring.tell = true;
        t.decals.add(ring);
        VfxRenderer.add(ring);
        return t;
    }

    private static Vec3 onGround(Vec3 at) {
        Vec3 g = FxContext.ground(at, 3);
        return g == null ? at : g;
    }
}
