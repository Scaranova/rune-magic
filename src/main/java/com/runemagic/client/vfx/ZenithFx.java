package com.runemagic.client.vfx;

import com.runemagic.ShellEntity;
import com.runemagic.vfx.FxZenith;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Zenith. At the tell a brass gear glyph opens flat in the air at the sky
 * point, with a counter-turning inner ring in the element's colour and a four-pointed glint: the warning that something
 * comes from above. When the delay is over, either a shell leaves the sky point (an artillery wand) and is trailed down
 * with a falling whistle, or a beam strikes down onto the target, white-hot inside a rim of the element's colour.
 */
public final class ZenithFx {

    private static final int BRASS = 0xFFC247, SPARK = 0xFFE6A0, SMOKE = 0x6E655C;
    /** Ticks after the delay in which the shell may still show up, before the strike is drawn as a beam. */
    private static final int SHELL_WAIT = 2;
    /** Longest a shell is trailed. */
    private static final int TRAIL_MAX = 200;

    /** Debug (screenshots): tells received, beams drawn, shells trailed. */
    public static int debugTells, debugBeams, debugShells;

    /** The sky glyphs now open, by sky point. */
    private static final Map<Vec3, Glyph> OPEN = new HashMap<>();

    private static final class Glyph {
        final Object level;
        final long born;
        long until;
        final List<VfxDecal> discs;

        Glyph(Object level, long born, long until, List<VfxDecal> discs) {
            this.level = level;
            this.born = born;
            this.until = until;
            this.discs = discs;
        }
    }

    private ZenithFx() {
    }

    public static void start(FxZenith p) {
        Spectacle.onStage(FxStage.ZENITH, p, p.target());
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        debugTells++;
        FxLook look = FxLook.of(p.element(), p.cw());
        int tint = look.tint();
        double beauty = FxClient.barrageBeauty(p.caster(), p.sky());
        FxContext ctx = new FxContext(p.sky().hashCode() ^ p.target().hashCode() ^ p.caster(), p.scale(), beauty, true,
                FxMath.BUDGET[p.scale()]);
        int delay = Math.max(1, p.delayTicks());
        glyph(p, ctx, tint);
        var followed = p.follow() < 0 ? null : mc.level.getEntity(p.follow());
        // where the strike comes down relative to the followed creature (a split side copy lands beside it)
        Vec3 off = followed == null ? Vec3.ZERO : p.target().subtract(followed.getBoundingBox().getCenter());
        if (followed == null) {
            mark(p.target(), tint, delay);
        } else {
            VfxRenderer.add(VfxEmitter.of(age -> {
                if (age % 2 == 0) mark(end(p, off), tint, 2);
                return age < delay - 1;
            }));
        }
        VfxEmitter.later(delay, () -> strike(p, ctx, look, tint, off, 0));
    }

    /** Where the strike comes down now: the followed creature's middle, as far as the blocks let it. */
    private static Vec3 end(FxZenith p, Vec3 off) {
        var level = Minecraft.getInstance().level;
        var followed = level == null || p.follow() < 0 ? null : level.getEntity(p.follow());
        if (followed == null || !followed.isAlive()) return p.target();
        Vec3 at = followed.getBoundingBox().getCenter().add(off);
        if (at.distanceTo(p.target()) > 8) return p.target();
        return level.clip(new ClipContext(p.sky(), at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, followed)).getLocation();
    }

    /** A marker where it comes down, closing in until the strike. */
    private static void mark(Vec3 target, int tint, int ticks) {
        Vec3 g = FxContext.ground(target.add(0, 0.5, 0), 6);
        Vec3 at = (g != null ? g : target).add(0, 0.04, 0);
        VfxDecal mark = VfxDecal.flat(at, 1.6f, VfxTextures.SHOCKWAVE_RING, tint);
        mark.curve = VfxDecal.Curve.COLLAPSE;
        mark.scaleFrom = ticks > 2 ? 0.3f : 1f;
        mark.popTicks = Math.max(2, ticks);
        mark.holdTicks = 0;
        mark.fadeTicks = ticks > 2 ? 3 : 1;
        mark.additive = true;
        mark.tell = true;
        VfxRenderer.add(mark);
    }

    // ---- the sky point opens ----

    private static void glyph(FxZenith p, FxContext ctx, int tint) {
        Vec3 sky = p.sky();
        int hold = p.delayTicks() + 6;
        // one glyph and sound per sky point: further strikes from it (Split, Echo) only hold it open longer
        var level = Minecraft.getInstance().level;
        long now = level.getGameTime();
        OPEN.values().removeIf(o -> o.level != level || now > o.until);
        Glyph open = OPEN.get(sky);
        if (open != null) {
            int longer = (int) (now - open.born) + hold;
            for (VfxDecal d : open.discs) d.holdTicks = Math.max(d.holdTicks, longer);
            open.until = Math.max(open.until, now + hold);
            return;
        }
        float r = 2.6f + 0.7f * p.scale();
        // the disc leans toward the caster so it reads as a gear from the ground, not as a flat sliver
        var owner = Minecraft.getInstance().level.getEntity(p.caster());
        Vec3 eye = owner != null ? owner.getEyePosition() : p.target();
        Vec3 n = eye.subtract(sky).normalize().add(0, -0.6, 0).normalize();
        Vec3 u = n.cross(new Vec3(0, 1, 0));
        u = u.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : u.normalize();
        Vec3 v = u.cross(n).normalize();
        OPEN.put(sky, new Glyph(level, now, now + hold, List.of(
                disc(sky, u, v, r, VfxTextures.GLYPH_BRASS, 0xFFFFFF, 3f, hold, false, 1f),
                disc(sky.add(n.scale(0.05)), u, v, r * 0.5f, VfxTextures.GLYPH_INNER, tint, -5f, hold, true, 1f),
                disc(sky.subtract(n.scale(0.1)), u, v, r * 1.35f, VfxTextures.GROUND_GLOW, BRASS, 0f, hold, true, 0.35f))));
        // the glint: a short bright point and a thin four-pointed star in the gear's plane
        ctx.flash(sky, r * 0.55f, SPARK, 0.9f, 5);
        ray(sky.subtract(u.scale(r * 1.25)), sky.add(u.scale(r * 1.25)), 0.09f);
        ray(sky.subtract(v.scale(r * 1.25)), sky.add(v.scale(r * 1.25)), 0.09f);
        FxSound.play("minecraft:block.amethyst_block.resonate", sky, 2.5f, 1.4f);
        FxSound.play("minecraft:block.beacon.power_select", p.target(), 1.6f, 1.8f);
    }

    private static VfxDecal disc(Vec3 at, Vec3 u, Vec3 v, float half, VfxSprite sprite, int rgb, float spin, int hold,
                             boolean additive, float alpha) {
        VfxDecal d = new VfxDecal(at, u, v, half, sprite, rgb);
        d.spin = spin;
        d.popTicks = 4;
        d.holdTicks = hold;
        d.fadeTicks = 8;
        d.additive = additive;
        d.alpha = alpha;
        d.tell = true;
        VfxRenderer.add(d);
        return d;
    }

    private static void ray(Vec3 a, Vec3 b, float width) {
        VfxRibbon r = new VfxRibbon(List.of(a, a.lerp(b, 0.5), b), width, 9);
        r.ramp = new int[]{0xFFFFFF, SPARK, BRASS};
        r.growTicks = 2;
        r.fadeTicks = 6;
        VfxRenderer.add(r);
    }

    // ---- the strike: a shell or a beam ----

    private static void strike(FxZenith p, FxContext ctx, FxLook look, int tint, Vec3 off, int waited) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!p.shell()) {
            beam(p, ctx, look, tint, end(p, off));
            return;
        }
        List<ShellEntity> shells = mc.level.getEntitiesOfClass(ShellEntity.class, new AABB(p.sky(), p.sky()).inflate(2.5),
                s -> s.tickCount <= SHELL_WAIT + 2);
        if (!shells.isEmpty()) {
            ShellEntity nearest = shells.get(0);
            for (ShellEntity s : shells) if (s.tickCount < nearest.tickCount) nearest = s;
            trail(p, ctx, nearest, tint);
        } else if (waited < SHELL_WAIT) {
            VfxEmitter.later(1, () -> strike(p, ctx, look, tint, off, waited + 1));
        }
    }

    private static void beam(FxZenith p, FxContext ctx, FxLook look, int tint, Vec3 to) {
        debugBeams++;
        Vec3 sky = p.sky();
        boolean massive = p.scale() == 2;
        float w = massive ? 1.9f : 1.15f;
        boolean storm = FxLook.path(p.element()).equals("storm");
        // Both strands share the same endpoints and the same kink at each joint.
        List<Vec3> path = storm ? FxGeom.arc(sky, to, 9, 0.045, ctx.deco) : List.of(sky, sky.lerp(to, 0.5), to);
        VfxRibbon rim = new VfxRibbon(path, w * (storm ? 0.88f : 1.5f), 14);
        rim.tiled(VfxTextures.BEAM_GLOW, 0.25f, 0.2f);
        rim.ramp = new int[]{tint, look.coreRamp()[look.coreRamp().length - 1]};
        rim.alpha = 0.45f;
        rim.growTicks = 2;
        rim.fadeTicks = 8;
        if (storm) {
            rim.ramp = new int[]{FxLook.STORM[2], FxLook.STORM[3]};
            rim.alpha = 0.38f;
            ctx.add(rim, false);
        } else {
            VfxRenderer.add(rim);
        }
        VfxRibbon core = new VfxRibbon(path, w * (storm ? 0.21f : 0.35f), 11);
        core.tiled(VfxTextures.BEAM_CORE, 0.3f, 0.35f);
        core.ramp = new int[]{0xFFFFFF, look.coreRamp()[0], tint};
        core.alpha = 0.75f;
        core.growTicks = 2;
        core.fadeTicks = 7;
        if (storm) {
            core.taper(1, 0.6f);
            core.onTick = r -> {
                if (r.age == 3) rim.points = r.points = FxGeom.arc(sky, to, 9, 0.026, ctx.deco);
            };
            ctx.add(core, true);
            ctx.flash(to, w * 1.6f, tint, 0.63f, 5);
        } else {
            VfxRenderer.add(core);
            ctx.flash(to, w * 2.8f, tint, 0.9f, 7);
            ctx.flash(to, w * 1.0f, look.coreRamp()[0], 0.6f, 4);
        }
        ctx.flash(sky, w * 2.4f, tint, 0.85f, 6);
        Vec3 g = FxContext.ground(to.add(0, 0.5, 0), 4);
        if (g != null) {
            ctx.ring(g.add(0, 0.05, 0), null, massive ? 7f : 3.8f, false, tint, true, 10, 0.9f);
            ctx.groundGlow(g, massive ? 4f : 2.4f, tint, 0.7f, 14, look.dark());
        }
        int n = ctx.count(14, 1);
        for (int i = 0; i < n; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, s = 0.1 + 0.18 * ctx.geo.nextDouble();
            VfxParticle sp = ctx.particle(to, VfxTextures.SPARK_STREAK, new int[]{0xFFFFFF, tint}, true, 0.22f, ctx.life(16));
            FxContext.velocity(sp, new Vec3(Math.cos(a) * s, 0.1 + 0.2 * ctx.geo.nextDouble(), Math.sin(a) * s));
            sp.gravity = 0.025;
            sp.drag = 0.92;
            ctx.add(sp, false);
        }
        FxSound.play("minecraft:item.trident.thunder", to, 2.5f, 1.5f);
        FxSound.play("minecraft:entity.generic.explode", to, 2.5f, 0.8f);
        shake(p, to, massive ? 0.8 : 0.35);
    }

    /** A shell falling from the sky point: a hot streak with a smoke trail, and a whistle that rises as it comes. */
    private static void trail(FxZenith p, FxContext ctx, ShellEntity shell, int tint) {
        debugShells++;
        ctx.flash(p.sky(), 2.6f, SPARK, 0.9f, 6);
        FxSound.play("minecraft:entity.firework_rocket.launch", p.sky(), 2.5f, 1.6f);
        boolean stone = FxLook.path(p.element()).equals("earth");
        Vec3[] prev = {p.sky()};
        VfxRenderer.add(VfxEmitter.of(age -> {
            boolean gone = shell.isRemoved() || age >= TRAIL_MAX;
            Vec3 head = gone ? prev[0] : shell.position();
            if (head.distanceToSqr(prev[0]) > 0.001) {
                VfxRibbon streak = new VfxRibbon(List.of(prev[0], head), 0.55f, 10);
                streak.ramp = stone ? FxLook.DUST : new int[]{SPARK, tint, tint};
                streak.additive = !stone;
                streak.alpha = stone ? 0.38f : 0.6f;
                streak.fadeTicks = 8;
                VfxRenderer.add(streak);
                VfxParticle core = stone
                        ? ctx.particle(head, VfxTextures.ROCK_SLAB, FxLook.EARTH, false, 1.15f, 2)
                        : ctx.particle(head, VfxTextures.SOFT_DOT, new int[]{0xFFFFFF, SPARK}, true, 1.0f, 2);
                core.emissive = !stone;
                core.tell = true;
                VfxRenderer.add(core);
                if (age % 2 == 0) {
                    VfxParticle puff = ctx.particle(prev[0], VfxTextures.SMOKE_PUFF, new int[]{0x9A928A, SMOKE}, false, 0.55f, ctx.life(26));
                    puff.alpha = 0.55f;
                    puff.sizeCurve = VfxParticle.SizeCurve.GROW;
                    puff.growTo = 2.2f;
                    puff.emissive = false;
                    puff.vy = 0.01;
                    ctx.add(puff, false);
                }
            }
            if (age == 4) FxSound.play("minecraft:entity.firework_rocket.launch", head, 2f, 0.8f);
            prev[0] = head;
            if (gone) {
                if (stone && shell.isRemoved()) {
                    // Keep the dust at the last known shell position, even on an intercepted shot.
                    for (int i = 0; i < ctx.count(7, 1); i++) {
                        double a = ctx.geo.nextDouble() * Math.PI * 2;
                        VfxParticle chip = ctx.particle(head, VfxTextures.ROCK_SLAB, FxLook.DUST, false, 0.28f, ctx.life(10));
                        FxContext.velocity(chip, new Vec3(0.15 * Math.cos(a), 0.14 + 0.16 * ctx.geo.nextDouble(), 0.15 * Math.sin(a)));
                        chip.gravity = -0.07;
                        chip.emissive = false;
                        ctx.add(chip, false);
                    }
                } else if (!stone) {
                    ctx.flash(head, 3.5f, tint, 0.9f, 6);
                }
                shake(p, head, 0.45);
            }
            return !gone;
        }));
    }

    private static void shake(FxZenith p, Vec3 at, double strength) {
        var me = Minecraft.getInstance().player;
        if (me == null) return;
        double share = !FxClient.isLocal(p.caster()) && FxClient.affected(p.caster()) ? 1
                : 1 - me.position().distanceTo(at) / 32;
        if (share > 0) FxCamera.shake(strength * share);
    }
}
