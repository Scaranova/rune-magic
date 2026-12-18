package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxRenderer;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSculpt;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Standing silhouettes for the set pieces that have to read from any camera: solid (not additive) shapes so they do
 * not add up to white, with only a thin edge of light.
 */
final class Shapes {

    private static final Vec3 UP = new Vec3(0, 1, 0);

    private Shapes() {
    }

    /** The flat direction across the camera's sight of {@code at}: a shape drawn along it shows broadside. */
    static Vec3 across(Show s, Vec3 at) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return s.side;
        Vec3 to = at.subtract(camera.getPosition());
        Vec3 flat = new Vec3(-to.z, 0, to.x);
        return flat.lengthSqr() < 1e-6 ? s.side : flat.normalize();
    }

    static VfxRibbon solid(Show s, List<Vec3> pts, double width, int life, int light, int shade) {
        VfxRibbon r = s.ribbon(pts, width, life, light, shade);
        r.additive = false;
        r.alpha = 0.97f;
        return r;
    }

    /** Runs {@code frame} with ages 0 to {@code ticks - 1}. */
    static void each(int ticks, IntConsumer frame) {
        VfxRenderer.add(VfxEmitter.of(age -> {
            frame.accept(age);
            return age + 1 < ticks;
        }));
    }

    /** A circle round {@code c} in the plane of {@code u} and {@code v}. */
    static List<Vec3> ring(Vec3 c, Vec3 u, Vec3 v, double r) {
        List<Vec3> pts = new ArrayList<>();
        for (int i = 0; i <= 32; i++) {
            double a = i / 32.0 * Math.PI * 2;
            pts.add(c.add(u.scale(Math.cos(a) * r)).add(v.scale(Math.sin(a) * r)));
        }
        return pts;
    }

    // ---- worldbreaker ----

    /** A slab of the broken earth thrusting up and leaning away from {@code centre}, a violet seam up its face. */
    static void slab(Show s, Vec3 base, Vec3 centre, double height, int life) {
        Vec3 flat = new Vec3(base.x - centre.x, 0, base.z - centre.z).normalize();
        Vec3 tip = base.add(flat.scale(height * 0.35)).add(0, height, 0);
        s.spike(base.subtract(0, 0.5, 0), flat.scale(-0.6), tip, 2.4, life, 0x6A5684, 0x140C1E);
        Vec3 face = flat.scale(-0.5);
        s.ribbon(List.of(base.add(face), base.lerp(tip, 0.5).add(flat.scale(-1.0)), tip), 0.22, life, 0xE0B0FF, 0x7030D0);
        s.burst(base, 10, VfxTextures.STONE_PLATE, false, 0.5, 22, 0.2, 0.55, 0.05, 0x6A5A70, 0x2A2030);
    }

    /** A crack running over the ground from {@code a} to {@code b}. */
    static void crack(Show s, Vec3 a, Vec3 b, int life) {
        List<Vec3> pts = new ArrayList<>();
        for (int i = 0; i <= 8; i++) {
            Vec3 q = a.lerp(b, i / 8.0);
            if (i > 0 && i < 8) q = q.add((s.rnd.nextDouble() - 0.5) * 1.4, 0, (s.rnd.nextDouble() - 0.5) * 1.4);
            pts.add(q.add(0, 0.15, 0));
        }
        VfxRibbon dark = solid(s, pts, 0.9, life, 0x1A0828, 0x08020E);
        dark.facing = VfxRibbon.Facing.GROUND;
        dark.growTicks = 8;
        VfxRibbon light = s.ribbon(pts, 0.25, life, 0xE0B0FF, 0x6020B0);
        light.facing = VfxRibbon.Facing.GROUND;
        light.growTicks = 8;
    }

    // ---- dragon's exhale ----

    /**
     * The forge dragon rearing out of the ground behind the caster, its mouth at {@code m}: it rises drawing breath,
     * lunges and roars as the fire leaves (tick 8), sways while it burns and shuts its jaws before it goes.
     */
    static void dragonHead(Show s, Vec3 m, int life) {
        s.sculpt(Sculpts.dragon(), life, time -> dragonPose(s, m, time));
        s.sculpt(Sculpts.jaw(), life, time -> {
            VfxSculpt.Pose head = dragonPose(s, m, time);
            double open = 6 + 28 * ramp(time, 5, 9) - 8 * ramp(time, 40, 60) - 18 * ramp(time, life - 26, life - 14) + Math.sin(time * 1.1) * 0.8;
            Vec3 hinge = head.at().add(head.up().scale(Sculpts.HINGE_Y * head.scale())).add(head.forward().scale(Sculpts.HINGE_Z * head.scale()));
            return turned(hinge, head.up(), head.forward(), -open, head.scale());
        });
    }

    private static VfxSculpt.Pose dragonPose(Show s, Vec3 m, double time) {
        double rise = ramp(time, 0, 7), lunge = ramp(time, 6, 10) - 0.6 * ramp(time, 16, 40);
        double sway = Math.sin(time * 0.07) * ramp(time, 10, 30);
        Vec3 at = m.add(s.aim.scale(-1.6 + 1.6 * rise - 0.8 * rise * (1 - lunge) + 0.4 * lunge))
                .add(0, -3.5 * (1 - rise) + 0.5 * (1 - lunge) + Math.sin(time * 0.11) * 0.15, 0);
        Vec3 forward = s.aim.add(s.side.scale(sway * 0.12)).normalize();
        return turned(at, UP, forward, 22 * rise * (1 - lunge) - 6 * lunge, 1.05);
    }

    /** A pose pitched up by {@code degrees}. */
    private static VfxSculpt.Pose turned(Vec3 at, Vec3 up, Vec3 forward, double degrees, double scale) {
        double a = Math.toRadians(degrees), c = Math.cos(a), n = Math.sin(a);
        return new VfxSculpt.Pose(at, up.scale(c).subtract(forward.scale(n)), forward.scale(c).add(up.scale(n)), scale);
    }

    /** 0 before {@code from}, 1 after {@code to}, smooth between. */
    private static double ramp(double time, double from, double to) {
        double t = Math.max(0, Math.min(1, (time - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }

    /** Low jagged rocks of the burst ground, dark with a molten edge. */
    static void moltenRocks(Show s, Vec3 g, double radius, int n) {
        for (int i = 0; i < n; i++) {
            double a = i / (double) n * Math.PI * 2;
            Vec3 b = s.round(g, radius + s.rnd.nextDouble(), a);
            Vec3 tip = b.add(Math.cos(a) * 0.9, 1.8 + s.rnd.nextDouble() * 1.4, Math.sin(a) * 0.9);
            s.spike(b, Vec3.ZERO, tip, 1.3, 70, 0x5A2410, 0x140804);
            s.ribbon(List.of(b, tip), 0.14, 40, 0xFF9030, 0xA02000);
        }
    }

    // ---- headsman ----

    private static final double AXE_HELD = 0.62, AXE_SIZE = 1.2;

    /** The executioner's axe held raised over {@code g}, seen broadside, trembling to fall. */
    static void axeRaised(Show s, Vec3 g, int life) {
        s.held = s.sculpt(Sculpts.axe(), life, time -> axePose(s, g, 46 - 18 * ramp(time, 0, 10) + Math.sin(time * 1.7) * 0.6, AXE_HELD));
    }

    /** The axe grown huge and swung down on {@code g}: back over its shoulder, then through, to bite at tick 10. */
    static void axeBlow(Show s, Vec3 g, int life) {
        boolean raised = s.held != null && s.held.age < s.held.life;
        if (raised) s.held.life = s.held.age + 1;
        VfxSculpt axe = s.sculpt(Sculpts.axe(), life, time -> {
            double fall = Math.max(0, Math.min(1, (time - 5) / 5));
            double shiver = time > 10 ? Math.sin(time * 2.6) * 3 * Math.exp(-(time - 10) * 0.35) : 0;
            return axePose(s, g, 28 - 26 * ramp(time, 0, 5) + (AXE_BITE - 2) * fall * fall + shiver, AXE_HELD + (AXE_SIZE - AXE_HELD) * ramp(time, 0, 5));
        });
        if (axe != null) axe.growTicks = raised ? 0 : 4;
    }

    /** How far the axe is turned from upright when it strikes: short of level, so the haft stands clear of the ground. */
    private static final double AXE_BITE = 72;

    /** The axe turned {@code degrees} from upright about its grip, placed so that at {@link #AXE_BITE} its edge is in {@code g}. */
    private static VfxSculpt.Pose axePose(Show s, Vec3 g, double degrees, double size) {
        double a = Math.toRadians(degrees), bite = Math.toRadians(AXE_BITE), yaw = Math.toRadians(20);
        Vec3 flat = across(s, g), near = new Vec3(-flat.z, 0, flat.x);
        // a little off broadside, so the blade shows its thickness, and in front of the flames of the blow
        Vec3 to = flat.scale(Math.cos(yaw)).add(near.scale(Math.sin(yaw)));
        double reach = Sculpts.AXE_REACH, edge = 3.2;
        Vec3 grip = g.add(near.scale(nearer(g, near) * 1.3))
                .add(to.scale(-size * (reach * Math.sin(bite) + edge * Math.cos(bite))))
                .add(0, size * (edge * Math.sin(bite) - reach * Math.cos(bite)), 0);
        return new VfxSculpt.Pose(grip, to.scale(Math.sin(a)).add(0, Math.cos(a), 0), to.scale(Math.cos(a)).add(0, -Math.sin(a), 0), size);
    }

    /** 1 if {@code dir} points to the camera's side of {@code at}, else -1. */
    private static double nearer(Vec3 at, Vec3 dir) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(at).dot(dir) >= 0 ? 1 : -1;
    }

    // ---- crimson harvest ----

    /** The reaper's scythe standing: a tall haft and the long blade hooking out from its head. */
    static void standingScythe(Show s, Vec3 base, Vec3 across, int life) {
        Vec3 head = base.add(0, 8.5, 0);
        solid(s, List.of(base, base.add(across.scale(-0.7)).add(0, 4.2, 0), head), 0.55, life, 0x3A2420, 0x140A08).growTicks = 10;
        List<Vec3> blade = new ArrayList<>();
        for (int k = 0; k <= 8; k++) {
            double x = k * 0.8;
            blade.add(head.add(across.scale(x)).add(0, 0.9 * Math.sin(k / 8.0 * Math.PI) - 0.085 * x * x, 0));
        }
        VfxRibbon steel = solid(s, blade, 1.5, life, 0xE02030, 0x4A0008);
        steel.growTicks = 10;
        steel.taper(1, 0.05f);
        VfxRibbon edge = s.ribbon(blade, 0.2, life, 0xFFD0D0, 0xFF2030);
        edge.growTicks = 10;
    }

    /** The great sweep: the scythe swung half round the caster, {@code way} 1 or -1, leaving its arc behind. */
    static void sweep(Show s, int way) {
        double r = s.radius() + 2.5;
        Vec3 hand = s.feet.add(0, 1.6, 0);
        List<Vec3> trail = new ArrayList<>();
        each(11, age -> {
            double a = way * (age / 10.0 - 0.5) * Math.PI * 1.15;
            Vec3 tip = reach(s, hand, a, r);
            int life = age == 10 ? 22 : 2;
            VfxRibbon haft = solid(s, List.of(hand, hand.lerp(tip, 0.5), tip), 0.4, life, 0x3A2420, 0x140A08);
            haft.growTicks = 0;
            List<Vec3> blade = new ArrayList<>();
            for (int k = 0; k <= 6; k++) blade.add(reach(s, hand, a + way * k * 0.11, r - 0.11 * k * k));
            VfxRibbon steel = solid(s, blade, 1.6, life, 0xE02030, 0x4A0008);
            steel.growTicks = 0;
            steel.taper(1, 0.05f);
            s.ribbon(blade, 0.22, life, 0xFFD0D0, 0xFF2030).growTicks = 0;
            trail.add(tip.add(0, -0.1, 0));
            if (trail.size() > 1) {
                VfxRibbon t = s.ribbon(List.of(trail.get(trail.size() - 2), trail.get(trail.size() - 1)), 1.1, 20, 0xE02838, 0x400008);
                t.growTicks = 0;
            }
        });
    }

    private static Vec3 reach(Show s, Vec3 hand, double a, double r) {
        return hand.add(s.aim.scale(Math.cos(a) * r)).add(s.side.scale(Math.sin(a) * r)).add(UP.scale(0.3));
    }
}
