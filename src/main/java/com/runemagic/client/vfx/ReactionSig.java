package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Each reaction's signature: a shape of its own in a colour pair of its own, drawn big enough to read at
 * gameplay distance, on top of the reaction's detailed layers in {@link ReactionFx}. Shapes are rings, flashes and
 * ribbons, so they never spend the particle budget and still show at the lowest quality.
 */
final class ReactionSig {

    enum Shape { STAR, DOME, NOVA, FOUNTAIN, HELIX, PILLAR, SPIKES, GYRO, TRIPLE, PETALS, IMPLODE, CAGE, FIELD, BOLT,
        TEAR, CRACKS, SHIELD, DOWNPOUR, HEARTBEAT, SPIRAL, ECLIPSE }

    /** A reaction's signature: shape, main colour, second colour, whether it plays on each victim or once. */
    record Sig(Shape shape, int a, int b, boolean perHit) {
    }

    static Sig of(String reaction) {
        return switch (reaction) {
            case "thermal_shock" -> new Sig(Shape.STAR, 0xFFF6CF, 0xC23A1A, true);
            case "blinding_steam" -> new Sig(Shape.DOME, 0xE6EEF2, 0xFFC247, false);
            case "overload" -> new Sig(Shape.NOVA, 0xFFC247, 0x9CC0FF, false);
            case "slag" -> new Sig(Shape.FOUNTAIN, 0xF2661B, 0x8E6B43, true);
            case "cauterise" -> new Sig(Shape.HELIX, 0xFFC247, 0x9BE36A, true);
            case "black_flame" -> new Sig(Shape.PILLAR, 0x7B3FD1, 0xF2661B, true);
            case "shatter" -> new Sig(Shape.SPIKES, 0xD8F6FF, 0x4C86C6, true);
            case "freezing_chain_lightning" -> new Sig(Shape.GYRO, 0xBFF0FF, 0x6B5BE0, true);
            case "permafrost" -> new Sig(Shape.TRIPLE, 0x8FD3F4, 0xC9A266, true);
            case "slow_bloom" -> new Sig(Shape.PETALS, 0xD8FFF0, 0x9BE36A, false);
            case "deep_freeze" -> new Sig(Shape.IMPLODE, 0x8FD3F4, 0x7B3FD1, true);
            case "static_lock" -> new Sig(Shape.CAGE, 0xEAF2FF, 0x6B5BE0, true);
            case "magnetise" -> new Sig(Shape.FIELD, 0xB0B4BA, 0x9CC0FF, false);
            case "galvanise" -> new Sig(Shape.BOLT, 0x9BE36A, 0xEAF2FF, true);
            case "rift_arc" -> new Sig(Shape.TEAR, 0xD4B5FF, 0x9CC0FF, true);
            case "quake" -> new Sig(Shape.CRACKS, 0x5A4630, 0xC9A266, false);
            case "living_bulwark" -> new Sig(Shape.SHIELD, 0x9BE36A, 0xD8D0C0, true);
            case "crushing_gravity" -> new Sig(Shape.DOWNPOUR, 0x7B3FD1, 0xC9A266, true);
            case "transfusion" -> new Sig(Shape.HEARTBEAT, 0xF5B83D, 0x9BE36A, false);
            case "life_drain" -> new Sig(Shape.SPIRAL, 0xB8435A, 0x7B3FD1, true);
            case "singularity" -> new Sig(Shape.ECLIPSE, 0xD4B5FF, 0x0B0614, false);
            default -> null;
        };
    }

    private ReactionSig() {
    }

    /** Plays the signature of {@code reaction} once at {@code centre}, or on each of {@code victims} (at most 4). */
    static void play(FxContext ctx, String reaction, Vec3 centre, double radius, List<Vec3> victims) {
        Sig sig = of(reaction);
        if (sig == null) return;
        // the three that read as white puffs in round 2 are drawn larger
        double k = sig.shape() == Shape.STAR || sig.shape() == Shape.SPIKES || sig.shape() == Shape.ECLIPSE ? 1.6 : 1;
        if (sig.perHit() && !victims.isEmpty()) {
            for (int i = 0; i < Math.min(4, victims.size()); i++) draw(ctx, sig, victims.get(i), 2.1 * k);
        } else {
            draw(ctx, sig, centre, Math.max(1.5, Math.min(radius, 5)) * k * 1.5);
        }
    }

    private static void draw(FxContext ctx, Sig sig, Vec3 at, double size) {
        float s = 1f + 0.35f * ctx.scale;
        double r = size * s;
        Vec3 g = ground(at);
        Vec3 up = new Vec3(0, 1, 0);
        int a = sig.a(), b = sig.b();
        switch (sig.shape()) {
            case STAR -> {
                // a four-point star facing the viewer, white-hot, inside a dark red collapsing ring
                Vec3 n = HitFx.toCamera(at), u = side(n), v = n.cross(u).normalize();
                for (Vec3 d : List.of(u, v)) ribbon(List.of(at.add(d.scale(-r)), at, at.add(d.scale(r))), 0.22f * s, 7, a, 1f);
                for (Vec3 d : List.of(u.add(v).normalize(), u.subtract(v).normalize()))
                    ribbon(List.of(at.add(d.scale(-r * 0.5)), at.add(d.scale(r * 0.5))), 0.12f * s, 6, a, 0.8f);
                ctx.flash(at, (float) r * 1.6f, a, 0.85f, 4);
                ctx.ring(at, n, (float) r * 1.1f, true, b, true, 7, 0.9f);
            }
            case DOME -> {
                // a white hemisphere of meridian rings over an orange ground ring
                for (int k = 0; k < 3; k++) {
                    double ang = k * Math.PI / 3;
                    ctx.ring(g, new Vec3(Math.cos(ang), 0, Math.sin(ang)), (float) r, false, a, true, 8, 0.6f);
                }
                ctx.ring(g, null, (float) r * 1.05f, false, b, true, 6, 0.9f);
            }
            case NOVA -> {
                // twelve horizontal rays shot out from the centre, a blue flash at the heart
                for (int k = 0; k < 12; k++) {
                    double ang = k * Math.PI / 6;
                    Vec3 d = new Vec3(Math.cos(ang), 0, Math.sin(ang));
                    VfxRibbon ray = ribbon(List.of(at.add(d.scale(0.3)), at.add(d.scale(r * 1.2))), 0.16f * s, 6, a, 1f);
                    ray.growTicks = 2;
                }
                ctx.flash(at, (float) r * 1.4f, b, 0.8f, 4);
            }
            case FOUNTAIN -> {
                // molten arcs thrown up and out from the victim, landing on a brown ground ring
                for (int k = 0; k < 6; k++) {
                    double ang = k * Math.PI / 3 + ctx.geo.nextDouble() * 0.4;
                    Vec3 d = new Vec3(Math.cos(ang), 0, Math.sin(ang));
                    List<Vec3> arc = new ArrayList<>();
                    for (int i = 0; i <= 6; i++) {
                        double t = i / 6.0;
                        arc.add(at.add(d.scale(r * 0.9 * t)).add(0, 1.4 * s * 4 * t * (1 - t) - (at.y - g.y) * t, 0));
                    }
                    ribbon(arc, 0.09f * s, 12, a, 1f).growTicks = 5;
                }
                ctx.ring(g, null, (float) r, false, b, false, 10, 0.9f);
            }
            case HELIX -> helix(at, g, r * 0.5, 2.4 * s, a, b, s, 14);
            case PILLAR -> {
                // a violet column of flame from the ground, orange at its foot
                ribbon(List.of(g, g.add(0, 3.2 * s, 0)), 0.55f * s, 14, a, 0.85f).growTicks = 3;
                ribbon(List.of(g, g.add(0, 1.4 * s, 0)), 0.3f * s, 12, b, 0.9f);
                ctx.ring(g, null, (float) r * 0.7f, false, b, true, 6, 0.9f);
            }
            case SPIKES -> {
                // eight ice spikes bursting out of the victim
                for (int k = 0; k < 8; k++) {
                    Vec3 d = dir(ctx);
                    ribbon(List.of(at, at.add(d.scale(r * 0.55)), at.add(d.scale(r))), 0.14f * s, 8, a, 1f).growTicks = 2;
                }
                ctx.flash(at, (float) r, b, 0.7f, 4);
            }
            case GYRO -> {
                // two crossed upright rings spinning out of the victim
                ctx.ring(at, new Vec3(1, 0, 0), (float) r * 0.8f, false, a, true, 6, 0.95f);
                ctx.ring(at, new Vec3(0, 0, 1), (float) r * 0.8f, false, b, true, 8, 0.95f);
                ctx.flash(at, (float) r, a, 0.6f, 3);
            }
            case TRIPLE -> {
                // three staggered ground rings, ice then earth then ice
                for (int k = 0; k < 3; k++) {
                    int c = k == 1 ? b : a;
                    boolean glow = k != 1;
                    double rr = r * (0.6 + 0.3 * k);
                    VfxEmitter.later(3 * k, () -> ctx.ring(g, null, (float) rr, false, c, glow, 7, 0.9f));
                }
            }
            case PETALS -> {
                // six flat petal loops opening on the ground around the centre
                for (int k = 0; k < 6; k++) {
                    double ang = k * Math.PI / 3;
                    List<Vec3> loop = new ArrayList<>();
                    for (int i = 0; i <= 12; i++) {
                        double t = i / 12.0 * Math.PI, rr = r * 0.8 * Math.sin(t), w = Math.sin(2 * t) * 0.35;
                        loop.add(g.add(Math.cos(ang + w) * rr, 0.05, Math.sin(ang + w) * rr));
                    }
                    ribbon(loop, 0.1f * s, 30, k % 2 == 0 ? a : b, 0.9f).growTicks = 8;
                }
                ctx.ring(g, null, (float) r * 0.3f, false, b, true, 10, 0.9f);
            }
            case IMPLODE -> {
                // a wide ice ring collapsing onto the victim, a violet flash when it closes
                ctx.ring(at, HitFx.toCamera(at), (float) r * 1.2f, true, a, true, 8, 0.95f);
                ctx.ring(g, null, (float) r * 1.2f, true, a, true, 8, 0.7f);
                VfxEmitter.later(8, () -> ctx.flash(at, (float) r, b, 0.9f, 4));
            }
            case CAGE -> {
                // four bars of light around the victim, capped by a ring
                for (int k = 0; k < 4; k++) {
                    double ang = k * Math.PI / 2 + Math.PI / 4;
                    Vec3 foot = g.add(Math.cos(ang) * r * 0.5, 0, Math.sin(ang) * r * 0.5);
                    ribbon(List.of(foot, foot.add(0, 2.4 * s, 0)), 0.1f * s, 16, a, 0.9f).flicker = true;
                }
                ctx.ring(g.add(0, 2.4 * s, 0), null, (float) (r * 0.72), false, b, true, 4, 0.9f);
                ctx.ring(g, null, (float) (r * 0.72), false, b, true, 4, 0.9f);
            }
            case FIELD -> {
                // dipole field loops in four planes through the centre, grey iron with a blue core
                for (int k = 0; k < 4; k++) {
                    double ang = k * Math.PI / 4;
                    Vec3 d = new Vec3(Math.cos(ang), 0, Math.sin(ang));
                    for (int sideSign = -1; sideSign <= 1; sideSign += 2) {
                        List<Vec3> loop = new ArrayList<>();
                        for (int i = 0; i <= 12; i++) {
                            double t = i / 12.0 * Math.PI;
                            loop.add(at.add(d.scale(sideSign * r * 0.6 * Math.sin(t))).add(0, r * 0.6 * Math.cos(t), 0));
                        }
                        ribbon(loop, 0.07f * s, 16, a, 0.8f).growTicks = 6;
                    }
                }
                ctx.flash(at, (float) r * 0.8f, b, 0.8f, 6);
            }
            case BOLT -> {
                // a green bolt from the ground up through the victim, a white flash at the head
                FxContext c2 = new FxContext(ctx.seed + 17, ctx.scale, ctx.beauty, false, 0);
                c2.arc(g, at.add(0, 1.6 * s, 0), 64, new int[]{0xFFFFFF, a, a}, 1.6f * s, 6);
                ctx.flash(at.add(0, 0.8, 0), (float) r, b, 0.7f, 4);
                ctx.ring(g, null, (float) r * 0.7f, false, a, true, 5, 0.9f);
            }
            case TEAR -> {
                // a tall violet tear in the air with a blue rim, snapping shut
                ribbon(List.of(at.add(0, -1.2 * s, 0), at.add(0.12, 0, 0.12), at.add(0, 1.2 * s, 0)), 0.5f * s, 10, a, 0.95f);
                ribbon(List.of(at.add(0, -1.4 * s, 0), at.add(0, 1.4 * s, 0)), 0.9f * s, 8, b, 0.4f);
                VfxEmitter.later(9, () -> ctx.flash(at, (float) r * 0.8f, a, 0.8f, 3));
            }
            case CRACKS -> {
                // jagged dark cracks running out over the ground, a dust ring behind them
                for (int k = 0; k < 7; k++) {
                    double ang = k * Math.PI * 2 / 7 + ctx.geo.nextDouble() * 0.5;
                    List<Vec3> crack = new ArrayList<>();
                    for (int i = 0; i <= 5; i++) {
                        double t = i / 5.0, wob = (ctx.geo.nextDouble() - 0.5) * 0.6;
                        crack.add(g.add(Math.cos(ang + wob * 0.4) * r * t, 0.04, Math.sin(ang + wob * 0.4) * r * t));
                    }
                    VfxRibbon rib = ribbon(crack, 0.14f * s, 30, a, 0.95f);
                    rib.additive = false;
                    rib.growTicks = 6;
                }
                ctx.ring(g, null, (float) r, false, b, false, 10, 0.9f);
            }
            case SHIELD -> {
                // a green ward ring facing the viewer, a stone-white ring behind it
                Vec3 n = HitFx.toCamera(at);
                ctx.ring(at, n, (float) r * 0.9f, false, a, true, 4, 0.95f);
                VfxEmitter.later(4, () -> ctx.ring(at, n, (float) r * 0.7f, true, b, true, 8, 0.9f));
                ctx.flash(at, (float) r, a, 0.5f, 6);
            }
            case DOWNPOUR -> {
                // violet streaks raining down into the victim's feet, a brown ring when they land
                for (int k = 0; k < 8; k++) {
                    double ang = k * Math.PI / 4;
                    Vec3 top = g.add(Math.cos(ang) * r * 0.4, 3.5 * s, Math.sin(ang) * r * 0.4);
                    VfxRibbon rib = ribbon(List.of(top, g.add(0, 0.1, 0)), 0.12f * s, 8, a, 0.9f);
                    rib.growTicks = 4;
                }
                VfxEmitter.later(6, () -> ctx.ring(g, null, (float) r, false, b, false, 6, 0.95f));
            }
            case HEARTBEAT -> {
                // two quick pulses of a gold ring with a green flash: a heartbeat
                Vec3 n = HitFx.toCamera(at);
                for (int k = 0; k < 2; k++) {
                    int delay = k * 6;
                    VfxEmitter.later(delay, () -> {
                        ctx.ring(at, n, (float) r * 0.9f, false, a, true, 4, 0.95f);
                        ctx.flash(at, (float) r, b, 0.6f, 3);
                    });
                }
            }
            case SPIRAL -> {
                // a crimson and violet double spiral wound into the victim
                for (int arm = 0; arm < 2; arm++) {
                    List<Vec3> pts = new ArrayList<>();
                    for (int i = 0; i <= 20; i++) {
                        double t = i / 20.0, rr = r * (1 - t), ang = arm * Math.PI + t * Math.PI * 3;
                        pts.add(at.add(Math.cos(ang) * rr, (t - 0.5) * 0.6, Math.sin(ang) * rr));
                    }
                    ribbon(pts, 0.1f * s, 14, arm == 0 ? a : b, 0.95f).growTicks = 8;
                }
            }
            case ECLIPSE -> {
                // a black disc with a bright violet corona facing the viewer
                Vec3 n = HitFx.toCamera(at);
                VfxParticle disc = ctx.particle(at, VfxTextures.SOFT_DOT, new int[]{b}, false, (float) r * 0.5f, 26);
                disc.alphaCurve = VfxParticle.AlphaCurve.HARD;
                disc.emissive = false;
                ctx.add(disc, true);
                ctx.ring(at, n, (float) r * 0.6f, false, a, true, 4, 1f);
                VfxEmitter.later(20, () -> ctx.ring(at, n, (float) r * 1.4f, true, a, true, 6, 0.9f));
            }
        }
    }

    private static void helix(Vec3 at, Vec3 g, double r, double h, int a, int b, float s, int life) {
        for (int arm = 0; arm < 2; arm++) {
            List<Vec3> pts = new ArrayList<>();
            for (int i = 0; i <= 24; i++) {
                double t = i / 24.0, ang = arm * Math.PI + t * Math.PI * 4;
                pts.add(new Vec3(at.x + Math.cos(ang) * r, g.y + t * h, at.z + Math.sin(ang) * r));
            }
            ribbon(pts, 0.09f * s, life, arm == 0 ? a : b, 0.95f).growTicks = 6;
        }
    }

    private static VfxRibbon ribbon(List<Vec3> pts, float width, int life, int rgb, float alpha) {
        VfxRibbon r = new VfxRibbon(pts, width, life);
        r.ramp = new int[]{rgb};
        r.alpha = alpha;
        r.fadeTicks = Math.max(2, life / 3);
        VfxRenderer.add(r);
        return r;
    }

    private static Vec3 side(Vec3 n) {
        return n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
    }

    private static Vec3 dir(FxContext ctx) {
        double z = ctx.geo.nextDouble() * 2 - 1, a = ctx.geo.nextDouble() * Math.PI * 2, q = Math.sqrt(1 - z * z);
        return new Vec3(q * Math.cos(a), z, q * Math.sin(a));
    }

    private static Vec3 ground(Vec3 at) {
        Vec3 g = FxContext.ground(at, 4);
        return g != null ? g : at.subtract(0, 0.9, 0);
    }
}
