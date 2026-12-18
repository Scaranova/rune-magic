package com.runemagic.client.vfx.style;

import com.runemagic.client.vfx.FxContext;
import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Bloom and breathe: slow ease in and out, upward spirals, a pulse once a second. */
final class LifeStyle extends ElementStyle {

    private static final int[] HEAL = {0xFFFFFF, 0xF3FFC8, 0x9BE36A, 0x3FA34D}, HONEY = {0xFFE9A3, 0xF5B83D};

    @Override
    protected VfxSprite waveSprite() {
        return VfxTextures.VINE;
    }

    /** A flower that opens in the ground. */
    private static void flower(Spell s, Vec3 at, float size, int hold) {
        var g = FxContext.ground(at, 3);
        if (g == null) return;
        var d = com.runemagic.client.vfx.VfxDecal.flat(g.add(0, 0.02, 0), size, VfxTextures.BLOOM, 0xFFFFFF);
        d.frame = 0;
        d.frameTicks = 0;
        d.popTicks = 8;
        d.holdTicks = hold;
        d.fadeTicks = 14;
        s.ctx().add(d, false);
        spawn(VfxEmitter.of(age -> {
            d.frame = Math.min(4, age / 2);
            return age < 10;
        }));
    }

    private static void motes(Spell s, Vec3 at, double radius, int n, int life) {
        for (int i = 0; i < n; i++) {
            VfxParticle p = particle(s, at, i % 3 == 0 ? VfxTextures.PETAL : VfxTextures.LIFE_MOTE, i % 4 == 0 ? HONEY : HEAL,
                    i % 3 != 0, i % 3 == 0 ? 0.1f : 0.09f, life);
            add(s, p.orbit(at.x, at.y - 0.6, at.z, radius * (0.4 + 0.6 * s.rand()), 0.14, s.rand() * Math.PI * 2, 0.035));
        }
    }

    /** A seed of light on a slow sine; it opens into a flower ring. */
    @Override
    public boolean point(Spell s, Vec3 from, Vec3 to, int flight) {
        Vec3 right = side(to.subtract(from).normalize());
        List<Vec3> pts = new ArrayList<>();
        for (int i = 0; i <= 16; i++) {
            double t = i / 16.0;
            pts.add(from.lerp(to, t).add(right.scale(Math.sin(t * Math.PI * 3) * 0.3 * (1 - t))));
        }
        ribbon(s, pts, 0.12f, flight + 10, HEAL, 0.8f, true).growTicks = flight;
        later(flight, () -> {
            s.ctx().ring(to, null, 1.2f, false, 0x9BE36A, true, 14, 0.8f);
            for (int i = 0; i < 6; i++) {
                double a = Math.PI * i / 3;
                flower(s, to.add(Math.cos(a), 0, Math.sin(a)), 0.35f, s.linger());
            }
        });
        return false;
    }

    /** A braided vine; leaves bud, pulses run to the end. */
    @Override
    public void line(Spell s, Vec3 from, Vec3 to, float width) {
        helix(s, from, to, width * 0.45, 3, VfxTextures.VINE, new int[]{0x9BE36A, 0x3FA34D}, 24);
        Vec3 d = to.subtract(from);
        for (int i = 1; i <= s.n(4, 8, 14); i++) {
            Vec3 at = from.add(d.scale(s.rand()));
            later(2 + i, () -> motes(s, at, width * 0.5, 2, 16));
        }
        later(8, () -> s.ctx().ring(to, d, 1f, false, 0xF3FFC8, true, 10, 0.8f));
    }

    /** A petal wave with curl; flowers in the sector. */
    @Override
    public void cone(Spell s, Vec3 tip, Vec3 dir, double range, double half) {
        super.cone(s, tip, dir, range, half);
        for (int i = 0; i < s.n(10, 20, 32); i++) {
            Vec3 d = dir.normalize().yRot((float) ((s.rand() - 0.5) * 2 * half));
            VfxParticle p = particle(s, tip, VfxTextures.PETAL, HEAL, false, 0.11f, 24);
            double speed = range * (0.5 + 0.5 * s.rand()) / 9;
            p.vx = d.x * speed;
            p.vy = d.y * speed + (s.rand() - 0.4) * 0.08;
            p.vz = d.z * speed;
            p.drag = 0.9;
            p.turbulence = 0.014;
            p.rollSpeed = 0.2f;
            add(s, p);
        }
        for (int i = 1; i <= s.n(3, 5, 8); i++) {
            Vec3 at = tip.add(dir.normalize().yRot((float) ((s.rand() - 0.5) * 1.6 * half)).scale(range * (0.3 + 0.6 * s.rand())));
            later(4 + i, () -> flower(s, at, 0.5f, s.linger()));
        }
    }

    /** A ring of light rolls out and flowers open behind it. */
    @Override
    public void sphere(Spell s, Vec3 c, double r) {
        super.sphere(s, c, r);
        int n = Math.max(5, s.n(6, 12, 22));
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, rr = r * (0.55 + 0.4 * (i % 2));
            later((int) (3 + rr), () -> flower(s, c.add(Math.cos(a) * rr, 0, Math.sin(a) * rr), 0.55f, s.linger()));
        }
        motes(s, c, r * 0.8, s.n(6, 14, 24), 30);
        later(20, () -> s.ctx().ring(c, null, (float) r, false, 0xF3FFC8, true, 14, 0.5f));
    }

    /** A sagging braid of light, a heart bloom per ally. */
    @Override
    public void chain(Spell s, List<Vec3> points) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            later(3 * i, () -> {
                for (int k = 0; k < 2; k++) {
                    VfxRibbon r = ribbon(s, List.of(a, a.lerp(b, 0.33).add(0, -0.3 + k * 0.25, 0), a.lerp(b, 0.66).add(0, -0.55 + k * 0.25, 0), b),
                            0.09f, 22, k == 0 ? HEAL : HONEY, 0.85f, true);
                    r.growTicks = 3;
                }
                impact(s, b);
            });
        }
    }

    /** A fountain of light. */
    @Override
    public void trapTrigger(Spell s, Vec3 at, double radius) {
        for (int i = 0; i < s.n(16, 24, 32); i++) {
            VfxParticle p = particle(s, at, i % 3 == 0 ? VfxTextures.PETAL : VfxTextures.LIFE_MOTE, i % 2 == 0 ? HEAL : HONEY, true, 0.1f, 30);
            Vec3 d = flat(s);
            p.vx = d.x * radius * 0.05 * s.rand();
            p.vz = d.z * radius * 0.05 * s.rand();
            p.vy = 0.22 + 0.16 * s.rand();
            p.gravity = -0.016;
            add(s, p);
        }
        sound(at, "minecraft:block.note_block.chime", 1.5f, 1.2f);
    }

    /** A tree of light: trunk and canopy. */
    @Override
    public boolean pillar(Spell s, Vec3 floor, float radius, float height) {
        Vec3 top = floor.add(0, height * 0.7, 0);
        helix(s, floor, top, radius * 0.35, 3, VfxTextures.VINE, new int[]{0x9BE36A, 0x3FA34D}, 34);
        ribbon(s, List.of(floor, top), radius * 0.7f, 30, HONEY, 0.5f, true).growTicks = 6;
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * i / 3;
            Vec3 end = top.add(Math.cos(a) * radius * 1.3, height * 0.18, Math.sin(a) * radius * 1.3);
            later(5, () -> {
                VfxRibbon branch = ribbon(s, List.of(top, top.lerp(end, 0.5).add(0, height * 0.14, 0), end), 0.16f, 28, HEAL, 0.8f, true);
                branch.growTicks = 5;
                motes(s, end, radius * 0.6, s.n(2, 4, 6), 24);
            });
        }
        return true;
    }

    /** Motes in helices and petals. */
    @Override
    public void impact(Spell s, Vec3 at) {
        motes(s, at, 0.7, s.n(6, 12, 18), 22);
        s.ctx().ring(at, null, 0.9f, false, 0x9BE36A, true, 12, 0.6f);
        sound(at, "minecraft:block.amethyst_block.resonate", 0.7f, 1.3f);
    }

    /** A moss ring of flowers, then fireflies. */
    @Override
    public void residue(Spell s, Vec3 ground, float radius) {
        for (int i = 0; i < s.n(3, 6, 12); i++) flower(s, ground.add(flat(s).scale(radius * (0.3 + 0.7 * s.rand()))), 0.4f, s.linger() * 2);
        spawn(VfxEmitter.of(age -> {
            if (age % 6 == 0) {
                VfxParticle p = particle(s, ground.add(flat(s).scale(radius * s.rand())).add(0, 0.2 + s.rand(), 0),
                        VfxTextures.FIREFLY, HONEY, true, 0.08f, 30);
                p.turbulence = 0.004;
                p.flicker = true;
                add(s, p);
            }
            return age < 60;
        }));
    }
}
