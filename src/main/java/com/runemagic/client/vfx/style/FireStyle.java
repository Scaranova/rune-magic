package com.runemagic.client.vfx.style;

import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Lick and roll: fast in, turbulent, rising; the smoke leaves slowly. */
final class FireStyle extends ElementStyle {

    private static final int[] FLAME = {0xFFF6CF, 0xFFC247, 0xF2661B, 0x8C2A12}, SMOKE = {0x5A453E, 0x55504C};

    @Override
    protected VfxSprite waveSprite() {
        return VfxTextures.FLAME_WALL;
    }

    @Override
    protected VfxSprite domeSprite() {
        return VfxTextures.FLAME_WALL;
    }

    /** A comet with a corkscrew of embers. */
    @Override
    public boolean point(Spell s, Vec3 from, Vec3 to, int flight) {
        helix(s, from, to, 0.28, 2, VfxTextures.HEAT_RIBBON, FLAME, flight + 7);
        Vec3 step = to.subtract(from).scale(1.0 / Math.max(1, flight));
        for (int i = 0; i < s.n(8, 16, 24); i++) {
            VfxParticle p = particle(s, from, VfxTextures.EMBER, FLAME, true, 0.09f, flight + 10);
            p.vx = step.x;
            p.vy = step.y;
            p.vz = step.z;
            add(s, p.helix(0.35, 0.9, i * 0.8));
        }
        return false;
    }

    /** Flame rolling along the beam and a burning scorch line under it. */
    @Override
    public void line(Spell s, Vec3 from, Vec3 to, float width) {
        helix(s, from, to, width * 0.55, 2, VfxTextures.HEAT_RIBBON, FLAME, 12);
        // The wide beam already carries a continuous charred cut along its actual path.
        if (width >= 1.5f) return;
        Vec3 d = to.subtract(from);
        int marks = (int) Math.min(8, d.length() / 2);
        for (int i = 1; i <= marks; i++) {
            Vec3 at = from.add(d.scale(i / (double) marks));
            later(i / 2, () -> ground(s, at, VfxTextures.SCORCH, 0xFFFFFF, Math.max(0.6f, width), s.linger() * 2, false, 0.18f));
        }
    }

    /** A fire dome, then a rising mushroom puff. */
    @Override
    public void sphere(Spell s, Vec3 c, double r) {
        super.sphere(s, c, r);
        later(5, () -> mushroom(s, c, r));
    }

    private void mushroom(Spell s, Vec3 c, double r) {
        for (int i = 0; i < s.n(6, 14, 24); i++) {
            Vec3 d = flat(s);
            VfxParticle p = particle(s, c.add(d.scale(r * 0.2)), VfxTextures.SMOKE_CAP, SMOKE, false, (float) (0.25 + r * 0.12), 30);
            p.alpha = 0.7f;
            p.sizeCurve = VfxParticle.SizeCurve.GROW;
            p.growTo = 1.8f;
            p.vx = d.x * r * 0.035;
            p.vz = d.z * r * 0.035;
            p.vy = 0.14 + 0.06 * s.rand();
            p.drag = 0.93;
            add(s, p);
        }
    }

    /** A fuse: a spark runs a burning cord, popping at each victim. */
    @Override
    public void chain(Spell s, List<Vec3> points) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            later(3 * i, () -> {
                VfxRibbon cord = ribbon(s, List.of(a, a.lerp(b, 0.5).add(0, -0.35, 0), b), 0.1f, 18, new int[]{0xF2661B, 0x3B2A26}, 0.9f, true);
                cord.growTicks = 3;
                cord.jitter = 0.06f;
                impact(s, b);
            });
        }
    }

    /** A jet of fire straight up out of the glyph. */
    @Override
    public void trapTrigger(Spell s, Vec3 at, double radius) {
        pillar(s, at, (float) radius * 0.6f, 3.5f);
        sound(at, "minecraft:item.firecharge.use", 1.5f, 0.7f);
    }

    /** A geyser with a rolling cap. */
    @Override
    public boolean pillar(Spell s, Vec3 floor, float radius, float height) {
        // far off or turned down, the tongues round to none: one sheet of flame still shows where it burns
        int tongues = s.n(3, 5, 8);
        if (tongues == 0) {
            VfxRibbon tell = new VfxRibbon(List.of(floor, floor.add(0, height, 0)), radius, 10);
            tell.sprite = VfxTextures.FLAME_WALL;
            tell.ramp = FLAME;
            tell.growTicks = 2;
            s.ctx().add(tell, true);
            return true;
        }
        spawn(VfxEmitter.of(age -> {
            for (int i = 0; i < tongues; i++) {
                Vec3 d = flat(s).scale(radius * 0.7 * s.rand());
                boolean core = i == 0;
                VfxParticle p = particle(s, floor.add(d), core ? VfxTextures.FIRE_CORE : VfxTextures.FLAME_LICK,
                        FLAME, core, 0.32f + radius * 0.14f, 14);
                p.stretch = core ? 0.05f : 0.14f;
                p.alpha = core ? 0.72f : 0.92f;
                p.vy = height / 11.0 * (0.8 + 0.3 * s.rand());
                p.drag = 0.95;
                p.turbulence = 0.012;
                add(s, p);
            }
            return age < 10;
        }));
        later(9, () -> mushroom(s, floor.add(0, height, 0), radius));
        return true;
    }

    /** Flame tongues round a white-hot core, embers that bounce. */
    @Override
    public void impact(Spell s, Vec3 at) {
        for (int i = 0; i < s.n(3, 6, 10); i++) {
            VfxParticle p = particle(s, at, VfxTextures.FIRE_CORE, FLAME, true, 0.3f, 10);
            Vec3 d = flat(s);
            p.vx = d.x * 0.09;
            p.vz = d.z * 0.09;
            p.vy = 0.1 + 0.1 * s.rand();
            p.drag = 0.85;
            p.turbulence = 0.01;
            add(s, p);
        }
        Vec3 floor = com.runemagic.client.vfx.FxContext.ground(at, 3);
        for (int i = 0; i < s.n(5, 10, 18); i++) {
            VfxParticle p = particle(s, at, VfxTextures.EMBER, FLAME, true, 0.07f, 26);
            Vec3 d = flat(s);
            p.vx = d.x * (0.08 + 0.14 * s.rand());
            p.vz = d.z * (0.08 + 0.14 * s.rand());
            p.vy = 0.12 + 0.2 * s.rand();
            p.gravity = -0.03;
            p.stretch = 0.6f;
            if (floor != null) p.bounce(floor.y, 0.5);
            add(s, p);
        }
        sound(at, "minecraft:entity.blaze.shoot", 0.6f, 1.1f);
    }

    @Override
    public void residue(Spell s, Vec3 ground, float radius) {
        ground(s, ground, VfxTextures.SCORCH, 0xFFFFFF, radius, s.linger() * 3, false, 0.28f);
        ground(s, ground, VfxTextures.CRACK_WEB, 0xFF8030, radius * 0.8f, s.linger() * 2, true, 0.7f);
        spawn(VfxEmitter.of(age -> {
            if (age % 4 == 0) {
                Vec3 d = flat(s).scale(radius * s.rand());
                VfxParticle p = particle(s, ground.add(d), age % 8 == 0 ? VfxTextures.SMOKE_PUFF : VfxTextures.EMBER,
                        age % 8 == 0 ? SMOKE : FLAME, age % 8 != 0, age % 8 == 0 ? 0.3f : 0.05f, 24);
                p.alpha = age % 8 == 0 ? 0.5f : 1;
                p.flicker = age % 8 != 0;
                p.vy = 0.03;
                add(s, p);
            }
            return age < s.linger();
        }));
    }
}
