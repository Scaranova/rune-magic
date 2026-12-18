package com.runemagic.client.vfx.style;

import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Strike and stutter: instant, staccato, re-struck. */
final class StormStyle extends ElementStyle {

    private static final int[] ARC = {0xFFFFFF, 0xEAF2FF, 0x9CC0FF, 0x6B5BE0};

    @Override
    protected VfxSprite waveSprite() {
        return VfxTextures.BEAM_TEETH;
    }

    private static void bolt(Spell s, Vec3 a, Vec3 b, float thickness, int life) {
        s.ctx().arc(a, b, s.rpm(), ARC, thickness, life);
    }

    private static void ball(Spell s, Vec3 at, float size) {
        VfxParticle p = particle(s, at, VfxTextures.PLASMA_BALL, new int[]{0xFFFFFF, 0x9CC0FF}, true, size, 8);
        p.flicker = true;
        p.mover = q -> q.frame = q.age % 4;
        add(s, p);
    }

    /** No head: an instant zig-zag bolt that re-strikes 3 ticks later. */
    @Override
    public boolean point(Spell s, Vec3 from, Vec3 to, int flight) {
        bolt(s, from, to, 1.3f, 3);
        later(3, () -> {
            bolt(s, from, to, 0.9f, 3);
            ball(s, to, 0.6f);
        });
        ball(s, to, 0.4f);
        return true;
    }

    /** A rail: a white core wound with helical arcs, a lichtenberg figure at both ends. */
    @Override
    public void line(Spell s, Vec3 from, Vec3 to, float width) {
        helix(s, from, to, width * 0.7, 3, VfxTextures.WHITE, new int[]{0x9CC0FF, 0x6B5BE0}, 10);
        for (Vec3 end : new Vec3[]{from, to}) {
            ground(s, end, VfxTextures.LICHTENBERG, 0x9CC0FF, 1.5f, s.linger(), true, 0.8f);
        }
        later(2, () -> ball(s, to, 0.7f));
    }

    /** Five to seven forked bolts fill the fan and flicker twice. */
    @Override
    public void cone(Spell s, Vec3 tip, Vec3 dir, double range, double half) {
        int n = 5 + s.scale();
        for (int i = 0; i < n; i++) {
            double yaw = half * (2.0 * i / (n - 1) - 1) * 0.92;
            Vec3 d = dir.normalize().yRot((float) yaw).add(0, (s.rand() - 0.5) * 0.25, 0).normalize();
            Vec3 end = tip.add(d.scale(range * (0.75 + 0.25 * s.rand())));
            bolt(s, tip, end, 0.8f, 2);
            later(4, () -> bolt(s, tip, end, 0.7f, 3));
        }
    }

    /** A thunderclap: ball lightning, spokes to the radius, crawlers over the ground. */
    @Override
    public void sphere(Spell s, Vec3 c, double r) {
        ball(s, c, (float) Math.min(2.5, r * 0.5));
        int spokes = 6 + 2 * s.scale();
        for (int i = 0; i < spokes; i++) {
            double a = Math.PI * 2 * i / spokes + s.rand() * 0.3;
            Vec3 end = c.add(Math.cos(a) * r, (s.rand() - 0.35) * r * 0.6, Math.sin(a) * r);
            bolt(s, c, end, 0.9f, 3);
            later(3, () -> ball(s, end, 0.3f));
        }
        ground(s, c, VfxTextures.LICHTENBERG, 0xBFD4FF, (float) r, s.linger(), true, 0.85f);
    }

    /** Arcs, thicker and forked, with a plasma node per victim. */
    @Override
    public void chain(Spell s, List<Vec3> points) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            later(3 * i, () -> {
                bolt(s, a, b, 1.5f, 4);
                ball(s, b, 0.55f);
            });
        }
    }

    /** A caged bolt. */
    @Override
    public void trapTrigger(Spell s, Vec3 at, double radius) {
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * i / 3;
            Vec3 foot = at.add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
            bolt(s, foot, at.add(0, 2.4, 0), 0.7f, 5);
        }
        bolt(s, at.add(0, 6, 0), at, 1.6f, 4);
    }

    /** A bolt column that comes down from the sky. */
    @Override
    public boolean pillar(Spell s, Vec3 floor, float radius, float height) {
        Vec3 top = floor.add(0, height * 1.3, 0);
        for (int k = 0; k < 3; k++) {
            later(k * 3, () -> {
                bolt(s, top, floor, 2.2f, 4);
                for (int i = 0; i < 3; i++) bolt(s, top, floor.add(flat(s).scale(radius)), 0.8f, 3);
                ball(s, floor.add(0, 0.6, 0), radius * 0.5f);
            });
        }
        return true;
    }

    /** Plasma nodes and stretched sparks. */
    @Override
    public void impact(Spell s, Vec3 at) {
        ball(s, at, 0.45f + 0.15f * s.scale());
        for (int i = 0; i < s.n(3, 4, 6); i++) {
            Vec3 end = at.add(flat(s).scale(0.6 + s.rand())).add(0, s.rand() * 1.2 - 0.5, 0);
            later(2 * (i % 2), () -> bolt(s, at, end, 0.6f, 2));
        }
        for (int i = 0; i < s.n(6, 12, 20); i++) {
            VfxParticle p = particle(s, at, VfxTextures.SPARK_STREAK, ARC, true, 0.1f, 9);
            Vec3 d = flat(s);
            p.vx = d.x * (0.2 + 0.3 * s.rand());
            p.vy = (s.rand() - 0.3) * 0.4;
            p.vz = d.z * (0.2 + 0.3 * s.rand());
            p.drag = 0.75;
            p.stretch = 1.2f;
            add(s, p);
        }
        sound(at, "minecraft:entity.lightning_bolt.impact", 0.6f, 1.5f);
    }

    /** A blue lichtenberg figure and static hopping on the ground. */
    @Override
    public void residue(Spell s, Vec3 ground, float radius) {
        ground(s, ground, VfxTextures.LICHTENBERG, 0x9CC0FF, radius, s.linger() * 2, true, 0.7f);
        spawn(VfxEmitter.of(age -> {
            if (age % 7 == 0) {
                Vec3 a = ground.add(flat(s).scale(radius * s.rand())).add(0, 0.05, 0);
                bolt(s, a, a.add(flat(s).scale(0.6)).add(0, 0.35, 0), 0.35f, 2);
            }
            return age < s.linger();
        }));
    }
}
