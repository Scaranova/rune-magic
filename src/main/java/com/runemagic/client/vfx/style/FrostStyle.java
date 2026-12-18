package com.runemagic.client.vfx.style;

import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Snap and hang: instant crystallisation, then stillness. */
final class FrostStyle extends ElementStyle {

    private static final int[] ICE = {0xFFFFFF, 0xD8F6FF, 0x8FD3F4, 0x4C86C6}, MIST = {0xE6EEF2, 0xB8C2C8};

    @Override
    protected VfxSprite waveSprite() {
        return VfxTextures.FROST_FERN;
    }

    /** A crystal that grows in 4 ticks and then hangs. */
    private static void crystal(Spell s, Vec3 at, float size, int life) {
        VfxParticle p = particle(s, at, VfxTextures.ICE_CRYSTAL, new int[]{0xFFFFFF, 0xD8F6FF}, false, size, life);
        p.emissive = true;
        p.frame = 0;
        p.mover = q -> q.frame = Math.min(5, q.age * 5 / 4);
        p.roll = p.pRoll = (float) ((s.rand() - 0.5) * 0.8);
        add(s, p);
    }

    private static void mist(Spell s, Vec3 ground, float radius, int puffs) {
        for (int i = 0; i < puffs; i++) {
            Vec3 d = flat(s);
            VfxParticle p = particle(s, ground.add(d.scale(radius * s.rand())).add(0, 0.2, 0), VfxTextures.STEAM_PUFF, MIST, false, 0.45f, 34);
            p.alpha = 0.45f;
            p.sizeCurve = VfxParticle.SizeCurve.GROW;
            p.vx = d.x * 0.015;
            p.vz = d.z * 0.015;
            add(s, p);
        }
    }

    /** An ice lance, dead straight, breaking into a crystal fan. */
    @Override
    public boolean point(Spell s, Vec3 from, Vec3 to, int flight) {
        VfxRibbon lance = ribbon(s, List.of(from, to), 0.22f, flight + 8, ICE, 0.9f, false);
        lance.growTicks = flight;
        lance.taper(0.25f, 1.6f);
        Vec3 f = to.subtract(from).normalize(), right = side(f), up = right.cross(f);
        later(flight, () -> {
            for (int i = -2; i <= 2; i++) {
                Vec3 tip = to.add(right.scale(i * 0.28)).add(up.scale(0.45 - Math.abs(i) * 0.15)).add(f.scale(0.2));
                ribbon(s, List.of(to, tip), 0.14f, 16, ICE, 0.9f, false).taper(1, 0);
                crystal(s, tip, 0.14f, 20);
            }
        });
        return false;
    }

    /** A fern races down the beam; crystals grow off it and hang. */
    @Override
    public void line(Spell s, Vec3 from, Vec3 to, float width) {
        VfxRibbon fern = ribbon(s, List.of(from, to), width * 1.6f, 24, ICE, 0.6f, false);
        fern.sprite = VfxTextures.FROST_FERN;
        fern.vPerBlock = 0.35f;
        fern.growTicks = 3;
        Vec3 d = to.subtract(from);
        int n = (int) Math.min(s.n(5, 10, 16), d.length() * 1.2);
        for (int i = 1; i <= n; i++) {
            Vec3 at = from.add(d.scale(i / (double) n)).add(flat(s).scale(width * 0.6)).add(0, s.rand() * 0.3 - 0.15, 0);
            later(i / 4, () -> crystal(s, at, 0.2f, 30));
        }
    }

    /** A gust: shards fly straight, mist hugs the ground, a frost sector stays. */
    @Override
    public void cone(Spell s, Vec3 tip, Vec3 dir, double range, double half) {
        super.cone(s, tip, dir, range, half);
        for (int i = 0; i < s.n(8, 16, 28); i++) {
            Vec3 d = dir.normalize().yRot((float) ((s.rand() - 0.5) * 2 * half)).add(0, (s.rand() - 0.5) * half * 0.7, 0);
            VfxParticle p = particle(s, tip, VfxTextures.ICE_SHARD, ICE, false, 0.14f, 10);
            double speed = range * (0.6 + 0.4 * s.rand()) / 6;
            p.vx = d.x * speed;
            p.vy = d.y * speed;
            p.vz = d.z * speed;
            p.drag = 0.9;
            p.stretch = 0.5f;
            add(s, p);
        }
        for (int i = 1; i <= 3; i++) {
            Vec3 at = tip.add(dir.normalize().scale(range * i / 3.2));
            later(i * 2, () -> {
                ground(s, at, VfxTextures.FROST_SHEET, 0xFFFFFF, (float) Math.min(2.5, at.distanceTo(tip) * Math.tan(Math.min(1.2, half))), s.linger() * 2, false, 0.7f);
                mist(s, at.add(0, -1.2, 0), 1, s.n(1, 3, 5));
            });
        }
    }

    /** A nova: a crown of crystals at the radius, glitter hanging. */
    @Override
    public void sphere(Spell s, Vec3 c, double r) {
        super.sphere(s, c, r);
        int crown = Math.max(6, s.n(8, 12, 20));
        for (int i = 0; i < crown; i++) {
            double a = Math.PI * 2 * i / crown;
            crystal(s, c.add(Math.cos(a) * r * 0.95, -0.3 + (i % 2) * 0.35, Math.sin(a) * r * 0.95), (float) (0.22 + r * 0.04), 30);
        }
        for (int i = 0; i < s.n(8, 18, 30); i++) {
            VfxParticle p = particle(s, c.add(flat(s).scale(r * s.rand())).add(0, s.rand() * r * 0.6, 0), VfxTextures.GLINT, ICE, true, 0.08f, 30);
            p.gravity = -0.0006;
            p.flicker = true;
            add(s, p);
        }
    }

    /** An ice bridge freezes link by link, then crumbles. */
    @Override
    public void chain(Spell s, List<Vec3> points) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            later(3 * i, () -> {
                ribbon(s, List.of(a, b), 0.3f, 20, ICE, 0.75f, false).growTicks = 3;
                impact(s, b);
                later(16, () -> {
                    for (int k = 0; k < 6; k++) {
                        VfxParticle p = particle(s, a.lerp(b, s.rand()), VfxTextures.ICE_SHARD, ICE, false, 0.1f, 14);
                        p.gravity = -0.03;
                        add(s, p);
                    }
                });
            });
        }
    }

    /** Two jaws of ice snap shut. */
    @Override
    public void trapTrigger(Spell s, Vec3 at, double radius) {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = -2; i <= 2; i++) {
                Vec3 root = at.add(side * radius, 0, i * radius * 0.4);
                Vec3 tip = at.add(side * 0.15, 1.4 - Math.abs(i) * 0.25, i * radius * 0.25);
                VfxRibbon r = ribbon(s, List.of(root, root.lerp(tip, 0.45).add(side * 0.4, 0.3, 0), tip), 0.35f, 22, ICE, 0.95f, false);
                r.growTicks = 2;
                r.taper(1, 0);
            }
        }
        sound(at, "minecraft:block.glass.break", 1.5f, 0.6f);
    }

    /** A spire growing segment by segment. */
    @Override
    public boolean pillar(Spell s, Vec3 floor, float radius, float height) {
        int segments = 5;
        for (int i = 0; i < segments; i++) {
            float k = i / (float) segments;
            int step = i;
            later(i * 2, () -> {
                for (int c = 0; c < 4; c++) {
                    Vec3 off = flat(s).scale(radius * 0.6 * (1 - k));
                    crystal(s, floor.add(off).add(0, height * (step + 0.5) / segments, 0), radius * (0.75f - 0.45f * k), 30 - step * 2);
                }
            });
        }
        VfxRibbon core = ribbon(s, List.of(floor, floor.add(0, height, 0)), radius * 1.4f, 26, ICE, 0.55f, false);
        core.growTicks = 10;
        core.taper(1, 0);
        return true;
    }

    /** An ice crystal grown in 4 ticks, snow motes almost still. */
    @Override
    public void impact(Spell s, Vec3 at) {
        crystal(s, at, 0.45f + 0.12f * s.scale(), 18);
        for (int i = 0; i < s.n(3, 6, 10); i++) crystal(s, at.add(flat(s).scale(0.3 + 0.3 * s.rand())).add(0, s.rand() * 0.6 - 0.3, 0), 0.16f, 22);
        for (int i = 0; i < s.n(5, 10, 16); i++) {
            VfxParticle p = particle(s, at.add(flat(s).scale(s.rand())), VfxTextures.FLAKE, ICE, false, 0.06f, 30);
            p.gravity = -0.0008;
            add(s, p);
        }
        sound(at, "minecraft:block.glass.break", 0.5f, 1.6f);
        sound(at, "minecraft:block.amethyst_block.chime", 0.8f, 1.2f);
    }

    @Override
    public void residue(Spell s, Vec3 ground, float radius) {
        ground(s, ground, VfxTextures.FROST_SHEET, 0xFFFFFF, radius, s.linger() * 2, false, 0.75f);
        mist(s, ground, radius, s.n(2, 4, 8));
        spawn(VfxEmitter.of(age -> {
            if (age % 5 == 0) {
                VfxParticle p = particle(s, ground.add(flat(s).scale(radius * s.rand())).add(0, 0.2 + s.rand() * 1.2, 0),
                        VfxTextures.GLINT, ICE, true, 0.07f, 16);
                p.flicker = true;
                add(s, p);
            }
            return age < 30;
        }));
    }
}
