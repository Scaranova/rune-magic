package com.runemagic.client.vfx.style;

import com.runemagic.client.vfx.FxContext;
import com.runemagic.client.vfx.FxGeom;
import com.runemagic.client.vfx.FxLook;
import com.runemagic.client.vfx.FxSound;
import com.runemagic.client.vfx.VfxDecal;
import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxRenderer;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * One element's signature per shape (docs/VFX-PASS2.md sections 4 and 5): the motion verb, not only the colour. The
 * shapes draw their dense base and call these hooks on top; a hook returning true replaces the base's centre piece.
 * Every effect stays inside the server's real geometry.
 */
public abstract class ElementStyle {

    /** What a hook draws with: the effect's budgeted context and its look. */
    public record Spell(FxContext ctx, FxLook look, boolean cw, double rpm) {
        int scale() {
            return ctx.scale;
        }

        /** {@code small, medium, massive} by the spell's scale. */
        int n(int small, int medium, int massive) {
            return (int) Math.round((scale() == 0 ? small : scale() == 1 ? medium : massive) * Math.min(1, ctx.beauty));
        }

        double rand() {
            return ctx.geo.nextDouble();
        }

        /** Linger ticks by scale (phase P7). */
        public int linger() {
            return scale() == 0 ? 24 : scale() == 1 ? 40 : 100;
        }
    }

    private static final ElementStyle FIRE = new FireStyle(), FROST = new FrostStyle(), STORM = new StormStyle(),
            EARTH = new EarthStyle(), LIFE = new LifeStyle(), VOID = new VoidStyle(), PLAIN = new ElementStyle() {
    };

    /** The style of an element id (any namespace); unknown ones draw nothing extra. */
    public static ElementStyle of(String elementId) {
        return switch (elementId.substring(elementId.indexOf(':') + 1)) {
            case "fire" -> FIRE;
            case "frost" -> FROST;
            case "storm" -> STORM;
            case "earth" -> EARTH;
            case "life" -> LIFE;
            case "void" -> VOID;
            default -> PLAIN;
        };
    }

    /** A bolt that reaches {@code to} after {@code flight} ticks. True: the base head and trail are not drawn. */
    public boolean point(Spell s, Vec3 from, Vec3 to, int flight) {
        return false;
    }

    public void line(Spell s, Vec3 from, Vec3 to, float width) {
    }

    /** A cone of full angle {@code 2 half}: three wave fronts, 3 ticks apart, then the element's own. */
    public void cone(Spell s, Vec3 tip, Vec3 dir, double range, double half) {
        for (int w = 0; w < 3; w++) {
            double reach = range;
            VfxEmitter.later(3 * w, () -> wave(s, tip, dir, reach, half));
        }
    }

    /** Rim-lit dome, a tilted second ring and a second wave at +5. */
    public void sphere(Spell s, Vec3 centre, double radius) {
        dome(s, centre, (float) radius, domeSprite(), 10);
        s.ctx.ring(centre, new Vec3(0.45, 1, 0.2), (float) radius, !s.cw, s.look.tint(), !s.look.dark(), 8, 0.6f);
        VfxEmitter.later(5, () -> dome(s, centre, (float) radius * 0.6f, domeSprite(), 8));
    }

    /** One node per victim; {@code points} starts at the wand. */
    public void chain(Spell s, List<Vec3> points) {
        for (int i = 1; i < points.size(); i++) {
            Vec3 at = points.get(i);
            VfxEmitter.later(3 * (i - 1), () -> node(s, at));
        }
    }

    /** The glyph has sprung at {@code at}. */
    public void trapTrigger(Spell s, Vec3 at, double radius) {
    }

    /** The column rising from {@code floor}. True: the base beam is not drawn. */
    public boolean pillar(Spell s, Vec3 floor, float radius, float height) {
        return false;
    }

    /** The element's body at a point of impact (phase P5). */
    public void impact(Spell s, Vec3 at) {
    }

    /** The ground it leaves behind (phase P7): decal and lingering motes. */
    public void residue(Spell s, Vec3 ground, float radius) {
    }

    // ---- shared scaffolds ----

    protected VfxSprite domeSprite() {
        return VfxTextures.DOME_PANEL;
    }

    protected VfxSprite waveSprite() {
        return VfxTextures.WHITE;
    }

    protected void node(Spell s, Vec3 at) {
        impact(s, at);
    }

    /** One wave front: an arc across the cone that runs from the wand to the range in 7 ticks, widening. */
    protected void wave(Spell s, Vec3 tip, Vec3 dir, double range, double half) {
        Vec3 f = dir.normalize();
        int life = 8;
        VfxRibbon r = new VfxRibbon(front(tip, f, 0.4, half), 0.35f, life);
        r.sprite = waveSprite();
        r.vPerBlock = 0.5f;
        r.ramp = new int[]{s.look.tint(), s.look.coreRamp()[s.look.coreRamp().length - 1]};
        r.alpha = 0.6f;
        r.additive = !s.look.dark();
        r.fadeTicks = 4;
        r.onTick = self -> {
            double t = Math.min(1, (self.age + 1) / (double) life);
            double at = s.cw ? range * (1 - (1 - t) * (1 - t)) : range * (1 - t * t);
            self.points = front(tip, f, Math.max(0.3, at), half);
            self.width = (float) (0.25 + at * 0.09);
        };
        s.ctx.add(r, false);
    }

    private static List<Vec3> front(Vec3 tip, Vec3 f, double dist, double half) {
        Vec3 right = side(f), up = right.cross(f).normalize();
        List<Vec3> pts = new ArrayList<>(11);
        for (int i = 0; i <= 10; i++) {
            double a = -half + 2 * half * i / 10;
            pts.add(tip.add(FxGeom.off(f, right, up, Math.abs(a), a < 0 ? Math.PI : 0).scale(dist)));
        }
        return pts;
    }

    static Vec3 side(Vec3 along) {
        Vec3 r = along.cross(new Vec3(0, 1, 0));
        return r.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : r.normalize();
    }

    void dome(Spell s, Vec3 centre, float radius, VfxSprite sprite, int life) {
        VfxMesh m = new VfxMesh(VfxMesh.Shape.DOME, centre, radius, sprite, life, 16, 4, 0);
        m.rgb = s.look.tint();
        m.alpha = s.look.dark() ? 0.7f : 0.55f;
        m.additive = !s.look.dark();
        m.rim = 0.75f;
        m.uRepeat = 6;
        m.vRepeat = 2;
        m.growTicks = 6;
        m.scaleFrom = s.cw ? 0.1f : 1.4f;
        m.fadeTicks = 5;
        s.ctx.add(m, false);
    }

    /** A decal that follows the ground, popping in, holding, then melting from its edge. */
    static void ground(Spell s, Vec3 at, VfxSprite sprite, int rgb, float radius, int hold, boolean additive, float alpha) {
        VfxDecal d = VfxDecal.terrain(at, Math.max(0.4f, radius), sprite, rgb, s.scale() == 0 ? 9 : s.scale() == 1 ? 25 : 49);
        d.additive = additive;
        d.alpha = alpha;
        d.scaleFrom = 0.3f;
        d.popTicks = 5;
        d.holdTicks = hold;
        d.fadeTicks = 24;
        d.edgeFade = true;
        s.ctx.add(d, false);
    }

    static VfxParticle particle(Spell s, Vec3 at, VfxSprite sprite, int[] ramp, boolean additive, float size, int life) {
        VfxParticle p = s.ctx.particle(at, sprite, ramp, additive, size, life);
        p.emissive = additive;
        return p;
    }

    static VfxParticle add(Spell s, VfxParticle p) {
        s.ctx.add(p, false);
        return p;
    }

    /** A random horizontal unit vector. */
    static Vec3 flat(Spell s) {
        double a = s.rand() * Math.PI * 2;
        return new Vec3(Math.cos(a), 0, Math.sin(a));
    }

    static VfxRibbon ribbon(Spell s, List<Vec3> pts, float width, int life, int[] ramp, float alpha, boolean additive) {
        VfxRibbon r = new VfxRibbon(pts, width, life);
        r.ramp = ramp;
        r.alpha = alpha;
        r.additive = additive;
        r.fadeTicks = Math.min(6, life / 2);
        s.ctx.add(r, false);
        return r;
    }

    /** {@code strands} ribbons winding round the segment a to b. */
    static void helix(Spell s, Vec3 a, Vec3 b, double radius, int strands, VfxSprite sprite, int[] ramp, int life) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 0.5) return;
        Vec3 f = d.scale(1 / len), right = side(f), up = right.cross(f);
        int steps = Math.min((int) Math.max(6, Math.min(24, len * 2)), s.ctx.pools.ribbonRoom() / strands);
        if (steps < 4) return;
        for (int k = 0; k < strands; k++) {
            List<Vec3> pts = new ArrayList<>(steps + 1);
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps, ang = t * len * 1.6 + k * Math.PI * 2 / strands;
                double r = radius * Math.min(1, Math.min(t, 1 - t) * 5);
                pts.add(a.add(d.scale(t)).add(right.scale(Math.cos(ang) * r)).add(up.scale(Math.sin(ang) * r)));
            }
            VfxRibbon rb = ribbon(s, pts, 0.12f, life, ramp, 0.75f, !s.look.dark());
            rb.sprite = sprite;
            rb.vPerBlock = sprite == VfxTextures.WHITE ? 0 : 0.6f;
            rb.growTicks = 3;
        }
    }

    static void sound(Vec3 at, String id, float volume, float pitch) {
        FxSound.play(id, at, volume, pitch);
    }

    static void later(int ticks, Runnable r) {
        VfxEmitter.later(ticks, r);
    }

    static void spawn(VfxEmitter e) {
        VfxRenderer.add(e);
    }
}
