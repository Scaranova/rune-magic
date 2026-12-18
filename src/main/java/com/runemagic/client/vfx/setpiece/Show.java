package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.vfx.FxClient;
import com.runemagic.client.vfx.FxContext;
import com.runemagic.client.vfx.FxSound;
import com.runemagic.client.vfx.FxSource;
import com.runemagic.client.vfx.GearCircle;
import com.runemagic.client.vfx.VfxDecal;
import com.runemagic.client.vfx.VfxEmitter;
import com.runemagic.client.vfx.VfxMesh;
import com.runemagic.client.vfx.VfxParticle;
import com.runemagic.client.vfx.VfxRibbon;
import com.runemagic.client.vfx.VfxSculpt;
import com.runemagic.client.vfx.VfxSprite;
import com.runemagic.client.vfx.VfxTextures;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * One spectacle cast as its set piece sees it: where it happens, its colours and pools, and the shapes the pieces are
 * built from. Everything goes through the cast's budget ({@link FxContext}), and nothing here carries a tell or a hit:
 * it is all decoration round what the server says.
 */
public final class Show {

    /** A colour set: the element's own, a white-hot core and its shade. */
    public record Tone(int rgb, int hot, int dark) {
    }

    public static Tone tone(String element) {
        return switch (element) {
            case "fire" -> new Tone(0xFF7A1E, 0xFFE6A0, 0x501000);
            case "frost" -> new Tone(0x9FDCFF, 0xF4FCFF, 0x2A5080);
            case "storm" -> new Tone(0xB8B4FF, 0xFFFFFF, 0x3A2A80);
            case "earth" -> new Tone(0xC89A5A, 0xFFE0B0, 0x3A2A18);
            case "life" -> new Tone(0x7CFF8A, 0xF0FFE0, 0x1C5A2C);
            case "void" -> new Tone(0xB070FF, 0xE8D0FF, 0x14061E);
            case "blood" -> new Tone(0xE02838, 0xFF9090, 0x3A0006);
            default -> new Tone(0xFFC247, 0xFFF2C0, 0x6A4A10);
        };
    }

    public final int seed, caster;
    public final String id, element;
    public final boolean cw;
    /** The caster's feet and the flat direction they aimed in. */
    public final Vec3 feet, aim, side;
    public final Tone tone;
    public final boolean local;
    /** Whether this viewer may have their sky changed (never one the caster could harm). */
    public final boolean sky;
    public final FxContext ctx;
    public final Random rnd;
    public final long born;

    public int impacts;
    /** What its Power runes give ({@link com.runemagic.vfx.BlastForce}). */
    private final float force;
    /** The client tick its barrage's last shell lands: hits until then are shells, not the echo. */
    public long shellsUntil;
    public long firstImpact = -1;
    /** The last place it hit, and roughly how wide. */
    public Vec3 focus;
    public double radius = 6;
    /** Who the last hit reached, by their middles. */
    public List<Vec3> hits = List.of();
    /** The shape waiting for the blow, if any. */
    VfxSculpt held;

    public Show(int seed, int caster, float force, String id, String element, boolean cw, Vec3 feet, Vec3 look, boolean sky, FxContext ctx, long born) {
        this.seed = seed;
        this.caster = caster;
        this.force = force;
        this.id = id;
        this.element = element;
        this.cw = cw;
        this.feet = feet;
        Vec3 flat = new Vec3(look.x, 0, look.z);
        this.aim = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        this.side = new Vec3(-aim.z, 0, aim.x);
        this.tone = tone(element);
        this.local = FxClient.isLocal(caster);
        this.sky = sky;
        this.ctx = ctx;
        this.born = born;
        this.rnd = new Random(seed);
        this.focus = feet.add(aim.scale(10));
    }

    public double radius() {
        return radius;
    }

    public Vec3 focus() {
        return focus;
    }

    public List<Vec3> hits() {
        return hits;
    }

    /** The source the screen filters and shake are asked for with. */
    public FxSource source() {
        return FxClient.source(caster, 3).withForce(force);
    }

    /** A moment the caster's camera may wait for ({@link CinematicDirector#beat}). */
    public void beat(String kind, Vec3 at, double size, int inTicks) {
        if (local) CinematicDirector.beat(kind, at, size, Math.max(0, inTicks));
    }

    public void later(int ticks, Runnable r) {
        VfxEmitter.later(ticks, r);
    }

    public void sound(String sound, Vec3 at, float volume, float pitch) {
        FxSound.play(sound, at, volume, pitch);
    }

    /** The ground under (a little above) a point, or the point itself over the void. */
    public Vec3 on(Vec3 at) {
        Vec3 g = FxContext.ground(at.add(0, 2, 0), 8);
        return g != null ? g : at;
    }

    /** A point {@code r} from {@code centre} at angle {@code a}, on the ground. */
    public Vec3 round(Vec3 centre, double r, double a) {
        return on(centre.add(Math.cos(a) * r, 0, Math.sin(a) * r));
    }

    // ---- flat things ----

    public VfxDecal flat(Vec3 at, double half, VfxSprite sprite, int rgb, int pop, int hold, int fade) {
        return decal(VfxDecal.flat(at, (float) half, sprite, rgb), pop, hold, fade);
    }

    /** A quad in the air, facing along {@code normal}. */
    public VfxDecal plane(Vec3 at, Vec3 normal, double half, VfxSprite sprite, int rgb, int pop, int hold, int fade) {
        Vec3 n = normal.normalize();
        Vec3 u = n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        return decal(new VfxDecal(at, u, u.cross(n).normalize(), (float) half, sprite, rgb), pop, hold, fade);
    }

    private VfxDecal decal(VfxDecal d, int pop, int hold, int fade) {
        d.spectacle = true;
        d.popTicks = pop;
        d.holdTicks = hold;
        d.fadeTicks = fade;
        ctx.add(d, false);
        return d;
    }

    /** A shock ring running out over the ground, {@code delay} ticks from now. */
    public void wave(Vec3 at, double radius, int rgb, int ticks, int delay) {
        later(delay, () -> {
            VfxDecal d = VfxDecal.flat(at.add(0, 0.06, 0), (float) radius, VfxTextures.SHOCKWAVE_RING, rgb);
            d.additive = true;
            d.alpha = 0.85f;
            d.curve = VfxDecal.Curve.BURST;
            d.scaleFrom = 0.05f;
            d.fadeWithGrowth = true;
            decal(d, ticks, 0, 6);
        });
    }

    /** A mark that follows the terrain and stays: scorch, frost sheet, crack web, void stain, moss. */
    public void stain(Vec3 at, double half, VfxSprite sprite, int rgb, int seconds) {
        VfxDecal d = VfxDecal.terrain(at, (float) half, sprite, rgb, 90);
        d.edgeFade = true;
        d.alpha = sprite == VfxTextures.SCORCH ? 0.42f : 0.85f;
        decal(d, 4, seconds * 20, 30);
    }

    // ---- solid-looking things ----

    public VfxMesh mesh(VfxMesh.Shape shape, Vec3 at, double radius, double height, VfxSprite sprite, int rgb, int life) {
        int around = shape == VfxMesh.Shape.DOME || shape == VfxMesh.Shape.TORUS ? 18 : 24;
        int along = shape == VfxMesh.Shape.DOME || shape == VfxMesh.Shape.TORUS ? 6 : 1;
        VfxMesh m = new VfxMesh(shape, at, (float) radius, sprite, life, around, along, shape == VfxMesh.Shape.TORUS ? 0.18 : 1);
        if (height != 0) m.height = (float) height;
        m.rgb = rgb;
        m.alpha = 0.55f;
        m.growTicks = 6;
        m.fadeTicks = Math.min(16, life / 3 + 1);
        ctx.add(m, false);
        return m;
    }

    /** A modelled shape ({@link Sculpts}), or null when effects are off. */
    public VfxSculpt sculpt(float[] vertices, int life, VfxSculpt.Motion motion) {
        VfxSculpt v = new VfxSculpt(vertices, life, motion);
        return ctx.add(v) ? v : null;
    }

    public VfxRibbon ribbon(List<Vec3> points, double width, int life, int... ramp) {
        VfxRibbon r = new VfxRibbon(points, (float) width, life);
        r.spectacle = true;
        r.ramp = ramp;
        r.alpha = 0.85f;
        r.growTicks = 3;
        r.fadeTicks = Math.max(3, life / 4);
        ctx.add(r, false);
        return r;
    }

    /** A beam from {@code a} to {@code b}: a coloured skin round a white-hot line. */
    public void beam(Vec3 a, Vec3 b, double width, int life) {
        List<Vec3> pts = List.of(a, a.lerp(b, 0.5), b);
        ribbon(pts, width, life, tone.hot, tone.rgb, tone.dark).alpha = 0.6f;
        ribbon(pts, width * 0.3, life - 2, 0xFFFFFF, tone.hot);
    }

    /** A jagged bolt. */
    public void bolt(Vec3 a, Vec3 b, double width, int rgb) {
        List<Vec3> pts = new ArrayList<>();
        double wild = Math.min(1.6, a.distanceTo(b) * 0.08);
        for (int s = 0; s <= 8; s++) {
            Vec3 q = a.lerp(b, s / 8.0);
            pts.add(s == 0 || s == 8 ? q : q.add((rnd.nextDouble() - 0.5) * 2 * wild, (rnd.nextDouble() - 0.5) * wild,
                    (rnd.nextDouble() - 0.5) * 2 * wild));
        }
        // The narrow channel strikes first. Leave colour in the sheath where several bolts meet.
        VfxRibbon sheath = ribbon(pts, width, 8, rgb);
        sheath.flicker = true;
        sheath.alpha = 0.44f;
        sheath.taper(1, 0.58f);
        VfxRibbon core = ribbon(pts, width * 0.26, 6, 0xFFFFFF, rgb);
        core.growTicks = 1;
        core.taper(1, 0.6f);
    }

    /** A tapering spike (stone, ice, rib) from {@code base} to {@code tip}. */
    public void spike(Vec3 base, Vec3 bow, Vec3 tip, double width, int life, int light, int shade) {
        VfxRibbon r = ribbon(List.of(base, base.lerp(tip, 0.5).add(bow), tip), width, life, light, shade);
        r.additive = false;
        r.alpha = 0.95f;
        r.taper(1, 0.05f);
    }

    /** Points winding round {@code c}: radius {@code r0} to {@code r1}, height {@code h0} to {@code h1}. */
    public static List<Vec3> spiral(Vec3 c, double r0, double r1, double h0, double h1, double turns, double phase) {
        List<Vec3> pts = new ArrayList<>();
        for (int s = 0; s <= 24; s++) {
            double t = s / 24.0, a = phase + t * turns * Math.PI * 2, r = r0 + (r1 - r0) * t;
            pts.add(c.add(Math.cos(a) * r, h0 + (h1 - h0) * t, Math.sin(a) * r));
        }
        return pts;
    }

    /** Points of an arch from {@code a} to {@code b}, {@code lift} high. */
    public static List<Vec3> arch(Vec3 a, Vec3 b, double lift) {
        List<Vec3> pts = new ArrayList<>();
        for (int s = 0; s <= 14; s++) {
            double t = s / 14.0;
            pts.add(a.lerp(b, t).add(0, Math.sin(t * Math.PI) * lift, 0));
        }
        return pts;
    }

    public void gear(Vec3 at, Vec3 normal, double radius, int hold, int rgb, int planets, double degPerTick) {
        GearCircle g = new GearCircle(at, normal, (float) radius);
        g.tier = 2;
        g.rgb = rgb;
        g.planets = planets;
        g.degPerTick = (float) degPerTick;
        g.holdTicks = hold;
        g.fadeTicks = 14;
        g.spectacle = true;
        g.spawn(ctx);
    }

    // ---- particles ----

    public void flash(Vec3 at, double size, int rgb, double alpha, int life) {
        ctx.flash(at, (float) size, rgb, (float) alpha, life);
    }

    private VfxParticle particle(Vec3 at, VfxSprite sprite, int[] ramp, boolean additive, double size, int life) {
        VfxParticle p = ctx.particle(at, sprite, ramp, additive, (float) size, ctx.life(life));
        ctx.add(p, false);
        return p;
    }

    /** Thrown out from a point. */
    public void burst(Vec3 at, int n, VfxSprite sprite, boolean additive, double size, int life, double speed, double up,
                      double gravity, int... ramp) {
        for (int i = 0; i < n; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, v = speed * (0.4 + 0.6 * ctx.geo.nextDouble());
            VfxParticle p = particle(at, sprite, ramp, additive, size, life);
            FxContext.velocity(p, new Vec3(Math.cos(a) * v, up * ctx.geo.nextDouble(), Math.sin(a) * v));
            p.gravity = gravity;
            p.drag = 0.94;
        }
    }

    /** Welling up over a disc for {@code ticks}. */
    public void fountain(Vec3 at, int ticks, int per, double radius, VfxSprite sprite, boolean additive, double size, int life,
                         double vy, int... ramp) {
        VfxEmitter.later(0, () -> com.runemagic.client.vfx.VfxRenderer.add(VfxEmitter.of(age -> {
            for (int i = 0; i < per; i++) {
                double a = ctx.geo.nextDouble() * Math.PI * 2, r = Math.sqrt(ctx.geo.nextDouble()) * radius;
                VfxParticle p = particle(at.add(Math.cos(a) * r, ctx.geo.nextDouble(), Math.sin(a) * r), sprite, ramp,
                        additive, size, life);
                FxContext.velocity(p, new Vec3(ctx.geo.nextGaussian() * 0.02, vy * (0.6 + 0.6 * ctx.geo.nextDouble()),
                        ctx.geo.nextGaussian() * 0.02));
            }
            return age < ticks;
        })));
    }

    /** Drawn in to a point, arriving as they die. */
    public void inward(Vec3 at, int n, double radius, VfxSprite sprite, boolean additive, double size, int life, int... ramp) {
        for (int i = 0; i < n; i++) {
            double a = ctx.geo.nextDouble() * Math.PI * 2, y = ctx.geo.nextDouble() * radius * 0.6;
            Vec3 from = at.add(Math.cos(a) * radius, y, Math.sin(a) * radius);
            VfxParticle p = particle(from, sprite, ramp, additive, size, life);
            FxContext.velocity(p, at.subtract(from).scale(1.0 / Math.max(1, p.life)));
            p.stretch = 1;
        }
    }

    /** Something flying from {@code from} to {@code to} in {@code ticks}, a bright head on a long tail. */
    public void comet(Vec3 from, Vec3 to, int ticks, double width, int... ramp) {
        Vec3[] prev = {from};
        com.runemagic.client.vfx.VfxRenderer.add(VfxEmitter.of(age -> {
            Vec3 head = from.lerp(to, Math.min(1, (age + 1.0) / Math.max(1, ticks)));
            ribbon(List.of(prev[0], head), width, 12, ramp);
            particle(head, VfxTextures.SOFT_DOT, ramp, true, width * 2.4, 2);
            prev[0] = head;
            return age + 1 < ticks;
        }));
    }
}
