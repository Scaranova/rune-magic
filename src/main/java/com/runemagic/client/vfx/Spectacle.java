package com.runemagic.client.vfx;

import com.runemagic.client.ClientConfig;
import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.post.ScreenFx;
import com.runemagic.client.vfx.setpiece.SetPieces;
import com.runemagic.client.vfx.setpiece.Show;
import com.runemagic.vfx.FxImpact;
import com.runemagic.vfx.CastFx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The spectacle tier above massive, for the spells that get a cinematic: the biggest spells of the game.
 * This class is the common spine (docs/VFX-PASS2.md section 7): the sky darkens and circles assemble, the release,
 * layered shockwaves at the hit, the echo staged as the second beat, the aftermath. What makes each massive its own is
 * its set piece ({@link SetPieces}), which also feeds the camera and the screen filters. Everything is visual; the particles share one raised but enforced
 * budget per cast ({@link FxMath#SPECTACLE_BUDGET}), and the decals and ribbons have their own capped pools.
 */
public final class Spectacle {

    /** Sky: fades in over this many ticks, holds, fades out. */
    static final int SKY_IN = 20, SKY_HOLD = 110, SKY_OUT = 40;
    /** Full darkening within this distance of the caster, none beyond twice it. */
    static final double SKY_NEAR = 48;
    static final float SKY_DEPTH = 0.62f;

    private static Vec3 skyCentre;
    private static long skyStart = Long.MIN_VALUE;
    private static int skyRgb;
    /** How far the charge has darkened it, 0 to 1. */
    private static float skyLevel = 1;
    private static boolean skyHeld;
    private static long clientTicks;

    /** Each spectacle cast's show, by cast seed; entries expire by age. */
    private static final CastLedger<Show> casts = new CastLedger<>();
    /** A caster's latest cast: pillar, barrage and trap packets carry no cast seed. */
    private static final Map<Integer, Integer> latest = new HashMap<>();
    /** Events that arrived before their cast did (a barrage packet is sent while the spell is still being cast). */
    private static final List<Early> early = new ArrayList<>();
    /** Ticks a packet with no seed still belongs to its caster's cast. */
    private static final int RECENT = 600, EARLY = 5;

    private record Early(int caster, long at, FxStage kind, net.minecraft.network.protocol.common.custom.CustomPacketPayload packet,
                         Vec3 focus) {
    }

    private Spectacle() {
    }

    static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ViewportEvent.ComputeFogColor e) -> {
            float d = skyDarkness(e.getCamera().getPosition(), (float) e.getPartialTick());
            if (d <= 0) return;
            Vec3 c = tint(new Vec3(e.getRed(), e.getGreen(), e.getBlue()), d);
            e.setRed((float) c.x);
            e.setGreen((float) c.y);
            e.setBlue((float) c.z);
        });
    }

    static void tick() {
        clientTicks++;
        casts.expire(clientTicks);
        early.removeIf(e -> clientTicks - e.at > EARLY);
    }

    // ---- the sky ----

    /** How dark the sky is now for a camera at {@code camera}, 0 (untouched) to {@link #SKY_DEPTH}. */
    public static float skyDarkness(Vec3 camera, float partial) {
        if (skyCentre == null || camera == null) return 0;
        double t = clientTicks - skyStart + partial;
        if (t < 0 || t > SKY_IN + SKY_HOLD + SKY_OUT) return 0;
        double env = t < SKY_IN ? FxMath.smooth(t / SKY_IN) : t < SKY_IN + SKY_HOLD ? 1 : 1 - FxMath.smooth((t - SKY_IN - SKY_HOLD) / SKY_OUT);
        double d = camera.distanceTo(skyCentre);
        double near = d <= SKY_NEAR ? 1 : Math.max(0, 1 - (d - SKY_NEAR) / SKY_NEAR);
        return (float) (SKY_DEPTH * skyLevel * env * near);
    }

    /** {@code colour} (r, g, b in 0..1) darkened toward the spell's tint. */
    public static Vec3 tint(Vec3 colour, float darkness) {
        if (darkness <= 0) return colour;
        double r = (skyRgb >> 16 & 255) / 255.0, g = (skyRgb >> 8 & 255) / 255.0, b = (skyRgb & 255) / 255.0;
        return new Vec3(colour.x + (r - colour.x) * darkness, colour.y + (g - colour.y) * darkness, colour.z + (b - colour.z) * darkness);
    }

    static int skyTint(String element) {
        return switch (element) {
            case "fire" -> 0x3A1206;
            case "frost" -> 0x0A1A30;
            case "storm" -> 0x12122C;
            case "earth" -> 0x2A1E12;
            case "life" -> 0x0C2412;
            case "void" -> 0x14061E;
            case "blood" -> 0x2A0408;
            default -> 0x2A1C08;
        };
    }

    static int tintOf(String element) {
        return switch (element) {
            case "fire" -> 0xFF7A1E;
            case "frost" -> 0x9FDcFF;
            case "storm" -> 0xB8B4FF;
            case "earth" -> 0xC89A5A;
            case "life" -> 0x7CFF8A;
            case "void" -> 0xB070FF;
            default -> 0xFFC247;
        };
    }

    // ---- called by the phases ----

    /** Every tick of a set piece's charge, {@code progress} 0 to 1; its circles are {@link ChargeShow}'s. */
    static void onHold(net.minecraft.world.entity.player.Player player, String id, float progress, boolean fresh) {
        String element = SetPieces.element(id, "");
        int rgb = Show.tone(element).rgb();
        ScreenFx.charge(progress, rgb, FxClient.holdSource(player.getId(), 3));
        // before the server has said whom the caster could harm, the sky changes for the caster only
        if (!local(player.getId())) return;
        if (fresh) CinematicDirector.script(SetPieces.name(id), rgb);
        skyHold(player.position(), element, progress);
    }

    /** The sky darkens with a massive charge, {@code level} 0 to 1, and stays so for as long as it is held. */
    static void skyHold(Vec3 centre, String element, float level) {
        if (!ClientConfig.SPECTACLE_SKY.get()) return;
        skyCentre = centre;
        skyStart = clientTicks - SKY_IN;
        skyRgb = skyTint(element);
        skyLevel = (float) FxMath.smooth(level);
        skyHeld = true;
    }

    /** The charge is over: the sky clears from where it was, unless the cast darkens it again at once. */
    static void skyRelease() {
        if (!skyHeld) return;
        skyHeld = false;
        skyStart = clientTicks - SKY_IN - SKY_HOLD;
    }

    /** The sky of the cast itself, going on from what the charge left. */
    private static void skyCast(Vec3 centre, String element) {
        float now = skyCentre == null || clientTicks - skyStart != SKY_IN + SKY_HOLD ? 0 : skyLevel;
        skyCentre = centre;
        // where smoothstep stands at the level already reached
        skyStart = clientTicks - Math.round(SKY_IN * (0.5 - Math.sin(Math.asin(1 - 2 * now) / 3)));
        skyRgb = skyTint(element);
        skyLevel = 1;
    }

    /**
     * @param darkenSky the server's shake decision (false for players the caster could harm: never darken their view)
     */
    static void onCast(CastFx fx, Vec3 feet, boolean darkenSky, double beauty) {
        String id = SetPieces.match(fx.cells());
        String element = SetPieces.element(id, element(fx));
        boolean cw = fx.cells().stream().anyMatch(c -> c.cw() && c.piece().endsWith(":" + element));
        FxContext ctx = new FxContext(fx.seed() ^ 0x51EC7A, CastFx.MASSIVE, beauty, true, FxMath.SPECTACLE_BUDGET);
        ctx.pools = new FxPools(3);
        boolean sky = darkenSky && ClientConfig.SPECTACLE_SKY.get();
        Show s = new Show(fx.seed(), fx.caster(), fx.force(), id, element, cw, feet, fx.look(), sky, ctx, clientTicks);
        casts.put(fx.seed(), s, clientTicks);
        latest.put(fx.caster(), fx.seed());
        // the bright spells light the sky themselves
        if (sky && !element.equals("life") && !"sunfall".equals(SetPieces.name(id))) {
            skyCast(feet, element);
        }
        Vec3 wand = feet.add(0, 1.4, 0).add(s.aim);
        ScreenFx.release(element, s.tone.rgb(), wand.add(s.aim.scale(8)), s.source());
        if (s.local) {
            CinematicDirector.script(SetPieces.name(id), s.tone.rgb());
            CinematicDirector.ride(() -> ridden(feet, fx.caster()));
        }
        FxSound.play("minecraft:block.conduit.activate", feet, 2.5f, 0.6f);
        FxSound.play("minecraft:block.respawn_anchor.charge", feet, 2f, 0.5f);
        // tells only (minimal quality, others' spells turned off): no decoration at all
        if (beauty > 0) {
            // the release: a flash frame at the wand and a ring thrown back off it
            s.flash(wand, 3.5, s.tone.hot(), 0.9, 4);
            s.ribbon(Show.spiral(wand.subtract(s.aim.scale(0.6)), 0.3, 3.2, 0, 0, 1, 0), 0.25, 8, 0xFFFFFF, s.tone.rgb());
            s.wave(feet, 7, s.tone.rgb(), 10, 0);
            SetPieces.cast(s);
        }
        for (Early e : List.copyOf(early)) {
            if (e.caster == fx.caster()) {
                early.remove(e);
                onStage(e.kind, e.packet, e.focus);
            }
        }
    }

    /** The shell or drone the camera may ride: the newest of the caster's near where they cast. */
    private static Vec3 ridden(Vec3 feet, int caster) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        var found = level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
                new net.minecraft.world.phys.AABB(feet, feet).inflate(48),
                e -> e instanceof com.runemagic.ShellEntity || e instanceof com.runemagic.DroneEntity);
        return found.isEmpty() ? null : found.get(found.size() - 1).position();
    }

    /**
     * Every server event after a cast, unfiltered: the packet is the record named by {@code kind}. Pillar, barrage,
     * Zenith and trap packets carry no cast seed: they are matched by caster id and recency.
     */
    public static void onStage(FxStage kind, net.minecraft.network.protocol.common.custom.CustomPacketPayload packet,
                               Vec3 focus) {
        if (packet instanceof FxImpact fx) {
            Show s = casts.get(fx.seed() - fx.hop());
            if (s != null && fx.reaction().isEmpty()) impact(s, fx, focus);
        } else if (packet instanceof com.runemagic.vfx.FxPillar p) {
            Show s = recent(p.caster(), kind, packet, focus);
            if (s == null) return;
            double size = p.height() * 0.5 + p.radius() * 2;
            s.beat("tell", p.centre(), size, 0);
            s.beat("fire", p.centre(), size, p.delayTicks());
            VfxEmitter.later(Math.max(1, p.delayTicks()), () -> {
                ScreenFx.impact(s.element, "pillar", s.tone.rgb(), p.centre(), false, s.source());
                BlastFx.play(s.element, "pillar", s.tone.rgb(), p.centre().add(0, 0.6, 0), p.radius() * 2, 1, s.source());
                if (p.upliftMain()) CameraShake.rumble(0.35f, p.centre(), 32, s.source());
            });
        } else if (packet instanceof com.runemagic.vfx.FxBarrage b) {
            Show s = recent(b.caster(), kind, packet, focus);
            if (s == null || b.landings().isEmpty()) return;
            List<Integer> t = b.impactTicks();
            int first = t.isEmpty() ? 0 : t.get(0), last = t.isEmpty() ? 0 : t.get(t.size() - 1);
            double size = b.radius() + 3;
            s.shellsUntil = clientTicks + last + 4;
            s.beat("lock", b.centre(), size, 0);
            s.beat("shell1", b.landings().get(0), 4, first);
            s.beat("land", b.landings().get(0), 4, first);
            s.beat("last", b.landings().get(b.landings().size() - 1), size, last);
            if (s.ctx.beauty > 0) SetPieces.barrage(s, b);
        }
    }

    private static Show recent(int caster, FxStage kind, net.minecraft.network.protocol.common.custom.CustomPacketPayload packet,
                               Vec3 focus) {
        Integer seed = latest.get(caster);
        Show s = seed == null ? null : casts.get(seed);
        if (s != null && clientTicks - s.born <= RECENT) return s;
        if (early.size() < 16 && early.stream().noneMatch(e -> e.packet == packet)) {
            early.add(new Early(caster, clientTicks, kind, packet, focus));
        }
        return null;
    }

    // ---- the impact ----

    /**
     * The first hit of a spectacle cast gets the full show; the first one a while later (the echo, a delayed stage) is
     * staged as the second beat; the others (a barrage's shells, triggers) a small ring and flash, at most six.
     */
    private static void impact(Show s, FxImpact fx, Vec3 at) {
        int shown = casts.shown(s.seed);
        if (s.ctx.beauty <= 0) {
            // tells only: the sounds, none of the rings, cracks or set piece
            if (shown == 1) impactSounds(at);
            else if (shown <= 7) FxSound.play("minecraft:entity.generic.explode", at, 3f, 0.55f);
            return;
        }
        var stats = fx.effect().stats();
        double radius = Math.max(stats.getOrDefault("radius", 3.0), stats.getOrDefault("range", 0.0) * 0.4);
        String shape = fx.effect().shape().substring(fx.effect().shape().indexOf(':') + 1);
        Vec3 g = s.on(at);
        if (s.firstImpact < 0) {
            s.firstImpact = clientTicks;
            s.focus = at;
            s.radius = Math.min(14, radius);
            s.hits = fx.hits().stream().map(FxImpact.Hit::pos).toList();
            s.beat("quiet", at, radius, 0);
            s.beat("land", at, radius, 0);
            if (!s.hits.isEmpty()) s.beat("victim", s.hits.get(0), 2, 0);
            int delay = (int) Math.round(stats.getOrDefault(com.runemagic.vfx.FxEffect.DELAY_STAT, 0.0));
            if (delay > 0) s.beat("burst", at, radius, delay);
            if (stats.getOrDefault("echo_strength", 0.0) > 0) {
                s.beat("echo", at, radius, (int) Math.round(stats.getOrDefault("echo_delay_ticks", 15.0)));
            }
            shockwaves(s, g, s.radius);
            impactSounds(at);
            ScreenFx.impact(s.element, shape, s.tone.rgb(), at, false, s.source());
            if (FxClient.explodes(shape, fx)) BlastFx.play(s.element, shape, s.tone.rgb(), at, s.radius, 1, s.source());
            SetPieces.impact(s, at);
            aftermath(s.ctx, g, s.element, s.radius, new Random(s.seed));
        } else if (s.impacts == 0 && clientTicks - s.firstImpact >= 8 && clientTicks > s.shellsUntil) {
            s.impacts = 1;
            if (!fx.hits().isEmpty()) s.hits = fx.hits().stream().map(FxImpact.Hit::pos).toList();
            s.beat("burst", at, radius, 0);
            s.beat("echo", at, radius, 0);
            ScreenFx.impact(s.element, shape, s.tone.rgb(), at, true, s.source());
            if (FxClient.explodes(shape, fx)) BlastFx.play(s.element, shape, s.tone.rgb(), at, radius, 0.8f, s.source());
            FxSound.play("minecraft:entity.generic.explode", at, 4f, 0.5f);
            s.wave(g, 14 + s.radius, s.tone.rgb(), 16, 0);
            SetPieces.echo(s, at);
        } else if (shown <= 8) {
            s.wave(g, 6 + radius, s.tone.rgb(), 14, 0);
            // Several impacts may share a tick. Keep the primary flash ahead of the satellites.
            s.flash(at.add(0, 1, 0), 5, s.tone.rgb(), 0.42 / Math.sqrt(shown), 5);
            FxSound.play("minecraft:entity.generic.explode", at, 3f, 0.55f);
        }
    }

    /** P5 of the spine: shockwave rings running out tens of blocks, the seal, the light on the ground. */
    private static void shockwaves(Show s, Vec3 g, double radius) {
        int tint = s.tone.rgb();
        float[] radii = {(float) (10 + radius), (float) (18 + radius * 1.5), (float) (28 + radius * 2)};
        for (int i = 0; i < radii.length; i++) s.wave(g, radii[i], mix(tint, 0xFFFFFF, 0.3f), 14 + 2 * i, 4 * i);
        s.flash(g.add(0, 1.5, 0), 8, s.tone.hot(), 0.66, 3);
        s.flash(g.add(0, 1.5, 0), 8, tint, 0.52, 10);
        VfxDecal seal = spectacle(VfxDecal.flat(g.add(0, 0.08, 0), (float) (5 + radius), VfxTextures.GROUND_CIRCLE, 0xFFFFFF), 6, 50, 30);
        seal.curve = VfxDecal.Curve.BURST;
        seal.scaleFrom = 1.6f;
        seal.spin = s.cw ? -1.2f : 1.2f;
        s.ctx.add(seal, false);
        VfxDecal light = spectacle(VfxDecal.flat(g.add(0, 0.1, 0), (float) (8 + radius), VfxTextures.GROUND_GLOW, tint), 4, 40, 40);
        light.additive = true;
        light.alpha = 0.36f;
        s.ctx.add(light, false);
        if (s.element.equals("earth") || s.element.equals("fire")) cracks(s.ctx, g, tint, 10 + radius);
    }

    /** The first impact's sound: a deep bass hit under a layered boom. */
    private static void impactSounds(Vec3 focus) {
        FxSound.play("minecraft:entity.warden.sonic_boom", focus, 4f, 0.5f);
        FxSound.play("minecraft:entity.generic.explode", focus, 4f, 0.5f);
        FxSound.play("minecraft:item.mace.smash_ground_heavy", focus, 3f, 0.5f);
        VfxEmitter.later(3, () -> FxSound.play("minecraft:entity.lightning_bolt.thunder", focus, 3f, 0.6f));
        VfxEmitter.later(10, () -> FxSound.play("minecraft:block.beacon.deactivate", focus, 2f, 0.5f));
    }

    private static VfxDecal spectacle(VfxDecal d, int pop, int hold, int fade) {
        d.spectacle = true;
        d.popTicks = pop;
        d.holdTicks = hold;
        d.fadeTicks = fade;
        return d;
    }

    private static VfxRibbon ribbon(List<Vec3> points, float width, int life, int[] ramp, float alpha, boolean additive) {
        VfxRibbon r = new VfxRibbon(points, width, life);
        r.spectacle = true;
        r.ramp = ramp;
        r.alpha = alpha;
        r.additive = additive;
        r.growTicks = 3;
        r.fadeTicks = Math.max(3, life / 4);
        return r;
    }

    /** Ground cracks running out from the impact: dark jagged lines with the spell's glow in them. Visual only. */
    private static void cracks(FxContext ctx, Vec3 g, int tint, double length) {
        Random rnd = new Random(ctx.seed ^ 0xC4AC);
        int branches = 11;
        for (int b = 0; b < branches; b++) {
            double a = (b + rnd.nextDouble() * 0.6) / branches * Math.PI * 2;
            double len = length * (0.55 + 0.45 * rnd.nextDouble());
            List<Vec3> pts = new ArrayList<>();
            Vec3 p = g.add(0, 0.06, 0);
            pts.add(p);
            int steps = 7;
            for (int s = 1; s <= steps; s++) {
                double aa = a + (rnd.nextDouble() - 0.5) * 0.7;
                Vec3 next = p.add(Math.cos(aa) * len / steps, 0, Math.sin(aa) * len / steps);
                Vec3 on = FxContext.ground(next.add(0, 1.5, 0), 4);
                p = on != null ? on.add(0, 0.04, 0) : next;
                pts.add(p);
            }
            int delay = b % 3;
            List<Vec3> line = List.copyOf(pts);
            VfxEmitter.later(delay, () -> {
                VfxRenderer.add(ribbon(line, 0.42f, 150, new int[]{0x1A120C}, 0.9f, false));
                VfxRenderer.add(ribbon(line, 0.16f, 110, new int[]{0xFFFFFF, tint, tint}, 0.9f, true));
            });
        }
    }

    /** What lingers: embers, frost mist, sparks, dust, motes or a void haze, for about five seconds. */
    private static void aftermath(FxContext ctx, Vec3 g, String element, double radius, Random rnd) {
        double area = 8 + radius;
        VfxRenderer.add(VfxEmitter.of(age -> {
            if (age < 10) return true;
            int n = age < 60 ? 6 : 3;
            for (int i = 0; i < n; i++) {
                double a = ctx.geo.nextDouble() * Math.PI * 2, r = Math.sqrt(ctx.geo.nextDouble()) * area;
                Vec3 at = g.add(Math.cos(a) * r, 0.2 + ctx.geo.nextDouble() * 1.5, Math.sin(a) * r);
                VfxParticle p = switch (element) {
                    case "fire" -> {
                        VfxParticle e = ctx.particle(at, VfxTextures.EMBER, new int[]{0xFFE080, 0xFF6A10, 0x501000}, true, 0.18f, 50);
                        FxContext.velocity(e, new Vec3(ctx.geo.nextGaussian() * 0.02, 0.06 + ctx.geo.nextDouble() * 0.06, ctx.geo.nextGaussian() * 0.02));
                        yield e;
                    }
                    case "frost" -> {
                        VfxParticle m = ctx.particle(at, VfxTextures.STEAM_PUFF, new int[]{0xF0FAFF, 0xC8E8FF}, false, 1.6f, 60);
                        m.alpha = 0.35f;
                        FxContext.velocity(m, new Vec3(ctx.geo.nextGaussian() * 0.01, 0.005, ctx.geo.nextGaussian() * 0.01));
                        yield m;
                    }
                    case "storm" -> {
                        VfxParticle s = ctx.particle(at, VfxTextures.SPARK_STREAK, new int[]{0xFFFFFF, 0xB8B4FF}, true, 0.15f, 8);
                        s.flicker = true;
                        yield s;
                    }
                    case "life" -> {
                        VfxParticle l = ctx.particle(at, VfxTextures.LIFE_MOTE, new int[]{0xE0FFE0, 0x7CFF8A}, true, 0.16f, 50);
                        FxContext.velocity(l, new Vec3(0, 0.03, 0));
                        yield l;
                    }
                    case "blood" -> {
                        VfxParticle b = ctx.particle(at, VfxTextures.PETAL, new int[]{0xE02838, 0x500008}, false, 0.25f, 50);
                        FxContext.velocity(b, new Vec3(ctx.geo.nextGaussian() * 0.02, -0.02, ctx.geo.nextGaussian() * 0.02));
                        yield b;
                    }
                    case "void" -> {
                        VfxParticle v = ctx.particle(at, VfxTextures.VOID_SWIRL, new int[]{0x6030A0, 0x14061E}, false, 0.9f, 40);
                        v.alpha = 0.6f;
                        yield v;
                    }
                    default -> {
                        VfxParticle d = ctx.particle(at, VfxTextures.SMOKE_PUFF, new int[]{0x8A7A68, 0x4A4038}, false, 1.4f, 60);
                        d.alpha = 0.5f;
                        FxContext.velocity(d, new Vec3(0, 0.02, 0));
                        yield d;
                    }
                };
                if (!ctx.add(p, false)) return false;
            }
            return age < 110;
        }));
        // smoke over everything for the first two seconds
        if (!element.equals("frost") && !element.equals("life")) {
            VfxRenderer.add(VfxEmitter.of(age -> {
                for (int i = 0; i < 3; i++) {
                    double a = ctx.geo.nextDouble() * Math.PI * 2, r = ctx.geo.nextDouble() * area * 0.6;
                    VfxParticle s = ctx.particle(g.add(Math.cos(a) * r, 0.5, Math.sin(a) * r), VfxTextures.SMOKE_PUFF,
                            new int[]{0x3A3430, 0x6A625A}, false, 2.2f, 70);
                    s.alpha = 0.55f;
                    FxContext.velocity(s, new Vec3(0, 0.06, 0));
                    if (!ctx.add(s, false)) return false;
                }
                return age < 40;
            }));
        }
    }

    private static int mix(int a, int b, float t) {
        int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    /** The commonest element among a cast's runes (the spell's look), or "" for none. */
    static String element(CastFx fx) {
        return fx.element();
    }

    static boolean local(int entityId) {
        var p = Minecraft.getInstance().player;
        return p != null && p.getId() == entityId;
    }
}
