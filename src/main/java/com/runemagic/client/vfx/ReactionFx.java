package com.runemagic.client.vfx;

import com.runemagic.vfx.FxImpact;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The 21 reactions of the data (docs/VFX.md section 8). A reaction plays instead of its two
 * elements' impact layers, on the area its {@code applies_to} names, and always keeps both parents' colours. Sounds
 * come from the server (SpellSounds); massive storm reactions add the thunder tail here.
 */
final class ReactionFx {

    private ReactionFx() {
    }

    static void play(FxContext ctx, FxImpact fx, Vec3 casterTip) {
        String id = fx.reaction().substring(fx.reaction().indexOf(':') + 1);
        List<FxImpact.Hit> hits = fx.hits();
        Vec3 centre = hits.isEmpty() ? fx.end() : hits.get(0).pos();
        double radius = fx.effect().stat("radius", 2.5);
        int duration = (int) Math.round(fx.effect().stat("duration_seconds", 2) * 20);
        double beauty = ctx.beauty;
        List<Vec3> victims = new ArrayList<>();
        for (FxImpact.Hit h : hits) victims.add(h.pos());
        ReactionSig.play(ctx, id, centre, radius, victims);
        residue(ctx, id, centre, (float) Math.max(1, Math.min(radius, 5)));
        switch (id) {
            case "blinding_steam" -> {
                // dense steam filling the radius, rolling outward then hanging for the blindness
                int blind = (int) Math.round(fx.effect().stat("blind_seconds", 2) * 20);
                int n = (int) Math.max(8, 40 * beauty * radius / 3);
                for (int i = 0; i < n; i++) {
                    Vec3 d = flatDir(ctx);
                    VfxParticle p = ctx.particle(centre, VfxTextures.STEAM_PUFF, FxLook.STEAM, false, 0.5f, blind + 20);
                    FxContext.velocity(p, d.scale(radius * ctx.geo.nextDouble() / 6).add(0, 0.02, 0));
                    p.drag = 0.85;
                    p.alpha = 0.7f;
                    p.emissive = false;
                    p.sizeCurve = VfxParticle.SizeCurve.GROW;
                    p.growTo = 2.6f;
                    ctx.add(p, false);
                }
                ctx.ring(ground(centre), null, (float) radius, false, 0xFFC247, true, 6, 0.5f);
                ctx.ring(ground(centre), null, (float) radius * 0.8f, false, 0x9FE2FF, true, 8, 0.5f);
            }
            case "overload" -> {
                // white-orange spark nova, one vanilla explosion, orange shock ring
                for (int i = 0; i < 24; i++) {
                    Vec3 d = new Vec3(Math.cos(i * Math.PI / 12), 0.15 * (ctx.geo.nextDouble() - 0.5), Math.sin(i * Math.PI / 12));
                    VfxParticle s = ctx.particle(centre, VfxTextures.SPARK_STREAK, new int[]{0xFFFFFF, 0xFFC247, 0xF2661B}, true, 0.12f, 10);
                    FxContext.velocity(s, d.scale(radius / 4));
                    s.drag = 0.75;
                    ctx.add(s, true);
                }
                vanilla(ParticleTypes.EXPLOSION, centre);
                ctx.ring(centre, null, (float) radius, false, 0xF2661B, true, 5, 0.9f);
                ctx.flash(centre, 2.5f, 0xFFE0B0, 0.6f, 4);
            }
            case "slag" -> each(hits, (h, e) -> {
                HitFx.follow(h.entity(), duration, (ent, age) -> {
                    if (age % 5 == 0) vanilla(age % 10 == 0 ? ParticleTypes.FALLING_LAVA : ParticleTypes.DRIPPING_LAVA, onBody(ent, ctx));
                });
                for (int i = 0; i < 4; i++) {
                    VfxParticle c = ctx.particle(h.pos(), VfxTextures.ARMOUR_CRACK, new int[]{0xF2661B, 0x5A4630}, false, 0.1f, 24);
                    c.vy = -0.02;
                    c.emissive = false;
                    ctx.add(c, true);
                }
            });
            case "cauterise" -> each(hits, (h, e) -> {
                for (int i = 0; i < 6; i++) {
                    Vec3 a = h.pos().add(randomDir(ctx).scale(0.35)), b = a.add(randomDir(ctx).scale(0.3));
                    VfxRibbon seam = new VfxRibbon(List.of(a, b), 0.03f, 16);
                    seam.ramp = new int[]{0xFFC247, 0xF2661B};
                    seam.flicker = true;
                    VfxRenderer.add(seam);
                }
                overhead(h.entity(), VfxTextures.SEALED_ICON, 0x9BE36A, duration);
            });
            case "black_flame" -> each(hits, (h, e) -> {
                for (int i = 0; i < (int) (14 * beauty); i++) {
                    VfxParticle f = ctx.particle(h.pos().add(randomDir(ctx).scale(0.3)), VfxTextures.FLAME_LICK, FxLook.VOID_BODY, false, 0.24f, ctx.life(12));
                    f.vy = 0.04;
                    f.emissive = false;
                    ctx.add(f, false);
                    if (i % 2 == 0) ctx.halo(f, 1.6f, 0.4f, 0x7B3FD1);
                }
                int silence = (int) h.applied("silence_ticks");
                if (silence > 0) HitFx.silenceCog(h.entity(), silence);
            });
            case "freezing_chain_lightning" -> {
                List<Vec3> pts = chainPoints(fx, casterTip);
                for (int i = 0; i + 1 < pts.size(); i++) {
                    Vec3 a = pts.get(i), b = pts.get(i + 1);
                    VfxEmitter.later(3 * i, () -> {
                        ctx.arc(a, b, 64, new int[]{0xFFFFFF, 0xBFF0FF, 0xBFF0FF}, 0.9f, 4);
                        for (int k = 0; k < 4; k++) {
                            Vec3 at = a.add(b.subtract(a).scale(ctx.geo.nextDouble()));
                            VfxParticle m = ctx.particle(at, VfxTextures.FROST_MOTE, FxLook.FROST, true, 0.06f, 30);
                            m.gravity = -0.002;
                            ctx.add(m, false);
                        }
                    });
                }
                each(hits, (h, e) -> HitFx.rootCrust(ctx, h.entity(), feet(h, e), width(e), 30, false));
            }
            case "permafrost" -> each(hits, (h, e) -> {
                int root = (int) h.applied("root_ticks");
                if (root > 0) HitFx.rootCrust(ctx, h.entity(), feet(h, e), width(e), root, true);
            });
            case "slow_bloom" -> {
                int n = (int) Math.max(8, 30 * beauty);
                for (int i = 0; i < n; i++) {
                    Vec3 at = ground(centre).add(flatDir(ctx).scale(radius * Math.sqrt(ctx.geo.nextDouble()))).add(0, 0.3, 0);
                    VfxParticle mist = ctx.particle(at, VfxTextures.STEAM_PUFF, new int[]{0xD8FFF0, 0xA8E8D0}, false, 0.5f, duration);
                    mist.alpha = 0.35f;
                    mist.emissive = false;
                    mist.sizeCurve = VfxParticle.SizeCurve.GROW;
                    ctx.add(mist, false);
                    if (i % 3 == 0) {
                        VfxParticle leaf = ctx.particle(at.add(0, 1.5, 0), VfxTextures.LEAF, new int[]{0xFFFFFF, 0xD8F6FF}, false, 0.08f, 60);
                        leaf.vy = -0.02;
                        leaf.rollSpeed = 0.1f;
                        leaf.emissive = false;
                        ctx.add(leaf, false);
                    }
                }
            }
            case "deep_freeze" -> each(hits, (h, e) -> {
                int root = (int) Math.max(h.applied("root_ticks"), 20);
                // a dark-blue crystal shell around the victim, perfectly still
                for (int i = 0; i < 10; i++) {
                    Vec3 d = randomDir(ctx);
                    VfxParticle s = ctx.particle(h.pos().add(d.multiply(width(e) * 0.7, height(e) * 0.5, width(e) * 0.7)), VfxTextures.ICE_SHARD,
                            new int[]{0x4C86C6, 0x2B4A7A}, false, 0.25f, root);
                    s.frame = i % 4;
                    s.alpha = 0.6f;
                    s.alphaCurve = VfxParticle.AlphaCurve.HARD;
                    s.emissive = false;
                    ctx.add(s, true);
                }
                int silence = (int) h.applied("silence_ticks");
                if (silence > 0) HitFx.silenceCog(h.entity(), silence);
            });
            case "magnetise" -> {
                // iron filings streaming along curved field lines into the target
                int n = (int) Math.max(10, 36 * beauty);
                for (int i = 0; i < n; i++) {
                    Vec3 from = centre.add(flatDir(ctx).scale(radius)).add(0, (ctx.geo.nextDouble() - 0.5), 0);
                    double bend = (ctx.geo.nextDouble() - 0.5) * 2;
                    VfxParticle p = ctx.particle(from, i % 3 == 0 ? VfxTextures.SPARK_STREAK : VfxTextures.PEBBLE,
                            new int[]{0xB0B4BA, 0x6E7278}, i % 3 == 0, 0.07f, 16);
                    p.frame = i % 4;
                    p.emissive = false;
                    Vec3 side = from.subtract(centre).cross(new Vec3(0, 1, 0)).normalize();
                    p.mover = q -> {
                        double t = FxMath.collapse(q.age / 16.0);
                        Vec3 now = from.add(centre.subtract(from).scale(t)).add(side.scale(Math.sin(t * Math.PI) * bend));
                        q.x = now.x;
                        q.y = now.y;
                        q.z = now.z;
                        q.vx = q.vy = q.vz = 0;
                    };
                    ctx.add(p, false);
                    if (ctx.beauty > 0 && i % 4 == 0) vanilla(ParticleTypes.CRIT, from);
                }
                ctx.ring(ground(centre), null, (float) radius, true, 0x9CC0FF, true, 10, 0.6f);
            }
            case "galvanise" -> each(hits, (h, e) -> HitFx.follow(h.entity(), duration, (ent, age) -> {
                if (age % 2 == 0) {
                    Vec3 leg = ent.position().add((ctx.deco.nextDouble() - 0.5) * ent.getBbWidth(), ctx.deco.nextDouble() * 0.8, (ctx.deco.nextDouble() - 0.5) * ent.getBbWidth());
                    VfxParticle s = ctx.particle(leg, VfxTextures.SPARK_STREAK, new int[]{0xFFFFFF, 0x9BE36A}, true, 0.07f, 5);
                    ctx.add(s, true);
                }
                if (age % 3 == 0 && ent.getDeltaMovement().horizontalDistanceSqr() > 0.01) {
                    VfxParticle streak = ctx.particle(HitFx.body(ent), VfxTextures.SOFT_DOT, new int[]{0xEAF2FF}, true, 0.5f, 6);
                    streak.alpha = 0.15f;
                    ctx.add(streak, false);
                }
            }));
            case "rift_arc" -> {
                List<Vec3> pts = chainPoints(fx, casterTip);
                for (int i = 0; i + 1 < pts.size(); i++) {
                    Vec3 a = pts.get(i), b = pts.get(i + 1);
                    VfxEmitter.later(3 * i, () -> {
                        ctx.arc(a, b, 48, FxLook.VOID, 0.9f, 4);
                        VfxParticle rift = ctx.particle(b, VfxTextures.RIFT, FxLook.VOID_BODY, false, 0.35f, 10);
                        rift.emissive = false;
                        ctx.add(rift, true);
                        VfxRibbon streak = new VfxRibbon(List.of(b, b.add(a.subtract(b).normalize().scale(0.8))), 0.06f, 6);
                        streak.ramp = FxLook.VOID_RIM;
                        VfxRenderer.add(streak);
                    });
                }
            }
            case "living_bulwark" -> each(hits, (h, e) -> {
                double shield = Math.max(h.applied("shield"), 1);
                HitFx.plates(ctx, h.entity(), shield, duration, 32, 0x6FBF4A);
            });
            case "crushing_gravity" -> each(hits, (h, e) -> {
                Vec3 feet = feet(h, e);
                for (int i = 0; i < (int) (18 * beauty); i++) {
                    Vec3 from = feet.add(0, 3, 0).add(flatDir(ctx).scale(1.2 * ctx.geo.nextDouble()));
                    HitFx.homing(ctx, FxLook.of("void", false), from, feet.add(0, 0.2, 0), 0.16f, 8);
                }
                BlockState under = under(feet);
                VfxEmitter.later(8, () -> {
                    for (int i = 0; i < 16; i++) {
                        Vec3 d = flatDir(ctx);
                        if (under != null) vanillaV(new BlockParticleOption(ParticleTypes.BLOCK, under), feet.add(0, 0.1, 0), d.scale(0.35));
                    }
                    ctx.ring(ground(feet), null, 1.6f, false, 0x2A0F4F, false, 5, 0.8f);
                });
            });
            case "life_drain" -> each(hits, (h, e) -> {
                if (casterTip == null) return;
                HitFx.tether(ctx, h.entity(), h.pos(), fx.caster(), casterTip, FxLook.DRAIN, 14);
                HitFx.tether(ctx, h.entity(), h.pos().add(0, 0.15, 0), fx.caster(), casterTip, FxLook.VOID_RIM, 14);
                for (int i = 0; i < 12; i++) {
                    double a0 = i * Math.PI / 6;
                    VfxParticle s = ctx.particle(h.pos(), VfxTextures.VOID_SWIRL, FxLook.VOID_BODY, false, 0.12f, 14);
                    s.emissive = false;
                    s.mover = q -> {
                        double t = q.age / 14.0, r = 0.9 * (1 - t), a = a0 + t * Math.PI * 3;
                        q.x = h.pos().x + Math.cos(a) * r;
                        q.y = h.pos().y + (t - 0.5) * 0.4;
                        q.z = h.pos().z + Math.sin(a) * r;
                        q.vx = q.vy = q.vz = 0;
                    };
                    ctx.add(s, false);
                }
            });
            case "thermal_shock" -> each(hits, (h, e) -> {
                ctx.flash(h.pos(), 1.8f, 0xFFFFFF, 0.8f, 3);
                ctx.ring(h.pos(), null, 1.6f, true, 0x8C2A12, false, 8, 0.9f);
                ctx.ring(h.pos(), null, 1.2f, false, 0xFFF6CF, true, 5, 0.6f);
            });
            case "shatter" -> each(hits, (h, e) -> {
                ctx.flash(h.pos(), Math.max(width(e), height(e)) * 1.2f, 0xFFFFFF, 0.7f, 3);
                for (int i = 0; i < 12; i++) {
                    Vec3 d = randomDir(ctx);
                    VfxParticle s = ctx.particle(h.pos().add(d.scale(0.3)), VfxTextures.ICE_SHARD, FxLook.FROST, false, 0.2f, 16);
                    s.frame = i % 4;
                    FxContext.velocity(s, d.scale(0.2));
                    s.gravity = -0.03;
                    s.drag = 0.9;
                    s.rollSpeed = 0.3f;
                    s.emissive = false;
                    ctx.add(s, true);
                }
            });
            case "static_lock" -> each(hits, (h, e) -> {
                int root = (int) Math.max(h.applied("root_ticks"), 10);
                int eid = h.entity();
                Vec3 feet = feet(h, e);
                long sub = ctx.geo.nextLong();
                // 4 arcs from the ground to the chest, re-struck every 10 ticks (2 Hz, under the no-strobe line)
                VfxRenderer.add(VfxEmitter.of(age -> {
                    if (age % 10 == 0) {
                        Entity ent = HitFx.entity(eid);
                        Vec3 chest = ent != null ? HitFx.body(ent).add(0, 0.2, 0) : h.pos();
                        Vec3 base = ent != null ? ent.position() : feet;
                        for (int k = 0; k < 4; k++) {
                            double a = k * Math.PI / 2 + age * 0.1;
                            Vec3 g = base.add(Math.cos(a) * 1.1, 0.02, Math.sin(a) * 1.1);
                            FxContext c2 = new FxContext((int) (sub + age * 7L + k), ctx.scale, ctx.beauty, false, 0);
                            c2.arc(g, chest, 64, FxLook.STORM, FxClient.flashesOn() ? 0.8f : 0.5f, 4);
                        }
                    }
                    return age < root;
                }));
            });
            case "quake" -> {
                // a ground ripple of debris travelling out over the radius
                Vec3 g = ground(centre);
                BlockState under = under(g);
                int rings = 5;
                for (int r = 1; r <= rings; r++) {
                    double rad = radius * r / rings;
                    int n = (int) Math.max(6, rad * 6 * beauty);
                    VfxEmitter.later(r * 2, () -> {
                        for (int i = 0; i < n; i++) {
                            double a = i * Math.PI * 2 / n;
                            Vec3 at = g.add(Math.cos(a) * rad, 0.1, Math.sin(a) * rad);
                            if (under != null) vanillaV(new BlockParticleOption(ParticleTypes.BLOCK, under), at, new Vec3(0, 0.25, 0));
                        }
                    });
                }
                ctx.ring(g, null, (float) radius, false, 0x8E7A5E, false, 10, 0.8f);
            }
            case "transfusion" -> {
                // a gold-green ribbon from the target to the most wounded ally (the real one, from hits[])
                if (hits.size() >= 2) {
                    Vec3 a = hits.get(0).pos(), b = hits.get(1).pos();
                    HitFx.tether(ctx, hits.get(0).entity(), a, hits.get(1).entity(), b, new int[]{0xF5B83D, 0x9BE36A}, 14);
                } else if (!hits.isEmpty()) {
                    ctx.flash(hits.get(0).pos(), 1.2f, 0xF5B83D, 0.4f, 8);
                }
            }
            case "singularity" -> {
                ctx.flash(centre, 0.5f, 0x7B3FD1, 0.9f, 20);
                VfxParticle core = ctx.particle(centre, VfxTextures.SOFT_DOT, new int[]{0x0B0614}, false, 0.45f, 24);
                core.alphaCurve = VfxParticle.AlphaCurve.HARD;
                core.emissive = false;
                ctx.add(core, true);
                ctx.ring(centre, new Vec3(0.2, 1, 0.1), 0.9f, false, 0xD4B5FF, true, 4, 0.8f);
                int n = (int) Math.max(10, 30 * beauty);
                for (int i = 0; i < n; i++) {
                    double a0 = ctx.geo.nextDouble() * Math.PI * 2, r0 = radius * (0.5 + 0.5 * ctx.geo.nextDouble());
                    VfxParticle s = ctx.particle(centre, VfxTextures.VOID_SWIRL, FxLook.VOID_BODY, false, 0.16f, 22);
                    s.emissive = false;
                    s.mover = q -> {
                        double t = q.age / 22.0, r = r0 * (1 - FxMath.collapse(t)), a = a0 + t * Math.PI * 4;
                        q.x = centre.x + Math.cos(a) * r;
                        q.y = centre.y + (1 - t) * 0.3 * Math.sin(a0 * 3);
                        q.z = centre.z + Math.sin(a) * r;
                        q.vx = q.vy = q.vz = 0;
                    };
                    ctx.add(s, false);
                }
                each(hits, (h, e) -> {
                    int silence = (int) h.applied("silence_ticks");
                    if (silence > 0) VfxEmitter.later(22, () -> HitFx.silenceCog(h.entity(), silence));
                });
            }
            default -> {
                // an unknown (datapack) reaction: both parents' colours in a burst
                for (FxImpact.Hit h : hits) ShapeFx.burst(ctx, ShapeFx.layers(fx.effect()), h.pos(), null);
            }
        }
        // primed reaction marks still show on victims that carry one
        for (FxImpact.Hit h : hits) {
            int mark = (int) h.applied("mark_ticks");
            if (mark > 0) HitFx.markPip(h.entity(), 0xE7B957, mark);
        }
    }

    // ---- helpers ----

    private interface HitAction {
        void run(FxImpact.Hit h, Entity e);
    }

    /** What a reaction leaves behind (docs/VFX-PASS2.md section 6): its ground mark and its own lingering motes. */
    private record Residue(VfxSprite decal, int decalRgb, VfxSprite mote, int moteRgb, double rise, int ticks) {
    }

    private static Residue residueOf(String id) {
        return switch (id) {
            case "thermal_shock" -> new Residue(null, 0, VfxTextures.STEAM_PUFF, 0xE6EEF2, 0.03, 30);
            case "blinding_steam" -> new Residue(VfxTextures.GROUND_GLOW, 0x9FC8E0, VfxTextures.GLINT, 0xE6EEF2, 0, 60);
            case "overload" -> new Residue(VfxTextures.SCORCH, 0xFFFFFF, VfxTextures.SPARK_STREAK, 0xFFC247, -0.02, 30);
            case "slag" -> new Residue(VfxTextures.SCORCH, 0xFFFFFF, VfxTextures.EMBER, 0xF2661B, -0.01, 60);
            case "cauterise" -> new Residue(null, 0, VfxTextures.SEALED_ICON, 0xF5B83D, 0.015, 30);
            case "black_flame" -> new Residue(VfxTextures.VOID_STAIN, 0xFFFFFF, VfxTextures.EMBER, 0x7B3FD1, 0.02, 60);
            case "shatter" -> new Residue(VfxTextures.FROST_SHEET, 0xFFFFFF, VfxTextures.GLINT, 0xD8F6FF, -0.02, 30);
            case "freezing_chain_lightning" -> new Residue(VfxTextures.LICHTENBERG, 0x9FDCFF, VfxTextures.ICE_SHARD, 0xD8F6FF, -0.02, 30);
            case "permafrost" -> new Residue(VfxTextures.FROST_SHEET, 0xD8D0C0, VfxTextures.FLAKE, 0xD8F6FF, 0, 80);
            case "slow_bloom" -> new Residue(VfxTextures.FROST_SHEET, 0xC8FFE0, VfxTextures.PETAL, 0xD8F6FF, 0.005, 120);
            case "deep_freeze" -> new Residue(VfxTextures.FROST_SHEET, 0x9CA8D8, VfxTextures.FLAKE, 0x9CC0FF, -0.005, 80);
            case "static_lock" -> new Residue(VfxTextures.LICHTENBERG, 0x9CC0FF, VfxTextures.SPARK_STREAK, 0x9CC0FF, 0.01, 40);
            case "magnetise" -> new Residue(VfxTextures.CRACK_WEB, 0x6B5236, VfxTextures.PEBBLE, 0xC9A266, -0.03, 30);
            case "galvanise" -> new Residue(null, 0, VfxTextures.GLINT, 0x9BE36A, 0.02, 20);
            case "rift_arc" -> new Residue(VfxTextures.VOID_STAIN, 0xFFFFFF, VfxTextures.VOID_SHARD, 0xD4B5FF, 0.01, 40);
            case "quake" -> new Residue(VfxTextures.CRACK_WEB, 0x6B5236, VfxTextures.SMOKE_PUFF, 0x8E7A5E, 0.01, 40);
            case "living_bulwark" -> new Residue(null, 0, VfxTextures.LEAF, 0x9BE36A, -0.008, 40);
            case "crushing_gravity" -> new Residue(VfxTextures.CRACK_WEB, 0x2A0F4F, VfxTextures.PEBBLE, 0x8E7A5E, -0.03, 30);
            case "transfusion" -> new Residue(null, 0, VfxTextures.LIFE_MOTE, 0xF5B83D, 0.02, 30);
            case "life_drain" -> new Residue(null, 0, VfxTextures.PETAL, 0x8E1B3A, -0.01, 40);
            case "singularity" -> new Residue(VfxTextures.VOID_STAIN, 0xFFFFFF, VfxTextures.FROST_MOTE, 0xD4B5FF, -0.01, 50);
            default -> null;
        };
    }

    private static void residue(FxContext ctx, String id, Vec3 centre, float radius) {
        Residue r = residueOf(id);
        if (r == null || ctx.beauty <= 0) return;
        if (id.equals("shatter") || id.equals("thermal_shock")) VfxClock.hitStop(2);
        VfxEmitter.later(6, () -> {
            Vec3 g = ground(centre);
            if (r.decal() != null) {
                VfxDecal d = VfxDecal.terrain(g, radius, r.decal(), r.decalRgb(), 25);
                d.alpha = 0.75f;
                d.holdTicks = r.ticks();
                d.fadeTicks = 20;
                d.edgeFade = true;
                ctx.add(d, false);
            }
            int n = (int) Math.max(3, 10 * ctx.beauty);
            for (int i = 0; i < n; i++) {
                double a = ctx.geo.nextDouble() * Math.PI * 2, d = radius * ctx.geo.nextDouble();
                VfxParticle p = ctx.particle(g.add(Math.cos(a) * d, 0.2 + ctx.geo.nextDouble() * 1.4, Math.sin(a) * d), r.mote(),
                        new int[]{r.moteRgb()}, false, 0.1f, ctx.life(Math.min(40, r.ticks())));
                p.vy = r.rise();
                p.emissive = true;
                p.bounce(g.y, 0.3);
                ctx.add(p, false);
            }
        });
    }

    private static void each(List<FxImpact.Hit> hits, HitAction a) {
        for (FxImpact.Hit h : hits) a.run(h, HitFx.entity(h.entity()));
    }

    private static List<Vec3> chainPoints(FxImpact fx, Vec3 casterTip) {
        List<Vec3> pts = new ArrayList<>();
        pts.add(casterTip != null && fx.depth() == 0 ? casterTip : fx.origin());
        for (FxImpact.Hit h : fx.hits()) pts.add(h.pos());
        return pts;
    }

    private static Vec3 feet(FxImpact.Hit h, Entity e) {
        return e != null ? e.position() : h.pos().subtract(0, 0.9, 0);
    }

    private static float width(Entity e) {
        return e != null ? e.getBbWidth() : 0.6f;
    }

    private static float height(Entity e) {
        return e != null ? e.getBbHeight() : 1.8f;
    }

    private static Vec3 ground(Vec3 at) {
        Vec3 g = FxContext.ground(at, 4);
        return g != null ? g : at;
    }

    private static BlockState under(Vec3 at) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        BlockState s = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
        return s.isAir() ? Blocks.DIRT.defaultBlockState() : s;
    }

    private static Vec3 flatDir(FxContext ctx) {
        double a = ctx.geo.nextDouble() * Math.PI * 2;
        return new Vec3(Math.cos(a), 0, Math.sin(a));
    }

    private static Vec3 randomDir(FxContext ctx) {
        double z = ctx.geo.nextDouble() * 2 - 1, a = ctx.geo.nextDouble() * Math.PI * 2, s = Math.sqrt(1 - z * z);
        return new Vec3(s * Math.cos(a), z, s * Math.sin(a));
    }

    private static Vec3 onBody(Entity e, FxContext ctx) {
        return HitFx.body(e).add((ctx.deco.nextDouble() - 0.5) * e.getBbWidth(), (ctx.deco.nextDouble() - 0.5) * e.getBbHeight(),
                (ctx.deco.nextDouble() - 0.5) * e.getBbWidth());
    }

    private static void vanilla(ParticleOptions p, Vec3 at) {
        vanillaV(p, at, Vec3.ZERO);
    }

    private static void vanillaV(ParticleOptions p, Vec3 at, Vec3 v) {
        var level = Minecraft.getInstance().level;
        if (level != null) level.addParticle(p, at.x, at.y, at.z, v.x, v.y, v.z);
    }

    /** An icon floating over the head for {@code ticks} (Cauterise's sealed cog). */
    private static void overhead(int entityId, VfxSprite sprite, int rgb, int ticks) {
        VfxParticle p = new VfxParticle(0, -1000, 0, ticks);
        p.sprite = sprite;
        p.ramp = new int[]{rgb};
        p.size = 0.15f;
        p.alphaCurve = VfxParticle.AlphaCurve.HARD;
        p.mover = q -> {
            Entity e = HitFx.entity(entityId);
            if (e == null || !e.isAlive()) {
                q.age = q.life;
                return;
            }
            q.x = e.getX();
            q.y = e.getY() + e.getBbHeight() + 0.4;
            q.z = e.getZ();
            q.vx = q.vy = q.vz = 0;
        };
        p.tell = true;
        VfxRenderer.add(p);
    }
}
