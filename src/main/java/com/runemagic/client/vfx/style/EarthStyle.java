package com.runemagic.client.vfx.style;

import com.runemagic.client.vfx.FxContext;
import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Heave and drop: a dip first, slow mass, a hard fall; everything bounces. */
final class EarthStyle extends ElementStyle {

    private static final int[] STONE = {0xFFFFFF, 0xE4D6BC}, DUST = {0xC9A266, 0x8E7A5E}, BRASS = {0xFFF6CF, 0xFFC247};

    @Override
    protected VfxSprite waveSprite() {
        return VfxTextures.DUST_CURTAIN;
    }

    @Override
    protected VfxSprite domeSprite() {
        return VfxTextures.DUST_CURTAIN;
    }

    /** A rock thrown up from {@code at}: it falls hard and bounces on {@code floor}. */
    private static void rock(Spell s, Vec3 at, Vec3 vel, float size, int life, double floor) {
        VfxParticle p = particle(s, at, VfxTextures.ROCK_SLAB, STONE, false, size, life);
        p.frame = (int) (s.rand() * 4);
        p.vx = vel.x;
        p.vy = vel.y;
        p.vz = vel.z;
        p.gravity = -0.055;
        p.drag = 0.98;
        p.rollSpeed = (float) ((s.rand() - 0.5) * 0.4);
        p.alphaCurve = VfxParticle.AlphaCurve.FADE;
        p.bounce(floor, 0.35);
        add(s, p);
    }

    private static void dust(Spell s, Vec3 at, float spread, int n) {
        for (int i = 0; i < n; i++) {
            Vec3 d = flat(s);
            VfxParticle p = particle(s, at.add(d.scale(spread * s.rand())).add(0, 0.15, 0), VfxTextures.SMOKE_PUFF, DUST, false, 0.4f, 24);
            p.alpha = 0.6f;
            p.sizeCurve = VfxParticle.SizeCurve.GROW;
            p.vx = d.x * 0.08;
            p.vz = d.z * 0.08;
            p.vy = 0.02;
            p.drag = 0.88;
            add(s, p);
        }
    }

    private static double floorUnder(Vec3 at) {
        Vec3 g = FxContext.ground(at, 8);
        return g == null ? at.y - 8 : g.y;
    }

    /** A slab thrust up out of the ground. */
    private static void slab(Spell s, Vec3 ground, float size) {
        rock(s, ground.add(0, -0.1, 0), new Vec3(0, 0.22 + 0.12 * s.rand(), 0), size, 18, ground.y - 0.1);
        dust(s, ground, size, 1);
    }

    /** A tumbling boulder; dust thuds and pebbles bounce. */
    @Override
    public boolean point(Spell s, Vec3 from, Vec3 to, int flight) {
        VfxParticle p = particle(s, from, VfxTextures.ROCK_SLAB, STONE, false, 0.34f + 0.08f * s.scale(), flight + 1);
        p.frame = 0;
        p.rollSpeed = 0.7f;
        p.alphaCurve = VfxParticle.AlphaCurve.HARD;
        p.mover = q -> {
            double t = q.age / (double) flight;
            Vec3 at = from.lerp(to, t).add(0, Math.sin(Math.PI * t) * 0.6, 0);
            q.vx = at.x - q.x;
            q.vy = at.y - q.y;
            q.vz = at.z - q.z;
        };
        p.ghosts = 2;
        s.ctx().add(p, true);
        later(flight, () -> impact(s, to));
        return true;
    }

    /** A fault in the ground: slabs pop up in sequence. */
    @Override
    public void line(Spell s, Vec3 from, Vec3 to, float width) {
        Vec3 d = to.subtract(from);
        int n = (int) Math.max(3, Math.min(14, d.length()));
        for (int i = 1; i <= n; i++) {
            Vec3 at = from.add(d.scale(i / (double) n));
            later(i / 2, () -> {
                Vec3 g = FxContext.ground(at, 4);
                if (g == null) return;
                slab(s, g, 0.3f);
                ground(s, g, VfxTextures.CRACK_WEB, 0xE0BC80, Math.max(0.7f, width), s.linger() * 3, false, 0.95f);
            });
        }
    }

    /** The ground ripples out; rows of slabs flip up. */
    @Override
    public void cone(Spell s, Vec3 tip, Vec3 dir, double range, double half) {
        super.cone(s, tip, dir, range, half);
        Vec3 f = new Vec3(dir.x, 0, dir.z);
        if (f.lengthSqr() < 1e-4) return;
        Vec3 flatDir = f.normalize();
        for (int row = 1; row <= 4; row++) {
            double dist = range * row / 4.2;
            int across = 1 + row;
            later(row * 2, () -> {
                for (int i = 0; i < across; i++) {
                    double yaw = half * (across == 1 ? 0 : 2.0 * i / (across - 1) - 1) * 0.85;
                    Vec3 g = FxContext.ground(tip.add(flatDir.yRot((float) yaw).scale(dist)), 4);
                    if (g != null) slab(s, g, 0.28f);
                }
            });
        }
    }

    /** A stomp: a ripple of slabs and a dust dome. */
    @Override
    public void sphere(Spell s, Vec3 c, double r) {
        super.sphere(s, c, r);
        for (int ring = 1; ring <= 3; ring++) {
            double rr = r * ring / 3.1;
            int count = Math.min(s.n(5, 8, 12) * ring, 24);
            later(ring * 2, () -> {
                for (int i = 0; i < count; i++) {
                    double a = Math.PI * 2 * i / count;
                    Vec3 g = FxContext.ground(c.add(Math.cos(a) * rr, 0, Math.sin(a) * rr), r + 2);
                    if (g != null) slab(s, g, 0.3f);
                }
            });
        }
        ground(s, c, VfxTextures.CRACK_WEB, 0xE0BC80, (float) r, s.linger() * 3, false, 0.95f);
    }

    /** A stone skipping from victim to victim. */
    @Override
    public void chain(Spell s, List<Vec3> points) {
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            later(3 * i, () -> point(s, a, b, 3));
        }
    }

    /** The plates flip up as spikes. */
    @Override
    public void trapTrigger(Spell s, Vec3 at, double radius) {
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            VfxParticle p = particle(s, at.add(Math.cos(a) * radius * 0.6, 0.5, Math.sin(a) * radius * 0.6), VfxTextures.ROCK_SPIKE,
                    STONE, false, 0.6f, 22);
            p.frame = 0;
            p.mover = q -> q.frame = Math.min(3, q.age);
            p.aspect = 1.4f;
            add(s, p);
        }
        dust(s, at, (float) radius, 6);
        sound(at, "minecraft:block.deepslate.break", 1.6f, 0.7f);
    }

    /** Hex basalt segments stacking. */
    @Override
    public boolean pillar(Spell s, Vec3 floor, float radius, float height) {
        // The small tier has no mesh quads. Six upright faces per course still fit its ribbon pool.
        if (s.ctx().beauty <= 0) {
            VfxRibbon tell = new VfxRibbon(List.of(floor, floor.add(0, height, 0)), radius, 12);
            tell.tiled(VfxTextures.BASALT_SEGMENT, 0.7f, 0);
            tell.additive = false;
            tell.growTicks = 2;
            s.ctx().add(tell, true);
            return true;
        }
        int segments = Math.clamp((int) (height / 1.2), 3, s.scale() == 0 ? 6 : 10);
        float each = height / segments;
        for (int i = 0; i < segments; i++) {
            Vec3 base = floor.add(0, i * each, 0);
            float width = radius * (0.8f - 0.24f * i / segments);
            later(i, () -> {
                if (s.scale() == 0) {
                    var rim = new ArrayList<Vec3>(7);
                    for (int k = 0; k < 6; k++) {
                        double a = k * Math.PI / 3;
                        rim.add(base.add(Math.cos(a) * width, each * 0.48, Math.sin(a) * width));
                    }
                    rim.add(rim.getFirst());
                    VfxRibbon layer = new VfxRibbon(rim, each * 0.93f, 22);
                    layer.facing = VfxRibbon.Facing.VERTICAL;
                    layer.sprite = VfxTextures.BASALT_SEGMENT;
                    layer.additive = false;
                    layer.fadeTicks = 7;
                    s.ctx().add(layer, false);
                } else {
                    VfxMesh m = new VfxMesh(VfxMesh.Shape.CYLINDER, base, width,
                            VfxTextures.BASALT_SEGMENT, 28, 6, 1, 0);
                    m.height = each * 0.93f;
                    m.additive = false;
                    m.alpha = 0.97f;
                    m.rim = 0.1f;
                    m.uRepeat = 3;
                    s.ctx().add(m, false);
                }
                dust(s, base, width, 1);
            });
        }
        for (int i = 0; i < s.n(8, 14, 24); i++) {
            rock(s, floor.add(flat(s).scale(radius)), flat(s).scale(0.14).add(0, 0.45 + 0.3 * s.rand(), 0), 0.3f + (float) s.rand() * 0.25f, 40, floor.y);
        }
        return true;
    }

    /** Rock and dust, brass sparks where stone strikes. */
    @Override
    public void impact(Spell s, Vec3 at) {
        double floor = floorUnder(at);
        for (int i = 0; i < s.n(4, 8, 14); i++) {
            rock(s, at, flat(s).scale(0.08 + 0.14 * s.rand()).add(0, 0.2 + 0.25 * s.rand(), 0), 0.14f + (float) s.rand() * 0.14f, 30, floor);
        }
        for (int i = 0; i < s.n(3, 6, 10); i++) {
            VfxParticle p = particle(s, at, VfxTextures.SPARK_STREAK, BRASS, true, 0.09f, 7);
            Vec3 d = flat(s);
            p.vx = d.x * 0.3;
            p.vz = d.z * 0.3;
            p.vy = s.rand() * 0.2;
            p.stretch = 1;
            add(s, p);
        }
        dust(s, new Vec3(at.x, floor, at.z), 0.6f, s.n(2, 4, 8));
        sound(at, "minecraft:item.mace.smash_ground", 0.7f, 0.9f);
    }

    @Override
    public void residue(Spell s, Vec3 ground, float radius) {
        ground(s, ground, VfxTextures.CRACK_WEB, 0xE0BC80, radius, s.linger() * 3, false, 0.95f);
        dust(s, ground, radius, s.n(2, 3, 6));
        for (int i = 0; i < s.n(3, 6, 10); i++) {
            rock(s, ground.add(flat(s).scale(radius * s.rand())).add(0, 0.1, 0), flat(s).scale(0.05), 0.09f, s.linger(), ground.y);
        }
    }
}
