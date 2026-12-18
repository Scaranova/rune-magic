package com.runemagic.client.vfx;

import com.runemagic.client.ClientConfig;
import net.minecraft.world.phys.Vec3;

/**
 * The matter a charge gathers, one motion per element: embers spiral in, crystals grow, arcs jump to the
 * wand, stones levitate, petals climb, light bends inward. On top, the effect's flow along the ground: clockwise
 * outward, counter-clockwise inward, Uplift upward. Also the beats: the locking of the ready state, and the fizzle.
 */
final class ChargeMotes {

    private final ChargeShow show;
    private double owed;
    /** Teeth a trigger's outer gear has ticked round, and ticks to the next. */
    private int teeth, next;

    ChargeMotes(ChargeShow show) {
        this.show = show;
    }

    int teeth() {
        return teeth;
    }

    private FxContext context(int budget, int salt) {
        Vec3 from = show.packet.origin();
        return new FxContext(show.packet.caster() * 31 + show.age * 7919 + salt, Math.min(2, show.tier),
                FxClient.beauty(show.packet.caster(), from), true, budget);
    }

    void tick(ChargeShow.Pose at) {
        double p = show.progress(0);
        if (show.trigger && !show.isReady() && --next <= 0) {
            next = ChargePlan.interval(p);
            teeth++;
            FxSound.play("minecraft:block.lever.click", at.wand(), 0.35f, 1.1f + 0.7f * (float) p);
        }
        FxContext ctx = context(64, 17);
        owed += ChargePlan.rate(show.tier, p, show.isReady()) * ctx.beauty;
        int n = Math.min(24, (int) owed);
        owed -= (int) owed;
        for (int i = 0; i < n; i++) {
            if (show.tier >= ChargePlan.MEDIUM && i % 4 == 3) flow(ctx, at, p);
            else matter(ctx, at, p);
        }
        if (show.isReady()) armed(ctx, at);
        if (show.overcharged) overflow(ctx, at, p);
    }

    /** An overcharged wand holds more than it can: white-gold sparks leap off it, more of them as it fills. */
    private void overflow(FxContext ctx, ChargeShow.Pose at, double p) {
        for (int i = 0; i < 2; i++) {
            if (ctx.geo.nextDouble() > 0.25 + 0.6 * p) continue;
            VfxParticle s = ctx.particle(at.wand(), VfxTextures.EMBER, new int[]{0xFFFFFF, 0xFFE39A, 0xD9A447}, true, at.inside() ? 0.03f : 0.05f, 9);
            FxContext.velocity(s, new Vec3(ctx.geo.nextGaussian(), ctx.geo.nextDouble() * 1.6, ctx.geo.nextGaussian()).scale(0.07));
            s.flicker = true;
            ctx.add(s, false);
        }
        if (show.age % 7 == 0) FxSound.play("minecraft:block.copper.hit", at.wand(), 0.18f, 1.6f + 0.3f * (float) p);
    }

    /** One particle of the element's own motion. */
    private void matter(FxContext ctx, ChargeShow.Pose at, double p) {
        double a = ctx.geo.nextDouble() * Math.PI * 2, reach = (0.7 + 0.45 * show.tier) * (0.8 + 0.4 * ctx.geo.nextDouble());
        float big = (float) (0.8 + 0.25 * show.tier) * (float) (0.6 + 0.4 * p) * (at.inside() ? 0.55f : 1);
        switch (show.element) {
            case "fire" -> {
                boolean lick = ctx.geo.nextInt(3) == 0;
                VfxParticle e = ctx.particle(at.wand(), lick ? VfxTextures.FLAME_LICK : VfxTextures.EMBER, FxLook.FIRE, true, (lick ? 0.09f : 0.05f) * big, 14);
                e.flicker = true;
                gather(ctx, e, at, a, reach, 1.1, -0.5);
            }
            case "frost" -> {
                if (show.tier >= ChargePlan.MEDIUM && ctx.geo.nextInt(3) == 0) {
                    // a crystal growing out of the ground round the circle
                    Vec3 g = FxContext.ground(at.feet().add(Math.cos(a) * reach * 1.1, 0.3, Math.sin(a) * reach * 1.1), 2);
                    if (g == null) return;
                    float size = 0.16f * big;
                    VfxParticle c = ctx.particle(g.add(0, size, 0), VfxTextures.ICE_CRYSTAL, new int[]{0xFFFFFF, 0xBFE6FF}, false, size, ChargePlan.MOTE_LIFE);
                    c.sizeCurve = VfxParticle.SizeCurve.GROW;
                    c.growTo = 1.5f;
                    c.emissive = true;
                    ctx.add(c, false);
                } else {
                    VfxParticle f = ctx.particle(at.wand(), VfxTextures.FLAKE, FxLook.FROST, true, 0.055f * big, 18);
                    f.rollSpeed = 0.1f;
                    gather(ctx, f, at, a, reach, 0.35, 0.3);
                }
            }
            case "storm" -> {
                if (ctx.geo.nextDouble() < 0.1 + 0.25 * p) {
                    // an arc jumps from the ring to the wand
                    Vec3 from = at.body().add(Math.cos(a) * reach, ctx.geo.nextDouble() * 1.2 - 0.9, Math.sin(a) * reach);
                    if (!inView(at, from)) ctx.arc(from, at.wand(), 64, FxLook.STORM, 0.35f + 0.15f * show.tier, 4);
                } else {
                    VfxParticle s = ctx.particle(at.wand(), VfxTextures.SPARK_STREAK, FxLook.STORM, true, 0.035f * big, 8);
                    s.stretch = 0.8f;
                    gather(ctx, s, at, a, reach, 0.2, 0);
                }
            }
            case "earth" -> {
                // stones lift off the ground and hang there, circling slowly
                boolean slab = show.tier >= ChargePlan.LARGE && ctx.geo.nextInt(3) == 0;
                Vec3 g = FxContext.ground(at.feet().add(Math.cos(a) * reach, 0.3, Math.sin(a) * reach), 2);
                if (g == null) return;
                VfxParticle s = ctx.particle(g, slab ? VfxTextures.ROCK_SLAB : VfxTextures.PEBBLE, new int[]{0xFFFFFF, 0xD8D0C0}, false,
                        (slab ? 0.15f : 0.07f) * big, ChargePlan.MOTE_LIFE);
                s.frame = ctx.geo.nextInt(4);
                s.rollSpeed = (float) (ctx.geo.nextDouble() - 0.5) * 0.12f;
                s.emissive = false;
                s.orbit(at.feet().x, g.y, at.feet().z, reach, (show.cw ? 1 : -1) * (0.02 + 0.05 * p), a, 0.03 + 0.05 * p * ctx.geo.nextDouble());
                ctx.add(s, false);
            }
            case "life" -> {
                boolean petal = ctx.geo.nextInt(3) != 0;
                VfxParticle l = ctx.particle(at.feet().add(Math.cos(a) * reach, 0.1, Math.sin(a) * reach), petal ? VfxTextures.PETAL : VfxTextures.FIREFLY,
                        show.cw ? (petal ? new int[]{0xFFE0EC, 0xFFFFFF, 0xC8F0A0} : FxLook.HEAL) : FxLook.DRAIN, !petal, (petal ? 0.065f : 0.045f) * big, ChargePlan.MOTE_LIFE);
                l.rollSpeed = 0.08f;
                l.orbit(at.feet().x, at.feet().y + 0.1, at.feet().z, reach, 0.12 + 0.1 * p, a, 0.05 + 0.05 * p);
                ctx.add(l, false);
            }
            case "void" -> {
                // light stretched as it falls in, round a dark heart
                boolean shard = ctx.geo.nextInt(4) == 0;
                VfxParticle v = ctx.particle(at.wand(), shard ? VfxTextures.VOID_SHARD : VfxTextures.GLINT,
                        shard ? new int[]{0xB070FF, 0x2A0F4F} : new int[]{0x7B3FD1, 0xD4B5FF, 0xFFFFFF}, !shard, (shard ? 0.07f : 0.035f) * big, 11);
                v.stretch = shard ? 0 : 1.4f;
                gather(ctx, v, at, a, reach * 1.3, 0.3, 0);
                if (ctx.geo.nextInt(3) == 0) {
                    VfxParticle heart = ctx.particle(at.wand(), VfxTextures.VOID_SWIRL, FxLook.VOID_BODY, false, (float) (0.05 + 0.09 * p) * big, 5);
                    heart.rollSpeed = 0.5f;
                    heart.alpha = 0.7f;
                    ctx.add(heart, false);
                }
            }
            default -> gather(ctx, ctx.particle(at.wand(), VfxTextures.GLINT, FxLook.NEUTRAL, true, 0.04f * big, 12), at, a, reach, 0.8, 0);
        }
    }

    /**
     * Sends {@code q} from {@code reach} blocks off into the wand, wherever the wand is by then.
     *
     * @param turns how far round it goes on the way, in half turns
     * @param lift  how much above the wand it starts
     */
    private void gather(FxContext ctx, VfxParticle q, ChargeShow.Pose at, double a, double reach, double turns, double lift) {
        double h = lift + (ctx.geo.nextDouble() - 0.5) * reach * 0.8, spin = turns * Math.PI * (show.cw ? 1 : -1);
        Vec3 start = at.wand().add(Math.cos(a) * reach, h, Math.sin(a) * reach);
        // nothing is born in the caster's face or over their crosshair
        if (inView(at, start)) return;
        q.x = q.px = start.x;
        q.y = q.py = start.y;
        q.z = q.pz = start.z;
        q.alphaCurve = VfxParticle.AlphaCurve.HARD;
        q.mover = v -> {
            double t = Math.min(1, v.age / (double) v.life), left = 1 - t * t, b = a + spin * t;
            Vec3 w = show.pose(1).wand();
            v.vx = w.x + Math.cos(b) * reach * left - v.x;
            v.vy = w.y + h * left - v.y;
            v.vz = w.z + Math.sin(b) * reach * left - v.z;
        };
        ctx.add(q, false);
    }

    private static boolean inView(ChargeShow.Pose at, Vec3 v) {
        if (!at.inside()) return false;
        Vec3 d = v.subtract(at.eyes());
        double len = d.length();
        return len < 0.7 || d.dot(at.f().look()) > len * 0.93;
    }

    /** The effect's direction, along the ground round the caster. */
    private void flow(FxContext ctx, ChargeShow.Pose at, double p) {
        double a = ctx.geo.nextDouble() * Math.PI * 2, r = 0.6 + 0.6 * show.tier;
        Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
        if (show.uplift) {
            VfxParticle up = ctx.particle(at.feet().add(out.scale(r * (0.4 + 0.8 * ctx.geo.nextDouble()))).add(0, 0.1, 0), VfxTextures.SPEED_LINE,
                    new int[]{0xFFFFFF, show.tone.rgb()}, true, 0.03f, 12);
            up.vy = 0.1 + 0.2 * p;
            up.stretch = 0.7f;
            ctx.add(up, false);
            return;
        }
        if (show.well) {
            // a Gravity Well is already at work: streaks curl in toward the caster's feet
            Vec3 side = new Vec3(-out.z, 0, out.x);
            VfxParticle in = ctx.particle(at.feet().add(out.scale(r * 2.1)).add(0, 0.12, 0), VfxTextures.SPEED_LINE,
                    new int[]{0xFFFFFF, 0x9B6BFF, show.tone.rgb()}, true, 0.03f, 12);
            FxContext.velocity(in, side.scale(0.12 * r).subtract(out.scale(r * (0.1 + 0.06 * p))));
            in.mover = v -> {
                Vec3 d = at.feet().subtract(v.x, v.y - 0.12, v.z);
                v.vx = v.vx * 0.88 + d.x * 0.05;
                v.vz = v.vz * 0.88 + d.z * 0.05;
            };
            in.stretch = 0.7f;
            ctx.add(in, false);
            return;
        }
        VfxParticle d = ctx.particle(at.feet().add(out.scale(show.cw ? r * 0.5 : r * 1.9)).add(0, 0.12, 0), VfxTextures.GLINT,
                new int[]{0xFFFFFF, show.tone.rgb()}, true, show.soft ? 0.03f : 0.04f, 12);
        FxContext.velocity(d, out.scale((show.cw ? 1 : -1) * r * (0.07 + 0.05 * p) * (show.soft ? 0.5 : 1)));
        d.stretch = show.soft ? 0 : 0.5f;
        ctx.add(d, false);
    }

    /** Held at ready: a slow pulse at the wand, and sparks streaming off it, the other way from the charge's. */
    private void armed(FxContext ctx, ChargeShow.Pose at) {
        if (show.sinceReady % ChargePlan.BREATH == ChargePlan.LOCK) {
            float r = (float) (0.35 + 0.1 * show.tier);
            ctx.ring(at.wand(), at.f().look(), at.inside() ? (float) ChargePlan.clear(r, at.off(at.wand())) : r, false, show.tone.rgb(), true, 12, 0.5f);
            if (show.tier == ChargePlan.MASSIVE) ctx.ring(ground(at), null, 3.5f, false, show.tone.rgb(), true, 18, 0.45f);
        }
        if (ctx.geo.nextInt(2) == 0) {
            VfxParticle s = ctx.particle(at.wand(), VfxTextures.GLINT, new int[]{0xFFFFFF, 0xFFC247}, true, 0.03f, 10);
            FxContext.velocity(s, new Vec3(ctx.geo.nextDouble() - 0.5, ctx.geo.nextDouble() * 0.6, ctx.geo.nextDouble() - 0.5).scale(0.12));
            s.gravity = -0.008;
            s.stretch = 0.5f;
            ctx.add(s, false);
        }
    }

    private static Vec3 ground(ChargeShow.Pose at) {
        Vec3 g = FxContext.ground(at.feet(), 3);
        return (g == null ? at.feet() : g).add(0, 0.04, 0);
    }

    /** The lock: a bright ring and the gem's flash; for a massive spell a shockwave at the feet and the sky's pulse. */
    void ready(ChargeShow.Pose at) {
        FxContext ctx = context(60, 5);
        int tier = show.tier, rgb = show.tone.rgb();
        Vec3 look = at.f().look();
        boolean gentle = ClientConfig.REDUCE_FLASHING.get();
        float r = (float) (0.7 + 0.35 * tier), seen = at.inside() ? (float) ChargePlan.clear(r, at.off(at.wand())) : r;
        // a tell: drawn at every quality, for every size
        ctx.ring(at.wand(), look, seen, false, show.tone.hot(), true, 6, 1);
        ctx.ring(at.wand(), look, seen * 0.6f, true, 0xFFC247, true, 5, 1);
        if (ClientConfig.FLASHES.get()) {
            float size = (at.inside() ? 0.25f : 0.45f) + 0.2f * tier * (at.inside() ? 0.3f : 1);
            ctx.flash(at.wand(), size, rgb, gentle ? 0.5f : 0.95f, gentle ? 8 : 5);
        }
        if (ctx.beauty <= 0) return;
        for (int i = 0; i < 6 + 6 * tier; i++) {
            double a = Math.PI * 2 * i / (6 + 6 * tier);
            VfxParticle s = ctx.particle(at.wand(), VfxTextures.GLINT, new int[]{0xFFFFFF, 0xFFC247, rgb}, true, 0.045f, 9);
            FxContext.velocity(s, at.f().right().scale(Math.cos(a)).add(at.f().up().scale(Math.sin(a))).scale(0.1 + 0.03 * tier));
            s.drag = 0.86;
            s.stretch = 0.6f;
            ctx.add(s, false);
        }
        if (tier >= ChargePlan.MEDIUM) ctx.ring(ground(at), null, 1.8f + 0.8f * tier, false, rgb, true, 8, 0.9f);
        if (tier < ChargePlan.MASSIVE) return;
        Vec3 g = ground(at), sky = g.add(0, 25.5, 0);
        ctx.ring(g, null, 9, false, 0xFFFFFF, true, 12, 0.8f);
        for (int i = 0; i < 28; i++) {
            double a = Math.PI * 2 * i / 28;
            VfxParticle d = ctx.particle(g.add(Math.cos(a) * 2, 0.1, Math.sin(a) * 2), VfxTextures.SMOKE_PUFF, FxLook.DUST, false, 0.22f, 16);
            FxContext.velocity(d, new Vec3(Math.cos(a) * 0.45, 0.03, Math.sin(a) * 0.45));
            d.drag = 0.86;
            d.emissive = false;
            d.alpha = 0.5f;
            ctx.add(d, false);
        }
        ctx.ring(sky, null, 30, false, rgb, true, 16, 1);
        ctx.ring(sky, null, 18, false, show.tone.hot(), true, 10, 0.9f);
        CameraShake.rumble(0.3f, g, 24, FxClient.holdSource(show.packet.caster(), 2));
    }

    /** Let go too early: what had gathered drops away. */
    void fizzle(ChargeShow.Pose at, double p) {
        FxContext ctx = context(40, 9);
        if (ctx.beauty <= 0) return;
        int n = (int) ((3 + 5 * show.tier) * (0.4 + 0.6 * p));
        for (int i = 0; i < n; i++) {
            VfxParticle s = ctx.particle(at.wand(), VfxTextures.GLINT, new int[]{show.tone.rgb(), 0x5A5A60}, true, 0.035f, 14);
            FxContext.velocity(s, new Vec3(ctx.geo.nextDouble() - 0.5, 0.2 + 0.3 * ctx.geo.nextDouble(), ctx.geo.nextDouble() - 0.5).scale(0.18));
            s.gravity = -0.02;
            ctx.add(s, false);
            if (i % 3 != 0) continue;
            VfxParticle puff = ctx.particle(at.wand().add(at.f().look().scale(0.1)), VfxTextures.SMOKE_PUFF, FxLook.SMOKE, false, 0.07f, 14);
            puff.vy = 0.03;
            puff.vx = (ctx.geo.nextDouble() - 0.5) * 0.04;
            puff.vz = (ctx.geo.nextDouble() - 0.5) * 0.04;
            puff.alpha = 0.5f;
            puff.emissive = false;
            puff.sizeCurve = VfxParticle.SizeCurve.GROW;
            ctx.add(puff, false);
        }
    }
}
