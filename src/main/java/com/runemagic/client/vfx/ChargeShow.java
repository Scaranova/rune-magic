package com.runemagic.client.vfx;

import com.runemagic.client.cinematic.CinematicDirector;
import com.runemagic.client.vfx.setpiece.Show;
import com.runemagic.vfx.ChargeFx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * One charge as everyone near by sees it, built from parts that combine: the power says how many stages it
 * has, the shape the geometry at the wand, the element the matter that gathers ({@link ChargeMotes}), the effect the
 * way it flows. The circles are drawn afresh each frame round the caster as they stand now. Everything grows until the
 * server says ready; then the circles snap into line, lock, and idle armed until the cast or the fizzle.
 */
final class ChargeShow {

    /** What a frame is drawn round: the caster's eyes, aim, feet and wand, and whether this is the viewer's own view. */
    record Pose(Vec3 eyes, ShapeFx.Frame f, Vec3 feet, Vec3 wand, boolean inside) {
        Vec3 body() {
            return feet.add(0, 1.05, 0);
        }

        /** How far {@code at} is beside the line of sight, in blocks. */
        double off(Vec3 at) {
            Vec3 d = at.subtract(eyes);
            return d.subtract(f.look().scale(d.dot(f.look()))).length();
        }
    }

    final ChargeFx packet;
    final int tier;
    final Show.Tone tone;
    final String element, shape;
    final boolean cw, well, uplift, trigger, soft, overcharged;
    private final boolean andesite;
    private final int sigil;
    private final ChargeMotes motes;
    private final ChargeSound sound;
    private final VfxMesh column;

    /** Real ticks since the start, since ready and since the end; the last two -1 until then. */
    int age, sinceReady = -1, sinceEnd = -1;
    /** Ticks the caster has not been seen holding the wand. */
    int idle;
    private boolean fizzle, full = true;
    private double endP, groundY = Double.NaN, pGroundY = Double.NaN;

    ChargeShow(ChargeFx p) {
        packet = p;
        tier = ChargePlan.tier(p.power(), (p.flags() & ChargeFx.MASSIVE) != 0);
        element = FxLook.path(p.element());
        shape = (p.flags() & ChargeFx.ZENITH) != 0 ? "pillar" : FxLook.path(p.shape());
        tone = Show.tone(element);
        cw = p.cw();
        well = (p.flags() & ChargeFx.WELL) != 0;
        uplift = (p.flags() & ChargeFx.UPLIFT) != 0;
        trigger = (p.flags() & ChargeFx.TRIGGER) != 0;
        overcharged = (p.flags() & ChargeFx.OVERCHARGE) != 0;
        soft = element.equals("life") && cw;
        sigil = List.of("fire", "frost", "storm", "earth", "life", "void").indexOf(element);
        Entity e = entity();
        andesite = e instanceof LivingEntity l && net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(l.getUseItem().getItem()).getPath().startsWith("andesite");
        motes = new ChargeMotes(this);
        sound = new ChargeSound(this);
        column = new VfxMesh(VfxMesh.Shape.CYLINDER, p.origin(), 1, VfxTextures.AURORA, Integer.MAX_VALUE, 20, 1, 1);
        column.fadeTicks = 0;
        column.uRepeat = 8;
        column.vScroll = -0.03f;
        column.spin = cw ? 2 : -2;
        column.rim = 0.25f;
    }

    private Entity entity() {
        var level = Minecraft.getInstance().level;
        return level == null ? null : level.getEntity(packet.caster());
    }

    // ---- life ----

    void ready() {
        if (sinceReady >= 0) return;
        sinceReady = 0;
        Pose at = pose(1);
        motes.ready(at);
        sound.ready(at.wand());
    }

    void end(boolean fizzled) {
        endP = progress(0);
        sinceEnd = 0;
        fizzle = fizzled;
        sound.stop();
        if (fizzled) {
            motes.fizzle(pose(1), endP);
            sound.fizzle(pose(1).wand(), endP);
        }
    }

    /** One tick; false once nothing is left to draw. {@code near}: one of the few drawn in full. */
    boolean tick(boolean near) {
        age++;
        if (sinceReady >= 0) sinceReady++;
        if (sinceEnd >= 0) return ++sinceEnd < (fizzle ? ChargePlan.FIZZLE : ChargePlan.CAST_OUT);
        full = near;
        Entity e = entity();
        boolean held = e instanceof LivingEntity l ? l.isUsingItem() : age <= packet.ticks();
        idle = held ? 0 : idle + 1;
        Pose at = pose(1);
        Vec3 g = FxContext.ground(at.feet(), 3);
        pGroundY = groundY;
        groundY = g == null ? Double.NaN : g.y;
        if (near) motes.tick(at);
        sound.tick(at.wand());
        return true;
    }

    /** The charged fraction now; it only reaches 1 when the server says so. */
    double progress(float partial) {
        if (sinceEnd >= 0) return endP;
        if (sinceReady >= 0) return 1;
        return Math.min(0.99, (age + partial) / Math.max(1, packet.ticks()));
    }

    boolean isReady() {
        return sinceReady >= 0;
    }

    double distance() {
        return FxClient.cameraDistance(packet.origin());
    }

    Pose pose(float partial) {
        Entity e = entity();
        Vec3 eyes = e == null ? packet.origin() : e.getEyePosition(partial);
        Vec3 look = e == null ? packet.direction() : e.getViewVector(partial);
        Vec3 feet = e == null ? packet.origin().subtract(0, 1.6, 0) : e.getPosition(partial);
        ShapeFx.Frame f = ShapeFx.Frame.of(look);
        boolean inside = e != null && FxClient.isLocal(e.getId()) && Minecraft.getInstance().options.getCameraType().isFirstPerson()
                && !CinematicDirector.isPlaying() && CinematicDirector.fixedPose == null;
        return new Pose(eyes, f, feet, FxClient.tip(eyes, f.look()).add(f.look().scale(0.25)), inside);
    }

    // ---- drawing ----

    // this frame's state, so the parts below stay short
    private Pose at;
    private double p, g, turn, since, breath, size, light;

    void frame(float partial, boolean frozen) {
        double far = distance();
        if (far > (tier == ChargePlan.MASSIVE ? 128 : 96)) return;
        if (frozen) partial = 1;
        at = pose(partial);
        p = progress(partial);
        g = ChargePlan.grow(p);
        since = sinceReady < 0 ? -1 : sinceReady + partial;
        breath = since < ChargePlan.LOCK ? 0 : ChargePlan.breath(since - ChargePlan.LOCK);
        size = since < 0 ? 1 : ChargePlan.jolt(since) * (1 + 0.025 * breath);
        light = since < 0 ? 0.35 + 0.65 * p : 1;
        turn = 1;
        if (sinceEnd >= 0) {
            double t = FxMath.clamp01((sinceEnd + partial) / (fizzle ? ChargePlan.FIZZLE : ChargePlan.CAST_OUT));
            // a cast throws the circles outward; a fizzle lets them fall in on themselves, turning back
            size *= fizzle ? 1 - FxMath.collapse(t) : 1 + 0.9 * FxMath.burst(t);
            light *= fizzle ? 1 - 0.4 * t : 1 - t;
            turn = fizzle ? 1 - 0.8 * t : 1;
        }
        if (!cw) turn = -turn;
        wand();
        double beauty = FxClient.beauty(packet.caster(), at.wand());
        if (!full || beauty <= 0) return;
        shape();
        // beyond this distance only the big strokes are worth drawing
        boolean detail = far < 48;
        if (tier >= ChargePlan.MEDIUM) feet(detail);
        if (tier >= ChargePlan.LARGE) {
            if (!at.inside()) back(detail);
            runes();
        }
        if (tier == ChargePlan.MASSIVE) massive(detail);
        if (tier >= ChargePlan.MEDIUM && element.equals("life")) vines();
    }

    /** Degrees turned by a circle that goes from {@code w0} to {@code w1} degrees a tick, locked once ready. */
    private double angle(double w0, double w1) {
        double a = ChargePlan.turned(p, packet.ticks(), w0, w1);
        return (since < 0 ? a : ChargePlan.locked(a, since)) * turn;
    }

    private void circle(Vec3 c, Vec3 u, Vec3 v, double half, VfxSprite sprite, int rgb, double deg, boolean additive, double alpha) {
        half *= size;
        // from inside, the same light sits on the eyes: fainter, so the view stays usable
        if (at.inside()) alpha *= additive ? 0.55 : 0.6;
        // a massive cast's ground rings fill the lower half of the caster's own view: fainter still
        if (at.inside() && tier == ChargePlan.MASSIVE && Math.abs(u.y) + Math.abs(v.y) < 0.01) alpha *= 0.2;
        if (half < 0.01 || alpha < 0.01) return;
        VfxDecal d = new VfxDecal(c, u, v, (float) half, sprite, rgb);
        d.angle = d.pAngle = (float) deg;
        d.additive = additive;
        d.alpha = (float) Math.min(1, alpha * light);
        VfxRenderer.draw(d);
        // armed: the metal itself glows, gently breathing
        if (since >= 0 && !additive && sprite != VfxTextures.SOFT_DOT) {
            VfxDecal lit = new VfxDecal(c, u, v, (float) half, sprite, tone.hot());
            lit.angle = lit.pAngle = d.angle;
            lit.additive = true;
            lit.alpha = (float) (d.alpha * (0.3 + 0.2 * breath) * (at.inside() ? 0.25 : 1));
            VfxRenderer.draw(lit);
        }
    }

    /** A circle across the aim; in the caster's own view never over the crosshair. */
    private void facing(Vec3 c, double half, VfxSprite sprite, int rgb, double deg, boolean additive, double alpha) {
        if (at.inside()) half = ChargePlan.clear(half, at.off(c));
        circle(c, at.f().right(), at.f().up(), half, sprite, rgb, deg, additive, alpha);
    }

    private static final Vec3 EAST = new Vec3(1, 0, 0), NORTH = new Vec3(0, 0, -1), UP = new Vec3(0, 1, 0);

    private void flat(Vec3 c, double half, VfxSprite sprite, int rgb, double deg, boolean additive, double alpha) {
        circle(c, EAST, NORTH, half, sprite, rgb, deg, additive, alpha);
    }

    private VfxSprite metal() {
        return andesite ? VfxTextures.GLYPH_ANDESITE : VfxTextures.GLYPH_BRASS;
    }

    private void sigil(Vec3 c, Vec3 u, Vec3 v, double half, double alpha) {
        if (sigil < 0) return;
        VfxDecal d = new VfxDecal(c, u, v, (float) (half * size), VfxTextures.ELEMENT_SIGIL, tone.rgb());
        d.frame = sigil;
        d.additive = true;
        d.alpha = (float) Math.min(1, alpha * light);
        VfxRenderer.draw(d);
    }

    /** Half size of the circles at the wand now. */
    private double wandSize() {
        // one block before the viewer's own eyes a circle looks far bigger than on somebody else
        return new double[]{0.3, 0.36, 0.42, 0.5}[tier] * g * (at.inside() ? 0.3 : 1);
    }

    /** Every charge: the wand's own cogs spinning up, its circle, and its glow in the element's colour. */
    private void wand() {
        Vec3 c = at.wand(), look = at.f().look();
        double half = wandSize();
        double glow = (0.15 + 0.5 * p + (since >= 0 ? 0.15 * breath : 0)) * (soft ? 0.8 : 1) * (at.inside() ? 0.6 : 1);
        facing(c.add(look.scale(0.02)), half * 2.1, VfxTextures.SOFT_DOT, tone.rgb(), 0, true, glow);
        facing(c, half, metal(), 0xFFFFFF, angle(4, 26), false, 1);
        // two small cogs meshing on the shaft, each turning against its neighbour
        Vec3 shaft = c.subtract(look.scale(0.3)).subtract(0, 0.06, 0);
        double cog = 0.05 + 0.035 * g;
        facing(shaft.add(at.f().right().scale(cog * 0.9)), cog, VfxTextures.PLANET_COG, 0xFFFFFF, angle(10, 60), false, 1);
        facing(shaft.subtract(at.f().right().scale(cog * 0.9)), cog, VfxTextures.PLANET_COG, 0xFFFFFF, -angle(10, 60) + 22, false, 1);
        double gem = ChargePlan.birth(p, 0.15, 0.4);
        sigil(c.add(look.scale(0.03)), at.f().right(), at.f().up(), Math.min(half * 0.45, 0.2) * gem, 0.9);
        if (trigger) outerGear(c.subtract(look.scale(0.02)), half * 1.4);
        if (since >= 0) star(c.add(look.scale(0.04)), half);
    }

    /**
     * Only once ready, at every size, distance and quality, and the one sign that the spell can go: the circle turns
     * white-hot and stands in a crown of slowly wheeling rays. Not dimmed in the caster's own view: the wand is beside
     * the aim, and the rays stop short of it.
     */
    private void star(Vec3 c, double half) {
        double open = FxMath.pop(FxMath.clamp01(since / ChargePlan.LOCK)) * size, glow = 0.75 + 0.25 * breath;
        double reach = half * 2.4;
        if (at.inside()) reach = ChargePlan.clear(reach, at.off(c));
        half = Math.min(half, reach / 1.8);
        glow(c, reach * 1.25 * open, VfxTextures.SOFT_DOT, tone.hot(), 0.7 * glow);
        glow(c, half * 0.8 * open, VfxTextures.SOFT_DOT, 0xFFFFFF, glow);
        glow(c, half * 1.22 * open, VfxTextures.CIRCLE_TICKS, 0xFFFFFF, glow);
        for (int i = 0; i < ChargePlan.RAYS; i++) {
            double a = Math.PI * 2 * i / ChargePlan.RAYS + Math.toRadians(since * 0.9) * (cw ? 1 : -1);
            Vec3 out = at.f().right().scale(Math.cos(a)).add(at.f().up().scale(Math.sin(a)));
            // long and short in turn, the long ones breathing
            double end = i % 2 == 0 ? reach * (0.88 + 0.12 * breath) : reach * 0.74;
            List<Vec3> ray = List.of(c.add(out.scale(half * 1.1 * open)), c.add(out.scale(Math.max(half * 1.15, end) * open)));
            ray(ray, half * 0.2, tone.rgb(), 0.85 * glow);
            ray(ray, half * 0.08, 0xFFFFFF, glow);
        }
    }

    private void glow(Vec3 c, double half, VfxSprite sprite, int rgb, double alpha) {
        VfxDecal d = new VfxDecal(c, at.f().right(), at.f().up(), (float) half, sprite, rgb);
        d.additive = true;
        d.alpha = (float) Math.min(1, alpha * light * (soft ? 0.8 : 1));
        VfxRenderer.draw(d);
    }

    private void ray(List<Vec3> points, double width, int rgb, double alpha) {
        VfxRibbon r = new VfxRibbon(points, (float) width, 100);
        r.ramp = new int[]{rgb};
        r.taper(1.3f, 0.05f); // to a point
        r.headAlpha = 0.5f;
        r.alpha = (float) Math.min(1, alpha * light);
        VfxRenderer.draw(r);
    }

    /** A triggered spell: an outer gear that ticks round one tooth at a time, with its hand. */
    private void outerGear(Vec3 c, double half) {
        double born = ChargePlan.birth(p, 0.1, 0.3);
        double deg = (since < 0 ? motes.teeth() * 11.25 : ChargePlan.locked(motes.teeth() * 11.25, since)) * turn;
        facing(c, half * born, VfxTextures.CIRCLE_TICKS, tone.rgb(), deg, true, 0.9);
        double reach = at.inside() ? ChargePlan.clear(half, at.off(c)) : half;
        double a = Math.toRadians(deg);
        // the sprite points along +v and is four times as long as wide
        VfxDecal hand = new VfxDecal(c.add(at.f().up().scale(Math.cos(a) * reach * 0.45 * born)).subtract(at.f().right().scale(Math.sin(a) * reach * 0.45 * born)),
                at.f().right(), at.f().up(), (float) (reach * 0.11 * born * size), VfxTextures.CLOCK_HAND, 0xFFFFFF);
        hand.aspect = 4;
        hand.angle = hand.pAngle = (float) deg;
        hand.alpha = (float) light;
        VfxRenderer.draw(hand);
    }

    /** The geometry the spell's shape gives the circles at the wand. */
    private void shape() {
        Vec3 c = at.wand(), look = at.f().look(), right = at.f().right(), up = at.f().up();
        double q = wandSize();
        switch (shape) {
            case "line", "beam" -> {
                // lenses in a row down the aim, each turning against the last
                int n = 2 + tier;
                for (int i = 0; i < n; i++) {
                    double b = ChargePlan.birth(p, i * 0.6 / n, 0.35);
                    VfxSprite s = i % 3 == 0 ? VfxTextures.CIRCLE_TICKS : i % 3 == 1 ? VfxTextures.GLYPH_INNER : VfxTextures.CIRCLE_RUNEBAND;
                    facing(c.add(look.scale((0.3 + 0.34 * i) * (0.5 + 0.5 * b))), q * b * (i % 2 == 0 ? 0.95 : 0.7), s,
                            s == VfxTextures.CIRCLE_TICKS ? tone.rgb() : 0xFFFFFF, (i % 2 == 0 ? 1 : -1) * angle(3, 18), s == VfxTextures.CIRCLE_TICKS, 0.95);
                }
            }
            case "cone" -> {
                // a fan of circles that opens as it charges, each facing its own way
                int n = tier == 0 ? 3 : tier == ChargePlan.MASSIVE ? 7 : 5;
                double open = Math.toRadians(14 + 36 * g);
                for (int i = 0; i < n; i++) {
                    double side = 2.0 * i / (n - 1) - 1, b = ChargePlan.birth(p, Math.abs(side) * 0.5, 0.4);
                    Vec3 dir = look.scale(Math.cos(side * open)).add(right.scale(Math.sin(side * open)));
                    Vec3 o = c.add(dir.scale(0.35 + 0.5 * g));
                    Vec3 u = dir.cross(up).normalize();
                    double half = q * 0.55 * b;
                    if (at.inside()) half = ChargePlan.clear(half, at.off(o));
                    circle(o, u, up, half, i % 2 == 0 ? VfxTextures.GLYPH_INNER : VfxTextures.CIRCLE_TICKS, i % 2 == 0 ? 0xFFFFFF : tone.rgb(),
                            (i % 2 == 0 ? 1 : -1) * angle(4, 22), i % 2 != 0, 0.95);
                    if (!at.inside()) thread(c, o, 0.03 + 0.03 * p, 0.5 * b);
                }
            }
            case "sphere", "nova" -> {
                // a shell: rings turning about each other, round the wand for the small ones, round the caster from large up
                boolean body = tier >= ChargePlan.LARGE && !at.inside();
                Vec3 o = body ? at.body() : c;
                double half = body ? (tier == ChargePlan.MASSIVE ? 1.75 : 1.35) * g : q * 1.15;
                if (at.inside()) half = ChargePlan.clear(half, at.off(o));
                for (int i = 0; i < 3; i++) {
                    double b = ChargePlan.birth(p, i * 0.25, 0.4), a = Math.toRadians(angle(2, 9) + i * 60), tilt = 0.5 + i * 0.45;
                    Vec3 u = new Vec3(Math.cos(a), 0, Math.sin(a));
                    Vec3 v = UP.scale(Math.cos(tilt)).add(new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(Math.sin(tilt)));
                    circle(o, u, v, half * (0.8 + 0.2 * b) * Math.min(1, b * 2), i == 1 ? VfxTextures.CIRCLE_RUNEBAND : VfxTextures.CIRCLE_TICKS,
                            i == 1 ? 0xFFFFFF : tone.rgb(), angle(3, 14), i != 1, 0.9 * b);
                }
            }
            case "pillar" -> {
                // a vertical stack over the wand, tied by a thread of light
                int n = at.inside() ? 2 : 2 + tier;
                double step = at.inside() ? 0.13 : 0.26;
                for (int i = 0; i < n; i++) {
                    double b = ChargePlan.birth(p, i * 0.6 / n, 0.35);
                    Vec3 o = c.add(0, (0.12 + step * i) * (0.4 + 0.6 * b), 0);
                    flat(o, (at.inside() ? ChargePlan.clear(q, 0.3) : q) * b * (1 - 0.1 * i), i % 2 == 0 ? VfxTextures.GLYPH_INNER : VfxTextures.CIRCLE_TICKS,
                            i % 2 == 0 ? 0xFFFFFF : tone.rgb(), (i % 2 == 0 ? 1 : -1) * angle(4, 24), i % 2 != 0, 0.95);
                }
                if (!at.inside()) thread(c, c.add(0, (0.3 + step * n) * g, 0), 0.05 + 0.08 * p, 0.7);
            }
            case "trap" -> {
                // a seal pressed into the ground ahead, its corner cogs turning inward
                Vec3 ahead = new Vec3(look.x, 0, look.z);
                ahead = ahead.lengthSqr() < 1e-4 ? Vec3.ZERO : ahead.normalize();
                Vec3 o = ground().add(ahead.scale(1.2 + 0.5 * tier)).add(0, 0.02, 0);
                double half = new double[]{0.6, 0.9, 1.2, 1.6}[tier] * g;
                flat(o, half, VfxTextures.GROUND_CIRCLE, 0xFFFFFF, angle(1, 5), false, 0.9);
                flat(o.add(0, 0.015, 0), half * 0.72, VfxTextures.RETICLE, tone.rgb(), -angle(3, 16), true, 0.95);
                for (int i = 0; i < 4; i++) {
                    double b = ChargePlan.birth(p, 0.2 + i * 0.15, 0.2), a = Math.toRadians(45 + 90 * i);
                    flat(o.add(Math.cos(a) * half * 1.12, 0.03, Math.sin(a) * half * 1.12), half * 0.24 * b, VfxTextures.PLANET_COG, 0xFFFFFF, -angle(8, 40), false, 1);
                }
            }
            case "chain" -> {
                // linked nodes round the wand, joined one after another
                int n = 3 + tier;
                double r = q * 1.25;
                if (at.inside()) r = ChargePlan.clear(r, at.off(c) * 0.8);
                List<Vec3> links = new ArrayList<>();
                for (int i = 0; i <= n; i++) {
                    double b = ChargePlan.birth(p, i * 0.7 / n, 0.25), a = Math.PI * 2 * i / n + Math.toRadians(angle(2, 10));
                    if (b <= 0) break;
                    Vec3 o = c.add(right.scale(Math.cos(a) * r * size)).add(up.scale(Math.sin(a) * r * size));
                    links.add(o);
                    if (i < n) circle(o, right, up, q * 0.3 * b, VfxTextures.PLANET_COG, 0xFFFFFF, (i % 2 == 0 ? 1 : -1) * angle(8, 44), false, 1);
                }
                if (links.size() > 1) thread(links, 0.035 + 0.03 * p, 0.9);
            }
            default -> facing(c.add(look.scale(0.12)), q * 0.8, VfxTextures.RETICLE, tone.rgb(), -angle(3, 16), true, 0.8);
        }
    }

    private void thread(Vec3 a, Vec3 b, double width, double alpha) {
        thread(List.of(a, b), width, alpha);
    }

    private void thread(List<Vec3> points, double width, double alpha) {
        VfxRibbon r = new VfxRibbon(points, (float) width, 100);
        r.ramp = new int[]{tone.rgb()};
        r.alpha = (float) (alpha * light);
        VfxRenderer.draw(r);
    }

    /** The ground under the caster, smooth between ticks; their feet when they are in the air. */
    private Vec3 ground() {
        if (Double.isNaN(groundY)) return at.feet().add(0, 0.03, 0);
        double y = Double.isNaN(pGroundY) || Math.abs(pGroundY - groundY) > 1.5 ? groundY : pGroundY + (groundY - pGroundY) * 0.5;
        return new Vec3(at.feet().x, y, at.feet().z);
    }

    /** Medium and up: the gear circle at the feet. Uplift lifts it off the ground, and rings keep rising out of it. */
    private void feet(boolean detail) {
        double r = new double[]{0, 1.25, 1.75, 2.4}[tier] * g;
        Vec3 c = ground().add(0, uplift ? 0.05 + 0.3 * p : 0.02, 0);
        flat(c, r * 1.5, VfxTextures.SOFT_DOT, tone.rgb(), 0, true, (soft ? 0.25 : 0.35) * p);
        flat(c.add(0, 0.01, 0), r, metal(), 0xFFFFFF, angle(2, 12), false, 1);
        double band = ChargePlan.birth(p, 0.25, 0.3), inner = ChargePlan.birth(p, 0.5, 0.3), mark = ChargePlan.birth(p, 0.1, 0.5);
        flat(c.add(0, 0.02, 0), r * 0.7 * band, VfxTextures.CIRCLE_TICKS, tone.rgb(), -angle(3, 16), true, 0.9);
        sigil(c.add(0, 0.03, 0), EAST, NORTH, r * 0.3 * mark, 0.9);
        if (detail) {
            if (tier >= ChargePlan.LARGE) flat(c.add(0, 0.015, 0), r * 0.84 * band, VfxTextures.CIRCLE_RUNEBAND, 0xFFFFFF, angle(1, 7), false, 1);
            flat(c.add(0, 0.025, 0), r * 0.46 * inner, VfxTextures.GLYPH_INNER, 0xFFFFFF, -angle(4, 24), false, 1);
            int cogs = 2 + tier;
            for (int i = 0; i < cogs; i++) {
                double b = ChargePlan.birth(p, 0.4 + 0.4 * i / cogs, 0.2), a = Math.PI * 2 * i / cogs;
                flat(c.add(Math.cos(a) * r * 1.12 * size, 0.03, Math.sin(a) * r * 1.12 * size), r * 0.16 * b, VfxTextures.PLANET_COG, 0xFFFFFF, -angle(8, 48), false, 1);
            }
            if (trigger) {
                double tick = since < 0 ? motes.teeth() * 11.25 : ChargePlan.locked(motes.teeth() * 11.25, since);
                flat(c.add(0, 0.005, 0), r * 1.32 * band, VfxTextures.CIRCLE_TICKS, tone.rgb(), tick * turn, true, 0.8);
            }
        }
        if (uplift && since < 0) {
            double flow = ChargePlan.turned(p, packet.ticks(), 0.02, 0.09);
            for (int i = 0; i < 1 + tier; i++) {
                double k = (flow + i / (1.0 + tier)) % 1;
                flat(c.add(0, k * (1.2 + 0.6 * tier), 0), r * (0.9 - 0.3 * k), VfxTextures.CIRCLE_TICKS, tone.rgb(), angle(2, 12), true,
                        Math.sin(k * Math.PI) * (at.inside() ? 0.35 : 0.8));
            }
        } else if (since < 0 && sinceEnd < 0) {
            // clockwise pushes rings out, counter-clockwise draws them in, ever faster
            double k = ChargePlan.turned(p, packet.ticks(), 0.03, 0.12) % 1;
            if (!cw) k = 1 - k;
            flat(c.add(0, 0.04, 0), r * (0.5 + 1.1 * k), VfxTextures.SHOCKWAVE_RING, tone.rgb(), 0, true, (soft ? 0.35 : 0.7) * Math.sin(k * Math.PI));
        }
    }

    /** Large and up: a second circle standing behind the caster. */
    private void back(boolean detail) {
        Vec3 flatLook = new Vec3(at.f().look().x, 0, at.f().look().z);
        if (flatLook.lengthSqr() < 1e-4) flatLook = at.f().up();
        Vec3 c = at.feet().add(0, 1.35, 0).subtract(flatLook.normalize().scale(0.7)), u = at.f().right();
        double b = ChargePlan.birth(p, 0.2, 0.35), r = (tier == ChargePlan.MASSIVE ? 1.55 : 1.1) * g * b;
        Vec3 n = flatLook.normalize().scale(-0.01);
        circle(c, u, UP, r, metal(), 0xFFFFFF, angle(2, 14), false, 1);
        circle(c.add(n), u, UP, r * 0.66, VfxTextures.CIRCLE_TICKS, tone.rgb(), -angle(3, 18), true, 0.9);
        if (detail) circle(c.add(n.scale(2)), u, UP, r * 0.83, VfxTextures.CIRCLE_RUNEBAND, 0xFFFFFF, -angle(1, 8), false, 1);
        circle(c.add(n.scale(-1)), u, UP, r * 1.5, VfxTextures.SOFT_DOT, tone.rgb(), 0, true, 0.35 * p);
    }

    /** Large and up: the element's runes in orbit round the caster. */
    private void runes() {
        if (sigil < 0) return;
        int n = tier == ChargePlan.MASSIVE ? 8 : 5;
        double turned = Math.toRadians(angle(2, 11)), r = (tier == ChargePlan.MASSIVE ? 1.7 : 1.3) * (cw ? 0.8 + 0.3 * p : 1.25 - 0.4 * p);
        for (int i = 0; i < n; i++) {
            double b = ChargePlan.birth(p, 0.25 + 0.5 * i / n, 0.15), a = turned + Math.PI * 2 * i / n;
            if (b <= 0) continue;
            Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
            double y = (at.inside() ? 0.65 : 1.1) + (uplift ? 0.5 * p : 0) + 0.12 * Math.sin(a * 2);
            sigil(at.feet().add(out.scale(r)).add(0, y, 0), new Vec3(-out.z, 0, out.x), UP, (0.1 + 0.1 * g) * b, at.inside() ? 0.5 : 1);
        }
    }

    /** Life: two vines climbing round the caster. */
    private void vines() {
        double high = (at.inside() ? 1.1 : 2.1) * p, r = 0.75;
        int n = 14;
        for (int side = 0; side < 2; side++) {
            List<Vec3> points = new ArrayList<>();
            for (int i = 0; i <= n; i++) {
                double k = i / (double) n, a = side * Math.PI + k * high * 2.6 * (cw ? 1 : -1);
                points.add(ground().add(Math.cos(a) * r * size, k * high, Math.sin(a) * r * size));
            }
            VfxRibbon v = new VfxRibbon(points, 0.24f, 100).tiled(VfxTextures.VINE, 1.2f, 0);
            v.ramp = new int[]{cw ? 0x9BE36A : 0xB8435A};
            v.additive = false;
            v.alpha = (float) (light * Math.min(1, p * 3));
            VfxRenderer.draw(v);
        }
    }

    /** Heights over the feet of the stacked circles: none at eye level, so the caster sees past them. */
    private static final double[] STACK = {0.5, 2.7, 3.6, 4.6, 5.8}, STACK_SIZE = {1.9, 1.5, 1.9, 1.3, 2.2};

    /** Massive: circles assembling one after another, a ring spreading on the ground, an aura, the sky answering. */
    private void massive(boolean detail) {
        Vec3 g0 = ground();
        for (int i = 0; i < STACK.length; i++) {
            double b = ChargePlan.birth(p, 0.1 + 0.16 * i, 0.18);
            if (b <= 0) continue;
            // each drops into place from above
            Vec3 c = g0.add(0, STACK[i] + (1 - b) * 1.6, 0);
            double r = STACK_SIZE[i] * (0.4 + 0.6 * g) * (0.6 + 0.4 * b);
            boolean metal = i % 2 == 0;
            flat(c, r, metal ? metal() : VfxTextures.CIRCLE_RUNEBAND, 0xFFFFFF, (metal ? 1 : -1) * angle(2, 16), false, b);
            if (detail) flat(c.add(0, 0.02, 0), r * 0.7, VfxTextures.CIRCLE_TICKS, tone.rgb(), (metal ? -1 : 1) * angle(3, 20), true, 0.9 * b);
        }
        double wide = 2.6 + 4.4 * p;
        flat(g0.add(0, 0.01, 0), wide, VfxTextures.CIRCLE_TICKS, tone.rgb(), angle(0.4, 2), true, 0.75);
        flat(g0.add(0, 0.015, 0), wide * 0.94, VfxTextures.CIRCLE_RUNEBAND, 0xFFFFFF, -angle(0.3, 1.5), false, 0.8);

        // the aura column: from inside, a faint veil
        column.centre = g0;
        column.radius = (float) (1.5 * (0.5 + 0.5 * g) * size);
        column.height = (float) (1.5 + 8.5 * p);
        column.age = age;
        column.rgb = tone.rgb();
        column.alpha = (float) ((at.inside() ? 0.1 : 0.2 + 0.4 * p + 0.1 * breath) * light);
        VfxRenderer.draw(column);

        // the sky
        double far = ChargePlan.birth(p, 0.15, 0.85);
        Vec3 sky = g0.add(0, 26, 0);
        flat(sky, 3 + 11 * far, VfxTextures.SKY_GEAR, 0xFFFFFF, angle(0.5, 4), false, 0.8 * far);
        flat(sky.add(0, -0.1, 0), 4 + 14 * far, VfxTextures.CLOUD_RING, tone.rgb(), -angle(0.4, 3), true, 0.8 * far);
        flat(sky.add(0, -0.2, 0), 2 + 8 * far, VfxTextures.CIRCLE_TICKS, tone.rgb(), -angle(1, 6), true, far);
        double ray = ChargePlan.birth(p, 0.55, 0.45);
        if (ray > 0) {
            Vec3 foot = at.inside() ? g0.add(0, 6, 0) : g0.add(0, 5.5, 0);
            thread(sky, sky.add(foot.subtract(sky).scale(ray)), 0.25 + 1.1 * p, (0.3 + 0.2 * breath) * ray);
            thread(sky, sky.add(foot.subtract(sky).scale(ray)), 0.08 + 0.25 * p, 0.6 * ray);
        }
    }
}
