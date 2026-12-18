package com.runemagic.client.vfx;

import com.runemagic.RuneData;
import com.runemagic.WandItem;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.Spell;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.WandSpec;
import com.runemagic.vfx.CastFx;
import com.runemagic.vfx.FxEffect;
import com.runemagic.vfx.FxImpact;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What makes a small or medium spell its own (docs/VFX-PASS2.md section 10). Every part is keyed on what the spell
 * has (shape, elements, stats, triggers, the wand's delivery), never on a template's name, so a player's own grid with
 * the same parts gets the same look. Cosmetic only.
 */
final class SignatureFx {

    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int VIOLET = 0xB070FF, PALE_VIOLET = 0xE8D0FF, BRASS = 0xFFC247;
    private static final int[] FLAMES = {0xFFF2C0, 0xFFA030, 0xE0401A};

    /** Barrier entities already given a structure. */
    private static final Set<Integer> claimed = new HashSet<>();

    private SignatureFx() {
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private static boolean has(List<ShapeFx.Layer> layers, String element) {
        for (ShapeFx.Layer l : layers) if (l.element() != null && path(l.element().id()).equals(element)) return true;
        return false;
    }

    // ---- at the cast: what only the grid knows ----

    static void cast(CastFx fx, Vec3 tip) {
        if (!(HitFx.entity(fx.caster()) instanceof LivingEntity caster)) return;
        ItemStack stack = caster.getMainHandItem().getItem() instanceof WandItem ? caster.getMainHandItem() : caster.getOffhandItem();
        RuneRegistry reg = RuneData.client();
        if (reg == null || !(stack.getItem() instanceof WandItem wand)) return;
        WandSpec spec = reg.wand(wand.specId());
        if (spec == null) return;
        CompileResult r = new SpellCompiler(reg).compile(WandItem.grid(stack, spec), spec);
        if (!r.ok()) return;
        for (Spell.Effect e : r.spell().effects()) {
            String shape = path(e.shapeId());
            if (spec.traits().delivery().equals("barrier")) {
                ward(caster, e, shape, fx);
                continue;
            }
            // split void darts leave from their own planet circles
            if (shape.equals("point") && e.stat("projectiles", 0) > 0 && e.elements().stream().anyMatch(x -> path(x.elementId()).equals("void"))) {
                ShapeFx.Frame f = ShapeFx.Frame.of(fx.look());
                for (int side = -1; side <= 1; side += 2) {
                    GearCircle g = new GearCircle(tip.add(f.right().scale(0.55 * side)), f.look(), 0.34f);
                    g.tier = 1;
                    g.planets = 3;
                    g.degPerTick = 14 * side;
                    g.holdTicks = 10;
                    g.spawn(new FxContext(fx.seed() + side, 0, 1, false, 64));
                }
            }
        }
    }

    // ---- at each impact ----

    static void impact(FxContext ctx, List<ShapeFx.Layer> layers, FxImpact fx, String shape, Vec3 start) {
        FxEffect e = fx.effect();
        ShapeFx.Layer p = ShapeFx.primary(layers);
        if (p.element() == null) return;
        String element = path(p.element().id());
        int rgb = p.look().tint();
        Vec3 end = fx.end();
        if (start.distanceToSqr(end) < 0.25 && !shape.equals("sphere")) return;
        switch (shape) {
            case "line" -> {
                if (e.stat("width", 1) >= 1.5) furrow(ctx, layers, start, end, (float) Math.min(3, e.stat("width", 1)));
                if (element.equals("storm")) {
                    // a rail is long and doubly charged: Lightning Lance also reaches far, with a single storm rune
                    int storms = e.elements().stream().filter(el -> path(el.id()).equals("storm")).mapToInt(FxEffect.Element::count).sum();
                    if (storms >= 2 && e.stat("range", 12) >= 22) rail(ctx, start, end, rgb);
                    else lance(ctx, start, end, rgb, p.element().rpm(), p.cw());
                }
            }
            case "sphere" -> {
                double radius = e.stat("radius", 3);
                if (element.equals("void") && p.look().inward()) collapse(ctx, end, (float) radius, (int) e.stat(FxEffect.DELAY_STAT, 0));
                if (element.equals("storm") && fx.depth() > 0) thunderclap(ctx, end, (float) radius);
            }
            case "point" -> {
                // blink is the void element's own stat, not the shape's
                if (e.elements().stream().anyMatch(el -> el.cw() && el.stat("blink", 0) > 0)) blink(ctx, fx.caster(), start, end);
                else if (element.equals("void") && e.stat("projectiles", 0) > 0) dart(ctx, start, end, e);
                else if (element.equals("fire") && fx.depth() == 0) comet(ctx, start, end, e);
            }
            default -> {
            }
        }
    }

    private static VfxRibbon ribbon(List<Vec3> pts, float width, int life, VfxSprite sprite, int rgb, boolean additive, float alpha) {
        VfxRibbon r = new VfxRibbon(pts, width, life);
        r.sprite = sprite;
        r.ramp = new int[]{rgb};
        r.additive = additive;
        r.alpha = alpha;
        r.fadeTicks = 8;
        r.growTicks = 2;
        VfxRenderer.add(r);
        return r;
    }

    private static VfxDecal mark(Vec3 at, float half, VfxSprite sprite, int rgb, int hold, boolean additive) {
        VfxDecal d = VfxDecal.flat(at, half, sprite, rgb);
        d.additive = additive;
        d.holdTicks = hold;
        d.fadeTicks = 10;
        d.tell = true;
        VfxRenderer.add(d);
        return d;
    }

    /** A decal standing up and facing {@code normal} (horizontal or not). */
    private static VfxDecal standing(Vec3 at, Vec3 normal, float half, VfxSprite sprite, int rgb, int hold, boolean additive) {
        Vec3 n = normal.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : normal.normalize();
        Vec3 u = n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : UP).normalize();
        VfxDecal d = new VfxDecal(at, u, u.cross(n).normalize(), half, sprite, rgb);
        d.additive = additive;
        d.holdTicks = hold;
        d.fadeTicks = 8;
        d.tell = true;
        VfxRenderer.add(d);
        return d;
    }

    /** The narrow core and scrolling teeth come from ShapeFx.line. Wind a pair of blue conductors round them. */
    private static void lance(FxContext ctx, Vec3 from, Vec3 to, int rgb, double rpm, boolean cw) {
        Vec3 dir = to.subtract(from).normalize();
        double spin = Math.toRadians(FxMath.glyphDegPerSecond(rpm) / 20) * (cw ? 1 : -1);
        for (int i = 0; i < 2; i++) {
            double phase = Math.PI * i;
            VfxRibbon wire = new VfxRibbon(FxGeom.winding(from, to, phase), 0.12f, 14);
            wire.ramp = new int[]{FxLook.STORM[2], FxLook.STORM[3]};
            wire.additive = false;
            wire.taper(1, 0.3f);
            wire.flicker = true;
            wire.growTicks = 2;
            wire.fadeTicks = 6;
            wire.onTick = r -> r.points = FxGeom.winding(from, to, phase + r.age * spin);
            ctx.add(wire, false);
        }
        for (int i = 0; i < 3; i++) {
            float half = 0.75f - 0.17f * i;
            double offset = Math.min(0.35 + 0.75 * i, from.distanceTo(to) * (i + 1) / 4);
            VfxDecal ring = standing(from.add(dir.scale(offset)), dir, half, VfxTextures.GLYPH_BRASS, 0xFFFFFF, 14, false);
            ring.spin = (float) Math.toDegrees(spin) * (i % 2 == 0 ? 1 : -1);
        }
        Vec3 g = FxContext.ground(to, 4);
        if (g != null) mark(g.add(0, 0.05, 0), 3f, VfxTextures.LICHTENBERG, 0xD8F6FF, 40, true);
        ctx.flash(to, 2.2f, 0xD8F6FF, 0.7f, 6);
        ctx.ring(to, dir, 1.4f, false, rgb, true, 7, 0.9f);
    }

    /** A long storm rail: twin conductors with brass braces and a pulse running to the end. */
    private static void rail(FxContext ctx, Vec3 from, Vec3 to, int rgb) {
        Vec3 dir = to.subtract(from).normalize();
        double len = from.distanceTo(to);
        // Taper into the wand and the terminal. The brass braces disengage before the tracks.
        Vec3 side = ShapeFx.Frame.of(dir).right().scale(Math.min(0.54, len * 0.12));
        int spans = Math.clamp((int) Math.ceil(len / 2.8), 3, 10);
        List<Vec3> left = new ArrayList<>(), right = new ArrayList<>();
        for (int i = 0; i <= spans; i++) {
            double t = (double) i / spans;
            Vec3 mid = from.lerp(to, t);
            Vec3 off = i == 0 || i == spans ? Vec3.ZERO : side.scale(0.7 + 0.3 * Math.sin(Math.PI * t));
            left.add(mid.subtract(off));
            right.add(mid.add(off));
        }
        for (List<Vec3> track : List.of(left, right)) {
            VfxRibbon wire = new VfxRibbon(track, 0.14f, 18);
            wire.sprite = VfxTextures.BEAM_CORE;
            wire.ramp = new int[]{rgb, FxLook.STORM[3]};
            wire.additive = false;
            wire.growTicks = 2;
            wire.fadeTicks = 9;
            ctx.add(wire, false);
        }
        for (int i = 1; i < spans; i++) {
            Vec3 nose = left.get(i).lerp(right.get(i), 0.5).add(dir.scale(Math.min(0.4, len / spans * 0.4)));
            VfxRibbon brace = new VfxRibbon(List.of(left.get(i), nose, right.get(i)), 0.1f, 7 + i / 2);
            brace.ramp = new int[]{0xFFE9A3, BRASS, 0xB3802F};
            brace.additive = false;
            brace.growTicks = 2;
            brace.fadeTicks = 5;
            ctx.add(brace, false);
        }
        VfxRenderer.add(VfxEmitter.of(age -> {
            if (age % 3 == 0) {
                double t = (age + 2) / 14.0;
                if (t <= 1) ctx.ring(from.add(dir.scale(len * t)), dir, 1.5f, false, rgb, true, 7, 0.95f);
            }
            return age < 12;
        }));
        VfxParticle ball = ctx.particle(to, VfxTextures.PLASMA_BALL, new int[]{0xFFFFFF, rgb}, true, 2.3f, 30);
        ball.alphaCurve = VfxParticle.AlphaCurve.HARD;
        ball.emissive = true;
        ctx.add(ball, true);
        ctx.flash(to, 3f, rgb, 0.6f, 8);
        VfxRenderer.add(VfxEmitter.of(age -> {
            if (age % 3 == 0) {
                Vec3 tail = to.add((ctx.geo.nextDouble() - 0.5) * 4, -1.2, (ctx.geo.nextDouble() - 0.5) * 4);
                Vec3 g = FxContext.ground(tail, 3);
                ctx.arc(to, g == null ? tail : g, 64, new int[]{0xFFFFFF, rgb, rgb}, 1.1f, 4);
            }
            return age < 26;
        }));
    }

    /** A wide beam: a seam torn along the ground under it, the other element rolling inside, then burning. */
    private static void furrow(FxContext ctx, List<ShapeFx.Layer> layers, Vec3 from, Vec3 to, float width) {
        List<Vec3> pts = new ArrayList<>();
        int n = (int) Math.max(4, Math.min(24, from.distanceTo(to)));
        for (int i = 0; i <= n; i++) {
            Vec3 at = from.lerp(to, i / (double) n);
            Vec3 g = FxContext.ground(at, 5);
            if (g != null) pts.add(g.add(0, 0.06, 0));
        }
        if (pts.size() < 2) return;
        boolean voids = has(layers, "void"), fire = has(layers, "fire");
        int seam = voids ? VIOLET : ShapeFx.primary(layers).look().tint();
        ribbon(pts, width * 0.7f, 46, VfxTextures.RIFT_SEAM, seam, false, 0.95f).growTicks = 5;
        ShapeFx.Frame f = ShapeFx.Frame.of(to.subtract(from));
        for (int side = -1; side <= 1; side += 2) {
            Vec3 off = f.right().scale(width * 0.45 * side);
            ribbon(pts.stream().map(v -> v.add(off)).toList(), 0.12f, 40, VfxTextures.BEAM_CORE, fire ? 0xFFB040 : PALE_VIOLET, true, 0.9f).growTicks = 5;
        }
        // the furrow keeps burning after the seam closes: glowing cracks along the line, not a dark stain
        if (fire) {
            VfxRibbon ember = ribbon(pts, width * 0.45f, 70, VfxTextures.RIFT_SEAM, 0xFF7020, true, 0.9f);
            ember.facing = VfxRibbon.Facing.GROUND;
            ember.flicker = true;
            ember.growTicks = 5;
            ember.fadeTicks = 24;
            for (int i = 0; i < pts.size(); i++) {
                VfxDecal d = VfxDecal.terrain(pts.get(i), width * 0.85f, VfxTextures.CRACK_WEB, 0xFF8030, 9);
                d.additive = true;
                d.alpha = 0.8f;
                d.holdTicks = 40;
                d.fadeTicks = 20;
                d.edgeFade = true;
                ctx.add(d, false);
            }
        }
        int count = ctx.beauty <= 0 ? 0 : (int) Math.max(2, Math.round(3 * ctx.beauty));
        VfxRenderer.add(VfxEmitter.of(age -> {
            for (int i = 0; i < count; i++) {
                Vec3 base = pts.get(ctx.geo.nextInt(pts.size()));
                if (fire) {
                    VfxParticle q = ctx.particle(base.add((ctx.geo.nextDouble() - 0.5) * width * 0.6, 0.25, (ctx.geo.nextDouble() - 0.5) * width * 0.6),
                            VfxTextures.FLAME_LICK, FLAMES, true, 0.45f, 14);
                    q.vy = 0.045;
                    q.emissive = true;
                    ctx.add(q, false);
                }
                if (voids && age < 14) {
                    double side = ctx.geo.nextBoolean() ? 1 : -1;
                    Vec3 out = base.add(f.right().scale(side * width * 1.3)).add(0, 0.3, 0);
                    VfxParticle q = ctx.particle(out, VfxTextures.SPEED_LINE, new int[]{PALE_VIOLET, VIOLET}, true, 0.08f, 8);
                    FxContext.velocity(q, f.right().scale(-side * width * 0.16));
                    q.stretch = 1.5f;
                    ctx.add(q, false);
                }
            }
            return age < (fire ? 60 : 34);
        }));
    }

    /** A head that rides from the wand to the end, with a two-tone trail. */
    private static void flyer(FxContext ctx, Vec3 from, Vec3 to, FxEffect e, VfxSprite head, int[] ramp, float size, int glow, int core, boolean coreAdd) {
        int flight = Math.max(2, ShapeFx.Point.flightTicks(from, to, e.stat("projectile_speed", 3)));
        VfxParticle p = ctx.particle(from, head, ramp, true, size, flight + 2);
        p.alphaCurve = VfxParticle.AlphaCurve.HARD;
        p.emissive = true;
        p.mover = q -> {
            Vec3 now = from.lerp(to, Math.min(1, q.age / (double) flight));
            q.x = now.x;
            q.y = now.y;
            q.z = now.z;
            q.vx = q.vy = q.vz = 0;
        };
        if (ctx.add(p, true)) ctx.halo(p, 2.2f, 0.55f, glow);
        List<Vec3> pts = List.of(from, to);
        ribbon(pts, size * 0.75f, flight + 10, VfxTextures.BEAM_GLOW, glow, true, 0.8f).growTicks = flight;
        ribbon(pts, size * 0.28f, flight + 10, VfxTextures.BEAM_CORE, core, coreAdd, 1).growTicks = flight;
    }

    /** A void dart: a violet-rimmed head over a black core, biting inward where it lands. */
    private static void dart(FxContext ctx, Vec3 from, Vec3 to, FxEffect e) {
        flyer(ctx, from, to, e, VfxTextures.VOID_SWIRL, new int[]{PALE_VIOLET, VIOLET}, 0.75f, VIOLET, 0x12001F, false);
        VfxEmitter.later(ShapeFx.Point.flightTicks(from, to, e.stat("projectile_speed", 3)), () -> {
            Vec3 view = HitFx.toCamera(to);
            ctx.ring(to, view, 1.7f, true, PALE_VIOLET, true, 8, 1);
            VfxDecal rift = standing(to, view, 0.8f, VfxTextures.RIFT, 0xFFFFFF, 8, false);
            rift.popTicks = 2;
            ctx.flash(to, 1.8f, VIOLET, 0.7f, 6);
        });
    }

    /** A fast fire bolt: a white-hot comet and a hard burst. */
    private static void comet(FxContext ctx, Vec3 from, Vec3 to, FxEffect e) {
        flyer(ctx, from, to, e, VfxTextures.FIRE_CORE, FLAMES, 0.85f, 0xFF7A20, 0xFFF2C0, true);
        VfxEmitter.later(ShapeFx.Point.flightTicks(from, to, e.stat("projectile_speed", 3)), () -> {
            ctx.ring(to, HitFx.toCamera(to), 1.8f, false, 0xFFC060, true, 7, 1);
            Vec3 g = FxContext.ground(to, 4);
            if (g != null) ctx.ring(g.add(0, 0.06, 0), null, 2.4f, false, 0xFF8020, true, 10, 0.9f);
            ctx.flash(to, 2.4f, 0xFFB050, 0.75f, 6);
            for (int i = 0; i < ctx.count(14, 1); i++) {
                VfxParticle p = ctx.particle(to, VfxTextures.SPEED_LINE, FLAMES, true, 0.09f, 9);
                double a = ctx.geo.nextDouble() * Math.PI * 2;
                FxContext.velocity(p, new Vec3(Math.cos(a) * 0.22, 0.12 + 0.22 * ctx.geo.nextDouble(), Math.sin(a) * 0.22));
                p.stretch = 1.6f;
                ctx.add(p, false);
            }
        });
    }

    /** A dart that takes its caster along: a rift where they were, one where they arrive, a seam and after-images between. */
    private static void blink(FxContext ctx, int casterId, Vec3 from, Vec3 to) {
        dart(ctx, from, to, new FxEffect("runemagic:point", 32, java.util.Map.of("projectile_speed", 5.0), List.of()));
        // the caster has moved by now, or will within a few ticks
        VfxEmitter.later(3, () -> {
            Entity c = HitFx.entity(casterId);
            if (c == null) return;
            Vec3 a = from.add(0, -0.5, 0), b = c.position().add(0, 1, 0);
            if (a.distanceTo(b) < 0.75) return;
            Vec3 view = HitFx.toCamera(a);
            for (Vec3 at : new Vec3[]{a, b}) {
                VfxDecal rift = standing(at, view, 1.3f, VfxTextures.RIFT, 0xFFFFFF, 18, false);
                rift.aspect = 1.2f;
                standing(at.add(view.scale(-0.02)), view, 1.5f, VfxTextures.SHOCKWAVE_RING, PALE_VIOLET, 18, true);
            }
            VfxRibbon seam = ribbon(ShapeFx.sag(a, b, 0), 0.4f, 26, VfxTextures.RIFT_SEAM, VIOLET, true, 0.95f);
            seam.flicker = true;
            for (int i = 1; i <= 4; i++) {
                VfxDecal ghost = standing(a.lerp(b, i / 5.0), view, 0.9f, VfxTextures.AFTER_IMAGE, PALE_VIOLET, 4 + 3 * i, true);
                ghost.alpha = 0.35f + 0.12f * i;
            }
            ctx.flash(b, 1.6f, VIOLET, 0.6f, 6);
        });
    }

    /** A void sphere drawn inward: a black ball with a photon rim closing on the centre, and a clock if a stage follows. */
    private static void collapse(FxContext ctx, Vec3 at, float radius, int delay) {
        float r = Math.min(4.5f, radius);
        VfxMesh[] ball = new VfxMesh[2];
        for (int i = 0; i < 2; i++) {
            VfxMesh m = new VfxMesh(VfxMesh.Shape.DOME, at, r, VfxTextures.WHITE, 16, 24, 8, 0);
            m.rgb = 0x1A0533;
            m.additive = false;
            m.alpha = 0.5f;
            m.rim = 0.2f;
            m.axis = new Vec3(0, i == 0 ? 1 : -1, 0);
            VfxRenderer.add(m);
            ball[i] = m;
        }
        Vec3 view = HitFx.toCamera(at);
        VfxRenderer.add(VfxEmitter.of(age -> {
            float now = (float) Math.max(0.35, r * (1 - FxMath.collapse(age / 12.0)));
            for (VfxMesh m : ball) m.radius = m.height = now;
            return age < 14;
        }));
        ctx.ring(at, view, r * 1.15f, true, PALE_VIOLET, true, 12, 1);
        ctx.ring(at, null, r, true, VIOLET, true, 10, 1);
        for (int arm = 0; arm < 4; arm++) {
            double phase = Math.PI / 2 * arm;
            VfxRibbon spiral = ribbon(spiral(at, r, phase), 0.16f, 14, VfxTextures.WHITE, arm % 2 == 0 ? PALE_VIOLET : VIOLET, true, 0.9f);
            spiral.onTick = x -> x.points = spiral(at, r * Math.max(0.1, 1 - x.age / 13.0), phase + x.age * 0.35);
        }
        VfxEmitter.later(11, () -> ctx.flash(at, 2.5f, VIOLET, 0.8f, 5));
        if (delay > 0) {
            Vec3 above = at.add(0, 2.2, 0);
            VfxDecal face = standing(above, view, 0.85f, VfxTextures.GLYPH_INNER, PALE_VIOLET, delay, false);
            face.fadeTicks = 2;
            VfxDecal hand = standing(above.add(view.scale(0.03)), view, 0.6f, VfxTextures.CLOCK_HAND, 0xFFFFFF, delay, true);
            hand.spin = -360f / delay;
            hand.fadeTicks = 2;
            VfxRenderer.add(VfxEmitter.of(age -> {
                if (age % 5 == 0 && age < delay) ctx.ring(above, view, 1.3f, true, PALE_VIOLET, true, 5, 0.8f);
                return age < delay;
            }));
        }
    }

    private static List<Vec3> spiral(Vec3 at, double radius, double phase) {
        List<Vec3> pts = new ArrayList<>(17);
        for (int i = 0; i <= 16; i++) {
            double t = i / 16.0, a = phase + t * 3.6;
            pts.add(at.add(Math.cos(a) * radius * t, 0.05 + 0.4 * (1 - t), Math.sin(a) * radius * t));
        }
        return pts;
    }

    /** A delayed storm sphere: a single downstroke followed by a lighter, splayed crown. */
    private static void thunderclap(FxContext ctx, Vec3 at, float radius) {
        float r = Math.min(5, radius);
        int[] ramp = FxLook.STORM;
        for (int i = 0; i < 7; i++) {
            double a = i * Math.PI * 2 / 6, d = i == 6 ? 0 : r * 0.8;
            Vec3 foot = at.add(Math.cos(a) * d, 0, Math.sin(a) * d);
            Vec3 g = FxContext.ground(foot, 4);
            Vec3 to = g == null ? foot : g;
            boolean centre = i == 6;
            VfxEmitter.later(centre ? 0 : 1 + i % 3, () -> {
                Vec3 high = to.lerp(at, 0.65).add(ctx.geo.nextDouble() - 0.5, 9, ctx.geo.nextDouble() - 0.5);
                ctx.arc(high, to, 96, ramp, centre ? 2.1f : 1.05f, centre ? 8 : 5);
                ctx.flash(to, centre ? 1.2f : 0.7f, ramp[2], centre ? 0.55f : 0.32f, 4);
            });
        }
        Vec3 g = FxContext.ground(at, 4);
        if (g != null) {
            mark(g.add(0, 0.07, 0), r, VfxTextures.LICHTENBERG, 0xD8F6FF, 26, true);
            ctx.ring(g.add(0, 0.1, 0), null, r, false, ramp[2], true, 9, 0.75f);
        }
        ctx.ring(at, HitFx.toCamera(at), r, false, 0xBFF0FF, true, 8, 0.9f);
        ctx.flash(at, r * 0.65f, ramp[3], 0.32f, 4);
    }

    /** A trap glyph dropping into place with a dust ring. */
    static void stamp(Vec3 ground, float radius, int rgb) {
        VfxDecal glyph = mark(ground.add(0, 1.8, 0), radius * 1.15f, VfxTextures.TRAP_GLYPH, rgb, 6, true);
        VfxRenderer.add(VfxEmitter.of(age -> {
            glyph.centre = ground.add(0, Math.max(0.05, 1.8 * (1 - FxMath.collapse(age / 6.0))), 0);
            if (age == 6) {
                FxContext ctx = new FxContext(Double.hashCode(ground.x + ground.z), 0, 1, false, 32);
                ctx.ring(ground.add(0, 0.08, 0), null, radius * 1.9f, false, 0xE8D8B0, true, 9, 1);
                ctx.flash(ground.add(0, 0.3, 0), radius, rgb, 0.6f, 6);
                return false;
            }
            return true;
        }));
    }

    // ---- barriers: the walls, shields and domes of a ward, standing as long as their entity does ----

    /** The pieces of one standing barrier. */
    private static final class Ward {
        final List<VfxDecal> panels = new ArrayList<>();
        final List<VfxRibbon> edges = new ArrayList<>();
        final List<VfxMesh> meshes = new ArrayList<>();
        Entity entity;
        boolean ended;

        VfxDecal panel(Vec3 at, Vec3 u, VfxSprite sprite, int rgb, int hold, boolean additive, float alpha) {
            VfxDecal d = new VfxDecal(at, u, UP, 0.55f, sprite, rgb);
            d.additive = additive;
            d.alpha = alpha;
            d.popTicks = 4;
            d.holdTicks = hold;
            d.fadeTicks = 6;
            d.tell = true;
            panels.add(d);
            if (!ended) VfxRenderer.add(d);
            return d;
        }

        VfxRibbon edge(List<Vec3> pts, float width, int life, int rgb) {
            VfxRibbon r = ribbon(pts, width, life, VfxTextures.BEAM_CORE, rgb, true, 0.95f);
            r.tell = true;
            r.growTicks = 6;
            edges.add(r);
            return r;
        }

        void end() {
            ended = true;
            for (VfxDecal d : panels) if (d.age < d.popTicks + d.holdTicks) d.holdTicks = Math.max(0, d.age - d.popTicks);
            for (VfxRibbon r : edges) r.life = Math.min(r.life, r.age + 6);
            for (VfxMesh m : meshes) m.life = Math.min(m.life, m.age + 6);
        }
    }

    /** Claims the barrier's entity and ends the picture with it (broken early, or run out). */
    private static void watch(Ward w, java.util.function.Supplier<Vec3> centre, int life, java.util.function.IntConsumer tick) {
        VfxRenderer.add(VfxEmitter.of(age -> {
            var level = Minecraft.getInstance().level;
            if (level == null) return false;
            if (w.entity == null) {
                Vec3 want = centre.get();
                for (Entity x : level.entitiesForRendering()) {
                    if (x instanceof com.runemagic.BarrierEntity && !claimed.contains(x.getId()) && x.position().distanceTo(want) < 2.5) {
                        w.entity = x;
                        claimed.add(x.getId());
                        break;
                    }
                }
            }
            boolean gone = w.entity != null ? w.entity.isRemoved() : age > 12;
            if (gone || age >= life) {
                if (w.entity != null) claimed.remove(w.entity.getId());
                w.end();
                return false;
            }
            tick.accept(age);
            return true;
        }));
    }

    private static void ward(LivingEntity caster, Spell.Effect e, String shape, CastFx fx) {
        List<Integer> tints = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (Spell.ElementEffect el : e.elements()) {
            ids.add(path(el.elementId()));
            tints.add(FxLook.of(el.elementId(), el.polarity() == com.runemagic.engine.Direction.CW).tint());
        }
        if (tints.isEmpty()) {
            ids.add("none");
            tints.add(BRASS);
        }
        int life = (int) Math.max(1, Math.round(e.stat("barrier_seconds", 6) * 20));
        Vec3 flat = new Vec3(fx.look().x, 0, fx.look().z);
        flat = flat.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : flat.normalize();
        FxContext ctx = new FxContext(fx.seed() ^ 0x5A7D, fx.scale(), 1, false, 256);
        switch (shape) {
            case "line" -> wall(ctx, caster.position().add(flat.scale(3)), flat, Math.max(1, e.stat("range", 8)) / 2, ids, tints, life);
            case "cone" -> shield(ctx, caster, Math.max(1.5, e.stat("range", 3)), Math.toRadians(Math.min(360, e.stat("angle_degrees", 90))), ids, tints, life);
            case "sphere" -> dome(ctx, caster.position().add(0, caster.getBbHeight() / 2, 0), (float) e.stat("radius", 3), ids, tints, life);
            default -> {
            }
        }
    }

    private static VfxSprite motif(String element) {
        return switch (element) {
            case "fire" -> VfxTextures.FLAME_WALL;
            case "frost" -> VfxTextures.FROST_FERN;
            case "storm" -> VfxTextures.LICHTENBERG;
            case "earth" -> VfxTextures.STONE_PLATE;
            case "life" -> VfxTextures.VINE;
            case "void" -> VfxTextures.VOID_STAIN;
            default -> VfxTextures.GLYPH_INNER;
        };
    }

    /** A standing curtain: gear panels assembling row by row, the elements interleaved column by column. */
    private static void wall(FxContext ctx, Vec3 base, Vec3 normal, double half, List<String> ids, List<Integer> tints, int life) {
        Ward w = new Ward();
        Vec3 side = new Vec3(-normal.z, 0, normal.x);
        int cols = (int) Math.max(2, Math.min(24, Math.round(half * 2)));
        double step = half * 2 / cols;
        for (int row = 0; row < 3; row++) {
            int y = row;
            VfxEmitter.later(row * 3, () -> {
                for (int i = 0; i < cols; i++) {
                    int el = i % tints.size();
                    Vec3 at = base.add(side.scale(-half + step * (i + 0.5))).add(0, 0.55 + y, 0);
                    // fire and frost in their own colours on a deep backing: white on white read as neither
                    boolean fire = ids.get(el).equals("fire"), frost = ids.get(el).equals("frost");
                    int back = fire ? 0x6A1C04 : frost ? 0x123E6E : tints.get(el);
                    int face = fire ? 0xFF7A18 : frost ? 0x8FDCFF : 0xFFFFFF;
                    w.panel(at, side, VfxTextures.DOME_PANEL, back, life - y * 3, false, fire || frost ? 0.75f : 0.55f);
                    w.panel(at.add(normal.scale(-0.04)), side, motif(ids.get(el)), face, life - y * 3, !fire, y == 2 ? 0.55f : 0.9f);
                }
            });
        }
        Vec3 a = base.add(side.scale(-half)), b = base.add(side.scale(half));
        w.edge(List.of(a.add(0, 0.08, 0), b.add(0, 0.08, 0)), 0.22f, life, tints.get(0));
        w.edge(List.of(a.add(0, 3.05, 0), b.add(0, 3.05, 0)), 0.18f, life, tints.get(tints.size() - 1));
        w.edge(List.of(a, a.add(0, 3.2, 0)), 0.3f, life, BRASS);
        w.edge(List.of(b, b.add(0, 3.2, 0)), 0.3f, life, BRASS);
        boolean steam = ids.contains("fire") && ids.contains("frost");
        watch(w, () -> base.add(0, 1.5, 0), life, age -> {
            if (age % (steam ? 3 : 8) != 0) return;
            Vec3 top = base.add(side.scale((ctx.geo.nextDouble() * 2 - 1) * half)).add(0, 2.6 + ctx.geo.nextDouble() * 0.5, 0);
            VfxParticle p = ctx.particle(top, steam ? VfxTextures.STEAM_PUFF : VfxTextures.GLINT,
                    new int[]{0xFFFFFF, tints.get(0)}, !steam, steam ? 0.4f : 0.12f, 22);
            p.vy = 0.03;
            p.alpha = 0.8f;
            ctx.add(p, false);
        });
    }

    /** A curved gear-panel wall that follows its caster's aim, with arcs crawling over it if it holds storm. */
    private static void shield(FxContext ctx, LivingEntity caster, double radius, double angle, List<String> ids, List<Integer> tints, int life) {
        Ward w = new Ward();
        int cols = (int) Math.max(3, Math.min(20, Math.round(radius * angle)));
        List<VfxDecal[]> columns = new ArrayList<>();
        VfxRibbon[] rims = new VfxRibbon[2];
        java.util.function.BiFunction<Integer, Double, Vec3> point = (i, y) -> {
            Vec3 look = caster.getLookAngle();
            Vec3 f = new Vec3(look.x, 0, look.z);
            f = f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
            return caster.position().add(f.yRot((float) (angle * (i / (double) cols - 0.5))).scale(radius)).add(0, y, 0);
        };
        java.util.function.Function<Double, List<Vec3>> rim = y -> {
            List<Vec3> pts = new ArrayList<>(cols + 1);
            for (int i = 0; i <= cols; i++) pts.add(point.apply(i, y));
            return pts;
        };
        for (int i = 0; i < cols; i++) {
            VfxDecal[] column = new VfxDecal[4];
            for (int row = 0; row < 2; row++) {
                Vec3 at = point.apply(i, 0.0).lerp(point.apply(i + 1, 0.0), 0.5).add(0, 0.6 + row * 1.05, 0);
                Vec3 u = point.apply(i + 1, 0.0).subtract(point.apply(i, 0.0)).normalize();
                column[row * 2] = w.panel(at, u, VfxTextures.DOME_PANEL, tints.get(tints.size() - 1), life, false, 0.45f);
                column[row * 2 + 1] = w.panel(at, u, VfxTextures.GLYPH_BRASS, 0xFFFFFF, life, false, 0.6f);
            }
            columns.add(column);
        }
        rims[0] = w.edge(rim.apply(0.08), 0.2f, life, tints.get(0));
        rims[1] = w.edge(rim.apply(2.25), 0.2f, life, tints.get(0));
        watch(w, () -> caster.position().add(0, 1.25, 0), life, age -> {
            for (int i = 0; i < cols; i++) {
                Vec3 a = point.apply(i, 0.0), b = point.apply(i + 1, 0.0);
                for (int k = 0; k < 4; k++) {
                    VfxDecal d = columns.get(i)[k];
                    d.centre = a.lerp(b, 0.5).add(0, 0.6 + (k / 2) * 1.05, 0);
                    d.u = b.subtract(a).normalize();
                }
            }
            rims[0].points = rim.apply(0.08);
            rims[1].points = rim.apply(2.25);
            if (ids.contains("storm") && age % 4 == 0) {
                int i = ctx.geo.nextInt(cols);
                ctx.arc(point.apply(i, 0.2 + 2 * ctx.geo.nextDouble()), point.apply(Math.min(cols, i + 2), 0.2 + 2 * ctx.geo.nextDouble()),
                        64, new int[]{0xFFFFFF, 0xBFF0FF, 0x60C8FF}, 0.9f, 4);
            }
        });
    }

    /** A dome of gear panels assembling on brass ribs, motes rising inside and a slow pulse on the ground. */
    private static void dome(FxContext ctx, Vec3 centre, float radius, List<String> ids, List<Integer> tints, int life) {
        Ward w = new Ward();
        float r = Math.max(1, Math.min(8, radius));
        int main = tints.get(0);
        for (int pass = 0; pass < 2; pass++) {
            VfxMesh m = new VfxMesh(VfxMesh.Shape.DOME, centre, r, VfxTextures.DOME_PANEL, life, 32, 10, 0);
            m.rgb = pass == 0 ? tints.get(tints.size() - 1) : main;
            m.additive = pass == 1;
            m.alpha = pass == 0 ? 0.45f : 0.35f;
            m.rim = pass == 0 ? 0.3f : 0.75f;
            m.uRepeat = Math.round(r * 4);
            m.vRepeat = Math.round(r);
            m.growTicks = 12;
            m.scaleFrom = 0.2f;
            m.spin = pass == 0 ? 0 : 0.6f;
            m.tell = true;
            VfxRenderer.add(m);
            w.meshes.add(m);
        }
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 3 * i;
            List<Vec3> pts = new ArrayList<>(10);
            for (int k = 0; k <= 9; k++) {
                double t = Math.PI / 2 * k / 9;
                pts.add(centre.add(Math.cos(a) * Math.cos(t) * r, Math.sin(t) * r, Math.sin(a) * Math.cos(t) * r));
            }
            w.edge(pts, 0.14f, life, BRASS).growTicks = 12;
        }
        List<Vec3> foot = new ArrayList<>(33);
        for (int i = 0; i <= 32; i++) {
            double a = Math.PI / 16 * i;
            foot.add(centre.add(Math.cos(a) * r, 0, Math.sin(a) * r));
        }
        w.edge(foot, 0.25f, life, main);
        boolean life_ = ids.contains("life");
        Vec3 g = FxContext.ground(centre, 3);
        watch(w, () -> centre, life, age -> {
            if (g != null && age % 20 == 4) ctx.ring(g.add(0, 0.08, 0), null, r, false, main, true, 14, 0.8f);
            if (age % 3 != 0) return;
            double a = ctx.geo.nextDouble() * Math.PI * 2, d = ctx.geo.nextDouble() * r * 0.8;
            VfxParticle p = ctx.particle(centre.add(Math.cos(a) * d, -0.6, Math.sin(a) * d), life_ ? VfxTextures.LIFE_MOTE : VfxTextures.GLINT,
                    new int[]{0xFFFFFF, main}, true, 0.16f, 34);
            p.vy = 0.035;
            ctx.add(p, false);
        });
    }
}
