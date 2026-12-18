package com.runemagic.client.vfx.style;

import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Fold and vanish: inward and silent; things lag behind, then snap. */
final class VoidStyle extends ElementStyle {

    private static final int[] RIM = {0xD4B5FF, 0x7B3FD1}, BODY = {0x2A0F4F, 0x0B0614};

    @Override
    protected VfxSprite waveSprite() {
        return VfxTextures.RIFT_SEAM;
    }

    /** {@code n} streaks falling into {@code at}, lagging, then snapping in. */
    private static void inward(Spell s, Vec3 at, double radius, int n, int life) {
        for (int i = 0; i < n; i++) {
            Vec3 d = flat(s).scale(radius * (0.6 + 0.4 * s.rand())).add(0, (s.rand() - 0.4) * radius * 0.7, 0);
            VfxParticle p = particle(s, at.add(d), i % 2 == 0 ? VfxTextures.VOID_SHARD : VfxTextures.EMBER, i % 2 == 0 ? RIM : BODY,
                    i % 2 == 0, 0.11f, life);
            p.mover = q -> {
                double t = q.age / (double) life;
                double k = 1 - t * t * t * t; // hardly moves, then snaps
                q.vx = at.x + d.x * k - q.x;
                q.vy = at.y + d.y * k - q.y;
                q.vz = at.z + d.z * k - q.z;
            };
            p.stretch = 0.7f;
            p.alphaCurve = VfxParticle.AlphaCurve.HARD;
            add(s, p);
        }
    }

    /** A dark body with a bright violet rim. */
    private static void orb(Spell s, Vec3 at, float radius, int life, float from) {
        for (int k = 0; k < 2; k++) {
            VfxMesh m = new VfxMesh(VfxMesh.Shape.TORUS, at, radius, VfxTextures.RIFT_SEAM, life, 12, 3, 0.08);
            m.axis = k == 0 ? new Vec3(0.3, 1, 0) : new Vec3(1, 0.2, 0.4);
            m.rgb = 0xD4B5FF;
            m.alpha = 0.85f;
            m.rim = 0;
            m.spin = k == 0 ? 9 : -13;
            m.uRepeat = 4;
            m.growTicks = life;
            m.scaleFrom = from;
            s.ctx().add(m, false);
        }
        VfxParticle core = particle(s, at, VfxTextures.VOID_SWIRL, BODY, false, radius * 0.9f, life);
        core.emissive = true;
        add(s, core);
    }

    /** A dark streak whose after-images lag; it pops in a rift. */
    @Override
    public boolean point(Spell s, Vec3 from, Vec3 to, int flight) {
        VfxParticle p = particle(s, from, VfxTextures.VOID_SHARD, RIM, false, 0.3f, flight + 3);
        p.mover = q -> {
            Vec3 at = from.lerp(to, Math.min(1, q.age / (double) flight));
            q.vx = at.x - q.x;
            q.vy = at.y - q.y;
            q.vz = at.z - q.z;
        };
        p.ghosts = 4;
        p.stretch = 0.4f;
        add(s, p);
        later(flight + 2, () -> rift(s, to, 1.4f));
        return false;
    }

    private static void rift(Spell s, Vec3 at, float height) {
        VfxRibbon r = ribbon(s, List.of(at.add(0, -height / 2, 0), at, at.add(0, height / 2, 0)), 0.6f, 12, RIM, 0.95f, false);
        r.sprite = VfxTextures.RIFT_SEAM;
        r.vPerBlock = 0.5f;
        r.widthAt = u -> Math.sin(Math.PI * Math.max(0.02, Math.min(0.98, u)));
        r.growTicks = 2;
    }

    /** A black seam that opens to a slit and closes. */
    @Override
    public void line(Spell s, Vec3 from, Vec3 to, float width) {
        VfxRibbon seam = ribbon(s, List.of(from, from.lerp(to, 0.5), to), width * 1.3f, 20, RIM, 0.95f, false);
        seam.sprite = VfxTextures.RIFT_SEAM;
        seam.vPerBlock = 0.4f;
        seam.widthAt = u -> 0.15 + 0.85 * Math.sin(Math.PI * u);
        seam.growTicks = 6;
        Vec3 d = to.subtract(from);
        for (int i = 1; i <= s.n(2, 4, 7); i++) inward(s, from.add(d.scale(i / (s.n(2, 4, 7) + 1.0))), width * 1.5, 4, 12);
    }

    /** Undertow: dark streaks run back to the wand, rim arcs close in. */
    @Override
    public void cone(Spell s, Vec3 tip, Vec3 dir, double range, double half) {
        for (int w = 0; w < 3; w++) later(3 * w, () -> wave(new Spell(s.ctx(), s.look(), false, s.rpm()), tip, dir, range, half));
        for (int i = 0; i < s.n(8, 18, 28); i++) {
            Vec3 d = dir.normalize().yRot((float) ((s.rand() - 0.5) * 2 * half)).add(0, (s.rand() - 0.5) * half * 0.7, 0);
            Vec3 start = tip.add(d.scale(range * (0.5 + 0.5 * s.rand())));
            VfxRibbon streak = ribbon(s, List.of(start, start.lerp(tip, 0.3)), 0.07f, 12, RIM, 0.8f, true);
            streak.taper(1, 0);
            streak.onTick = r -> {
                double t = Math.min(1, r.age / 10.0);
                r.points = List.of(start.lerp(tip, t * t), start.lerp(tip, Math.min(1, t * t + 0.25)));
            };
        }
    }

    /** Collapse to a dot, a held beat, a rim snap. */
    @Override
    public void sphere(Spell s, Vec3 c, double r) {
        orb(s, c, (float) r, 9, 1);
        inward(s, c, r, s.n(12, 24, 40), 10);
        dome(s, c, (float) r, VfxTextures.RIFT_SEAM, 10);
        later(12, () -> {
            s.ctx().ring(c, null, (float) r, false, 0xD4B5FF, true, 4, 1f);
            s.ctx().flash(c, (float) Math.min(5, r), 0x7B3FD1, 0.8f, 3);
        });
        ground(s, c, VfxTextures.VOID_STAIN, 0xC090FF, (float) r, s.linger() * 2, true, 0.45f);
    }

    /** A dark tether that pulls taut and snaps. */
    @Override
    public void chain(Spell s, List<Vec3> points) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            later(3 * i, () -> {
                VfxRibbon t = ribbon(s, List.of(a, a.lerp(b, 0.5).add(0, -0.8, 0), b), 0.18f, 14, RIM, 0.95f, false);
                t.sprite = VfxTextures.RIFT_SEAM;
                t.vPerBlock = 0.6f;
                t.onTick = r -> r.points = List.of(a, a.lerp(b, 0.5).add(0, -0.8 * Math.max(0, 1 - r.age / 7.0), 0), b);
                later(9, () -> impact(s, b));
            });
        }
    }

    /** A rift opens upward out of the pit. */
    @Override
    public void trapTrigger(Spell s, Vec3 at, double radius) {
        rift(s, at.add(0, 1.6, 0), 3.2f);
        inward(s, at.add(0, 1, 0), radius * 1.5, 18, 12);
        sound(at, "minecraft:entity.enderman.teleport", 1.2f, 0.6f);
    }

    /** A dark shaft; debris falls upward. */
    @Override
    public boolean pillar(Spell s, Vec3 floor, float radius, float height) {
        VfxMesh m = new VfxMesh(VfxMesh.Shape.CYLINDER, floor, radius, VfxTextures.RIFT_SEAM, 30, 24, 1, 0);
        m.height = height;
        m.rgb = 0xD4B5FF;
        m.additive = false;
        m.alpha = 0.95f;
        m.rim = 0.5f;
        m.uRepeat = 6;
        m.vRepeat = height / 3;
        m.vScroll = 0.06f;
        m.growTicks = 3;
        m.fadeTicks = 8;
        s.ctx().add(m, false);
        spawn(VfxEmitter.of(age -> {
            for (int i = 0; i < s.n(2, 3, 5); i++) {
                VfxParticle p = particle(s, floor.add(flat(s).scale(radius * 1.4 * s.rand())), VfxTextures.VOID_SHARD, RIM, false, 0.16f, 20);
                p.vy = 0.1;
                p.gravity = 0.02;
                add(s, p);
            }
            return age < 14;
        }));
        return true;
    }

    /** A dark body, shards falling into it, then a faint rim. */
    @Override
    public void impact(Spell s, Vec3 at) {
        orb(s, at, 0.6f + 0.25f * s.scale(), 8, 1.8f);
        inward(s, at, 1.6, s.n(8, 14, 22), 9);
        later(9, () -> s.ctx().ring(at, null, 1.3f, false, 0xD4B5FF, true, 5, 0.8f));
        sound(at, "minecraft:block.respawn_anchor.deplete", 0.6f, 1.4f);
    }

    /** A shrinking stain and dark embers rising. */
    @Override
    public void residue(Spell s, Vec3 ground, float radius) {
        ground(s, ground, VfxTextures.VOID_STAIN, 0xC090FF, radius, s.linger() * 2, true, 0.45f);
        spawn(VfxEmitter.of(age -> {
            if (age % 4 == 0) {
                VfxParticle p = particle(s, ground.add(flat(s).scale(radius * s.rand())), VfxTextures.EMBER, RIM, true, 0.05f, 22);
                p.vy = 0.035;
                add(s, p);
            }
            return age < s.linger();
        }));
    }
}
