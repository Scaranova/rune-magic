package com.runemagic.client.vfx;

import com.runemagic.client.ClientConfig;
import com.runemagic.client.post.ScreenFx;
import com.runemagic.vfx.CastFx;
import com.runemagic.vfx.FxEffect;
import com.runemagic.vfx.FxImpact;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import com.runemagic.vfx.TrapFx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the server's cast and impact events into visuals (docs/VFX.md). The cast event draws the gear glyph; each
 * impact event draws its shape from the server's real geometry, then the elements on the real victims, or the
 * reaction in their place. All randomness comes from the cast seed, so every observer sees the same picture.
 */
public final class FxClient {

    /** Debug (screenshots): use this seed instead of the server's, so reruns draw the same picture. */
    public static Integer debugSeed;
    /** Debug: overrides the wand material of every cast (screenshots on the andesite wand with a brass glyph). */
    public static String debugMaterial;
    /** Debug (screenshots): casts, impacts and live traps received so far, and where the last trap was shown. */
    public static int debugCasts, debugImpacts;
    public static Vec3 debugLastTrap;

    private static Boolean shaderPack;
    /** Live traps by the server's id. */
    private static final Map<Integer, ShapeFx.Trap> traps = new HashMap<>();

    private FxClient() {
    }

    public static void register() {
        VfxRenderer.register();
        FxCamera.register();
        Spectacle.register();
        Charges.register();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ClientTickEvent.Post e) -> {
                    Charges.tick();
                    Spectacle.tick();
                });
    }

    // ---- settings ----

    static boolean translucentOnly() {
        return ClientConfig.TRANSLUCENT_ONLY.get() || shaderPackActive();
    }

    public static boolean flashesOn() {
        return ClientConfig.FLASHES.get();
    }

    /** Iris (or Oculus) with a shader pack in use, asked through its public API by reflection: no hard dependency. */
    public static boolean shaderPackActive() {
        if (shaderPack != null && !shaderPack) return false;
        if (!ModList.get().isLoaded("iris") && !ModList.get().isLoaded("oculus")) {
            shaderPack = false;
            return false;
        }
        shaderPack = true;
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object inst = api.getMethod("getInstance").invoke(null);
            return (Boolean) api.getMethod("isShaderPackInUse").invoke(inst);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static double quality() {
        return switch (ClientConfig.VFX_QUALITY.get()) {
            case FULL -> 1;
            case REDUCED -> 0.5;
            case MINIMAL -> 0;
        };
    }

    private static double vanillaParticles() {
        ParticleStatus s = Minecraft.getInstance().options.particles().get();
        return switch (s) {
            case ALL -> 1;
            case DECREASED -> 0.5;
            case MINIMAL -> 0.25;
        };
    }

    static double cameraDistance(Vec3 at) {
        var cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        return cam.isInitialized() ? cam.getPosition().distanceTo(at) : 0;
    }

    /** Whether {@code entityId} is this client's player. */
    public static boolean isLocal(int entityId) {
        return local(entityId);
    }

    /** Beauty factor of a barrage centred on {@code at}. */
    static double barrageBeauty(int caster, Vec3 at) {
        return beauty(caster, at);
    }

    private static boolean local(int entityId) {
        var p = Minecraft.getInstance().player;
        return p != null && p.getId() == entityId;
    }

    /** Beauty factor for an effect at {@code at}: quality x distance x others' spells x vanilla particles. */
    static double beauty(int caster, Vec3 at) {
        double others = local(caster) ? 1 : ClientConfig.OTHERS_MULTIPLIER.get();
        return quality() * FxMath.lod(cameraDistance(at)) * others * vanillaParticles();
    }

    // ---- fairness, for camera shake and screen filters ----

    /** The server's latest word per caster: whether this viewer may be shaken or tinted by their spells. */
    private static final Map<Integer, Boolean> unharmed = new LinkedHashMap<>(16, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Boolean> eldest) {
            return size() > 64;
        }
    };

    /** Whether each caster's latest cast is a set piece's (its filters and shake are its own). */
    private static final Map<Integer, Boolean> spectacleCaster = new HashMap<>();

    static boolean spectacle(int caster) {
        return Boolean.TRUE.equals(spectacleCaster.get(caster));
    }

    /** Records a packet's shake flag (bundles and pillar tells carry one). */
    public static void fairness(int caster, boolean safe) {
        unharmed.put(caster, safe);
    }

    /** The source of a released cast's filters and shake; an unheard-of caster other than oneself affects nothing. */
    public static FxSource source(int caster, int tier) {
        return new FxSource(caster, tier, local(caster) || Boolean.TRUE.equals(unharmed.get(caster)));
    }

    /** The source during a hold, before the server has said whom the caster could harm: the caster only. */
    public static FxSource holdSource(int caster, int tier) {
        return new FxSource(caster, tier, local(caster));
    }

    // ---- who a spell affects: their filters and shake are at full strength at any distance ----

    /** Casters whose spell is affecting this player: until which game tick. */
    private static final Map<Integer, Long> affectedBy = new HashMap<>();
    private static final int AFFECTED_TICKS = 100;

    /** Notes whether {@code fx} affects this player: one of its hits, or the end of one of its chain jumps. */
    public static void noteAffected(FxImpact fx) {
        var me = Minecraft.getInstance().player;
        if (me == null) return;
        Vec3 middle = me.position().add(0, me.getBbHeight() / 2, 0);
        if (ownHit(fx) != null || fx.links().stream().anyMatch(l -> l.to().distanceToSqr(middle) <= 4)) {
            affectedBy.put(fx.caster(), me.level().getGameTime() + AFFECTED_TICKS);
        }
    }

    /** A new cast of {@code caster}: what its last one did to this player is over. */
    public static void newCast(int caster) {
        affectedBy.remove(caster);
    }

    public static boolean affected(int caster) {
        var level = Minecraft.getInstance().level;
        Long until = affectedBy.get(caster);
        if (level == null || until == null) return false;
        long left = until - level.getGameTime();
        return left > 0 && left <= AFFECTED_TICKS;
    }

    /** How far from a spell of this size a bystander feels it on screen (server config). */
    public static double reach(int tier) {
        return com.runemagic.Config.EFFECT_REACH[Math.max(0, Math.min(3, tier))].get();
    }

    /** An explosion needs something to go off on, a burst or a hit; traps, columns and touched barriers have their own looks. */
    static boolean explodes(String shape, FxImpact fx) {
        return switch (shape) {
            case "sphere" -> true;
            case "hits", "trap", "pillar" -> false;
            default -> !fx.hits().isEmpty();
        };
    }

    /** Whether smoke and steam may be drawn (full quality only, as the config says). */
    static boolean smoke() {
        return ClientConfig.VFX_QUALITY.get() == ClientConfig.VfxQuality.FULL;
    }

    private static Vec3 ownHit(FxImpact fx) {
        for (FxImpact.Hit h : fx.hits()) if (local(h.entity())) return h.pos();
        return null;
    }

    // ---- geometry helpers ----

    /** The wand tip of a caster aiming {@code look} from its eyes: in front, a little right and down. */
    public static Vec3 tip(Vec3 eyes, Vec3 look) {
        ShapeFx.Frame f = ShapeFx.Frame.of(look);
        return eyes.add(f.look().scale(0.7)).add(f.right().scale(0.28)).add(0, -0.3, 0);
    }

    private static String path(String id) {
        int c = id.indexOf(':');
        return c < 0 ? id : id.substring(c + 1);
    }

    // ---- cast event: the glyph ----

    /** @param shake the server's decision: false for players the caster could harm */
    public static void cast(CastFx fx, boolean shake) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        debugCasts++;
        int seed = debugSeed != null ? debugSeed : fx.seed();
        Vec3 look = fx.look().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : fx.look().normalize();
        Vec3 tip = tip(fx.origin(), look);
        double dist = cameraDistance(tip);
        boolean massive = fx.scale() == CastFx.MASSIVE;
        if (dist > (massive ? 128 : 96) && !affected(fx.caster())) return;
        if (ClientConfig.CAST_GLYPHS.get()) glyph(fx, seed, tip.add(look.scale(0.25)), ShapeFx.Frame.of(look));
        SignatureFx.cast(fx, tip);
        // honey cost tell: a few drops fall from the wand
        if (quality() > 0) {
            for (int i = 0; i < 1 + fx.scale(); i++) mc.level.addParticle(ParticleTypes.FALLING_HONEY, tip.x, tip.y - 0.1, tip.z, 0, 0, 0);
        }
        PhaseFx.State state = PhaseFx.state(fx.seed(), fx.scale());
        int splits = 0;
        String element = Spectacle.element(fx);
        for (CastFx.Cell c : fx.cells()) {
            String piece = path(c.piece()).replace("polished_", "");
            state.power |= piece.equals("power");
            state.range |= piece.equals("range");
            state.longLinger |= piece.equals("duration");
            if (piece.equals("split")) splits += 2;
        }
        state.splits = splits;
        state.spectacle = massive && fx.spectacle();
        spectacleCaster.put(fx.caster(), state.spectacle);
        int rgb = element.isEmpty() ? (brass(fx) ? 0xFFC247 : 0xD8D8C8) : FxLook.of(element, true).tint();
        PhaseFx.release(fx, tip, look, state, rgb, beauty(fx.caster(), tip));
        if (!state.spectacle) ScreenFx.release(element, rgb, tip.add(look.scale(8)), source(fx.caster(), state.scale).withForce(fx.force()));
        if (massive) massive(fx, tip, shake);
        if (massive && fx.spectacle()) {
            Entity caster = HitFx.entity(fx.caster());
            Vec3 feet = caster != null ? caster.position() : fx.origin().subtract(0, 1.6, 0);
            Spectacle.onCast(fx, feet, shake, beauty(fx.caster(), tip));
        }
    }

    private static boolean brass(CastFx fx) {
        return "brass".equals(debugMaterial != null ? debugMaterial : fx.material());
    }

    /**
     * Section 4: the ring turns at the real core speed, clockwise as the caster sees it; medium and massive add the
     * meshing inner gear; massive a third ring. Pop-in 3 ticks, hold 6 / 10 / 20, fade 6. The grid's cells light up
     * in power order, one per tick, tinted by element.
     */
    private static void glyph(CastFx fx, int seed, Vec3 centre, ShapeFx.Frame f) {
        int scale = fx.scale();
        float spin = (float) (-FxMath.glyphDegPerSecond(fx.coreRpm()) / 20); // negative = clockwise for the caster
        int hold = FxMath.GLYPH_HOLD[scale];
        float outerHalf = scale == CastFx.SMALL ? 0.3f : 0.45f;
        VfxSprite outer = brass(fx) ? VfxTextures.GLYPH_BRASS : VfxTextures.GLYPH_ANDESITE;
        int glowRgb = brass(fx) ? 0xFFC247 : 0xD8D8C8;
        VfxRenderer.add(decal(centre, f, outerHalf, outer, 0xFFFFFF, spin, hold, false, 1));
        VfxRenderer.add(decal(centre, f, outerHalf * 1.04f, outer, 0xFFFFFF, spin, hold, true, 0.45f));
        VfxRenderer.add(decal(centre.add(f.look().scale(0.02)), f, outerHalf * 1.8f, VfxTextures.SOFT_DOT, glowRgb, 0, hold, true, 0.3f));
        if (scale >= CastFx.MEDIUM) {
            // the inner gear turns the other way at the gear ratio (half the size, twice the speed)
            VfxRenderer.add(decal(centre.subtract(f.look().scale(0.01)), f, outerHalf * 0.52f, VfxTextures.GLYPH_INNER, 0xFFFFFF, -spin * 2, hold, false, 1));
        }
        if (scale == CastFx.MASSIVE) {
            VfxRenderer.add(decal(centre.add(f.look().scale(0.03)), f, outerHalf * 1.45f, outer, 0xFFFFFF, spin * 0.69f, hold, false, 0.8f));
        }
        ripple(fx, centre.subtract(f.look().scale(0.02)), f, outerHalf * 0.42f, hold);
    }

    private static void ripple(CastFx fx, Vec3 centre, ShapeFx.Frame f, float half, int hold) {
        if (fx.cells().isEmpty()) return;
        int rows = 1, cols = 1;
        for (CastFx.Cell c : fx.cells()) {
            rows = Math.max(rows, c.row() + 1);
            cols = Math.max(cols, c.col() + 1);
        }
        int n = Math.max(rows, cols);
        for (int i = 0; i < fx.cells().size(); i++) {
            CastFx.Cell c = fx.cells().get(i);
            double x = n == 1 ? 0 : (c.col() / (double) (n - 1) * 2 - 1) * half;
            double y = n == 1 ? 0 : -(c.row() / (double) (n - 1) * 2 - 1) * half;
            Vec3 at = centre.add(f.right().scale(x)).add(f.up().scale(y));
            FxLook look = FxLook.of(c.piece(), c.cw());
            int rgb = path(c.piece()).matches("fire|frost|storm|earth|life|void") ? look.tint() : 0xE7B957;
            int start = i;
            VfxEmitter.later(start, () -> {
                VfxParticle p = new VfxParticle(at.x, at.y, at.z, Math.max(4, hold + 6 - start));
                p.sprite = VfxTextures.MARK_PIP;
                p.ramp = new int[]{0xFFFFFF, rgb, rgb};
                p.size = 0.04f;
                p.additive = true;
                VfxRenderer.add(p);
            });
        }
    }

    private static VfxDecal decal(Vec3 centre, ShapeFx.Frame f, float half, VfxSprite sprite, int rgb, float spin, int hold,
                                  boolean additive, float alpha) {
        VfxDecal d = new VfxDecal(centre, f.right(), f.up(), half, sprite, rgb);
        d.spin = spin;
        d.holdTicks = hold;
        d.additive = additive;
        d.alpha = alpha;
        return d;
    }

    /**
     * Massive extras (sections 3, 4 and 10): a ground circle under the caster with every cell as a cog turning at its
     * own speed, a ground glow of radius 4, a light pulse, the beacon chord, shake and flash.
     */
    private static void massive(CastFx fx, Vec3 tip, boolean shake) {
        Entity caster = HitFx.entity(fx.caster());
        Vec3 feet = caster != null ? caster.position() : fx.origin().subtract(0, 1.6, 0);
        Vec3 g = FxContext.ground(feet.add(0, 0.3, 0), 3);
        if (g != null) {
            VfxDecal circle = VfxDecal.flat(g.add(0, 0.01, 0), 2.5f, VfxTextures.GROUND_CIRCLE, brass(fx) ? 0xFFFFFF : 0xD0D0C8);
            circle.spin = (float) (FxMath.glyphDegPerSecond(fx.coreRpm()) / 20) * 0.3f;
            circle.holdTicks = 4;
            circle.fadeTicks = 30;
            VfxRenderer.add(circle);
            int rows = 1, cols = 1;
            for (CastFx.Cell c : fx.cells()) {
                rows = Math.max(rows, c.row() + 1);
                cols = Math.max(cols, c.col() + 1);
            }
            double cell = 3.2 / Math.max(rows, cols);
            for (CastFx.Cell c : fx.cells()) {
                Vec3 at = g.add(((c.col() + 0.5) - cols / 2.0) * cell, 0.02, ((c.row() + 0.5) - rows / 2.0) * cell);
                boolean large = path(c.piece()).startsWith("large_cog");
                VfxDecal cog = VfxDecal.flat(at, (float) (cell * (large ? 0.55 : 0.38)), VfxTextures.GLYPH_INNER, 0xFFFFFF);
                cog.spin = (float) (FxMath.glyphDegPerSecond(c.rpm()) / 20) * (c.cw() ? 1 : -1);
                cog.holdTicks = 4;
                cog.fadeTicks = 30;
                cog.alpha = 0.85f;
                VfxRenderer.add(cog);
            }
            FxContext glow = new FxContext(fx.seed(), 2, 1, false, 0);
            glow.groundGlow(feet, 4, brass(fx) ? 0xFFC247 : 0xE0E0D0, 0.5f, 12, false);
        }
        FxContext pulse = new FxContext(fx.seed(), 2, 1, false, 0);
        pulse.flash(tip, 2.4f, 0xFFE9A3, 0.5f, 8);
        FxSound.play("minecraft:block.beacon.power_select", tip, 0.8f, 0.7f);
    }

    // ---- impact events ----

    public static void impact(FxImpact fx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (fx.effect().shape().equals(FxEffect.CLOCK_SHAPE)) {
            double near = FxMath.lod(cameraDistance(fx.end()));
            if (near <= 0) return;
            FxContext ctx = new FxContext(fx.seed(), fx.scale(), near, false, 0);
            ClockFx.wheel(ctx, fx.end(), (int) fx.effect().stat(FxEffect.CLOCK_STAT, 5), (int) fx.effect().stat(FxEffect.CLOCK_TICKS_STAT, 12),
                    ShapeFx.primary(ShapeFx.layers(fx.effect())).look().tint());
            return;
        }
        debugImpacts++;
        Entity caster = HitFx.entity(fx.caster());
        Vec3 dir = fx.dir().lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : fx.dir().normalize();
        Vec3 casterTip = caster != null ? tip(caster.getEyePosition(), caster.getLookAngle()) : null;
        Vec3 start = fx.depth() == 0 ? tip(fx.origin(), dir) : fx.origin();
        // for a player hit by another's spell the picture is centred on that player: it may have started far away
        Vec3 mine = ownHit(fx);
        Vec3 focus = mine != null && !local(fx.caster()) ? mine : fx.hits().isEmpty() ? fx.end() : fx.hits().get(0).pos();
        double lod = FxMath.lod(Math.min(cameraDistance(start), cameraDistance(focus)));
        if (lod <= 0) return;
        int seed = (debugSeed != null ? debugSeed : fx.seed() - fx.hop()) * 31 + fx.hop();
        // a barrage shell's burst draws on that shell's own pool, anything else on the cast's
        BarrageFx.Shell shell = fx.reaction().isEmpty() ? BarrageFx.match(fx) : null;
        PhaseFx.State state = PhaseFx.state(fx.seed() - fx.hop(), fx.scale());
        int give = shell != null ? shell.take() : FxMath.take(state.impact, fx.scale(), fx.depth());
        // a beat of an Escapement: its own small share, or the last ones would be bare
        int beat = (int) fx.effect().stat(FxEffect.BEAT_STAT, 0), beats = (int) fx.effect().stat(FxEffect.BEATS_STAT, 0);
        if (beat > 0) give = Math.max(give, FxMath.BUDGET[Math.max(0, Math.min(2, fx.scale()))] / (beat == beats ? 4 : 8));
        double beauty = beauty(fx.caster(), focus);
        boolean after = ClientConfig.VFX_QUALITY.get() == ClientConfig.VfxQuality.FULL && lod >= 0.5;
        boolean echo = fx.reaction().isEmpty() && isEcho(fx, mc.level.getGameTime());
        FxContext ctx = new FxContext(seed, fx.scale(), echo ? beauty * 0.55 : beauty, after, give);
        ctx.pools = state.pools;

        if (!fx.reaction().isEmpty()) {
            Spectacle.onStage(FxStage.IMPACT, fx, focus);
            ReactionFx.play(ctx, fx, casterTip);
            return;
        }
        // an Artillery Strike shell: its landing extras on top of the Sphere's burst
        if (shell != null) BarrageFx.impact(shell, fx.end());
        FxEffect e = fx.effect();
        List<ShapeFx.Layer> layers = ShapeFx.layers(e);
        String shape = path(e.shape());
        int hitDelay = 0;
        List<Vec3> chainPoints = null;
        ShapeFx.Layer primary = ShapeFx.primary(layers);
        var style = PhaseFx.style(primary);
        var spell = PhaseFx.spell(ctx, primary);
        Vec3 hitAt = fx.end();
        float hitRadius = 1.2f + 0.5f * fx.scale();
        switch (shape) {
            case "cone" -> {
                double range = e.stat("range", 6), angle = e.stat("angle_degrees", 45);
                style.cone(spell, start, dir, range, Math.toRadians(Math.max(1, Math.min(180, angle)) / 2));
                VfxRenderer.add(new ShapeFx.Cone(ctx, layers, start, dir, range, angle));
                hitDelay = 3;
                hitAt = focus;
            }
            case "sphere" -> {
                double radius = e.stat("radius", 3);
                style.sphere(spell, fx.end(), radius);
                VfxRenderer.add(new ShapeFx.Sphere(ctx, layers, fx.end(), radius));
                hitDelay = 3;
                hitRadius = (float) radius;
            }
            case "line" -> {
                float width = (float) Math.max(0.15, Math.min(3, e.stat("width", 1)));
                // Reserve the floor cut before optional coils can exhaust the ribbon pool.
                if (width >= 1.5f && primary.element() != null) SignatureFx.furrow(ctx, layers, start, fx.end(), width);
                style.line(spell, start, fx.end(), width);
                ShapeFx.line(ctx, layers, start, fx.end(), e.stat("width", 1), e.rpm());
                hitDelay = 1;
            }
            case "chain" -> {
                chainPoints = new ArrayList<>();
                chainPoints.add(start);
                for (FxImpact.Hit h : fx.hits()) chainPoints.add(h.pos());
                style.chain(spell, chainPoints);
                ShapeFx.chain(ctx, layers, chainPoints, e.stat("jump_falloff", 0.8), e.rpm());
                hitAt = chainPoints.get(chainPoints.size() - 1);
            }
            case "pillar", "trap" -> {
                // the column and the glyph draw themselves from their own packets; only the hits show here
            }
            case "hits" -> {
                // only the victims' tells (a barrier being touched)
            }
            default -> {
                // point, and any shape a datapack adds: a bolt to where the server stopped it
                int flight = ShapeFx.Point.flightTicks(start, fx.end(), e.stat("projectile_speed", 3));
                if (style.point(spell, start, fx.end(), flight)) {
                    VfxEmitter.later(flight, () -> ShapeFx.burst(ctx, layers, fx.end(), null));
                } else {
                    VfxRenderer.add(new ShapeFx.Point(ctx, layers, start, fx.end(), e.stat("projectile_speed", 3)));
                }
                hitDelay = flight;
            }
        }
        int tint = primary.look().tint();
        // never for a trap (it is nobody's to see); a mere "hits" (a barrier touched) only for the one touched
        // a burst shakes the screen at its finale only: no strobe
        if ((beat == 0 || beat == beats) && !state.spectacle && !shape.equals("trap") && !shape.equals("pillar") && (!shape.equals("hits") || mine != null)) {
            float force = (float) e.stat(FxEffect.FORCE_STAT, 0);
            // once per hit event; a column plays its own when it rises
            String el = primary.element() == null ? "" : path(primary.element().id());
            String kind = shell != null ? "shell" : shape;
            Vec3 where = mine != null && !local(fx.caster()) ? mine : hitAt;
            VfxEmitter.later(hitDelay, () -> ScreenFx.impact(el, kind, tint, where, echo, source(fx.caster(), state.scale).withForce(force)));
            if (explodes(shape, fx)) {
                // a Line runs on past whom it hits: it goes off at the first of them
                Vec3 centre = shape.equals("line") ? focus : hitAt;
                double wide = hitRadius;
                VfxEmitter.later(hitDelay, () -> BlastFx.play(el, kind, tint, centre, wide, echo ? 0.7f : 1, source(fx.caster(), state.scale).withForce(force)));
            }
        }
        if (!shape.equals("hits") && !shape.equals("trap")) {
            boolean second = e.stat("echo_strength", 0) > 0 && !echo || e.stat(FxEffect.DELAY_STAT, 0) > 0 || e.stat(FxEffect.CLOCK_STAT, 0) > 0 || beat > 0;
            PhaseFx.impact(ctx, state, primary, layers, hitAt, hitRadius, hitDelay, second, fx.depth() > 0);
        }
        for (FxImpact.Link link : fx.links()) {
            int hop = fx.links().indexOf(link);
            ShapeFx.Layer l = new ShapeFx.Layer(FxLook.of(link.element(), link.cw()),
                    new FxEffect.Element(link.element(), link.cw(), 1, e.rpm(), Map.of()), 1, true);
            int delay = hitDelay + 3 * (hop + 1);
            VfxEmitter.later(delay, () -> ShapeFx.link(ctx, l, link.from(), link.to(), Math.pow(0.8, hop), e.rpm()));
        }
        for (int i = 0; i < fx.hits().size(); i++) {
            FxImpact.Hit h = fx.hits().get(i);
            int delay = chainPoints != null ? 3 * i + 1 : hitDelay;
            for (ShapeFx.Layer l : layers) HitFx.play(ctx, l, h, fx.caster(), casterTip, delay);
        }
        SignatureFx.impact(ctx, layers, fx, shape, start);
        if (e.stat("projectiles", 0) > 0 && !shape.equals("sphere") && !shape.equals("trap")) splitRay(start, dir, fx.end(), tint);
        if (echo) echoGhost(ctx, focus, true, 0);
        else if (e.stat("echo_strength", 0) > 0) echoGhost(ctx, focus, false, (int) Math.round(e.stat("echo_delay_ticks", 15)));
        int countdown = (int) Math.round(e.stat(FxEffect.DELAY_STAT, 0));
        if (countdown > 0 && !echo) countdown(ctx, focus, countdown, tint, hitDelay);
        if (fx.depth() == 0 && beat > 0) ClockFx.atWand(ctx, start, dir, beat, beats, tint);
        Vec3 at = shell != null ? BarrageFx.spectacleFocus(shell, focus) : focus;
        Spectacle.onStage(FxStage.IMPACT, fx, at);
        if (fx.scale() == CastFx.MASSIVE && fx.depth() == 0) {
            if (primary.element() != null) FxSound.massiveTail(primary.element().id(), primary.element().cw(), primary.element().rpm(), focus);
            if (local(fx.caster())) com.runemagic.client.cinematic.CinematicDirector.addKeyMoment(at);
        }
    }

    // ---- echoes, split fans, countdowns ----

    /** When each pending echo is due, per caster and effect (an effect with N copies waits for N echoes). */
    private static final Map<String, List<Long>> echoesDue = new LinkedHashMap<>(16, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<Long>> eldest) {
            return size() > 64;
        }
    };

    /**
     * An echo replays its effect a set time later with the same description, so the client recognises it without
     * a flag: an impact of an effect with {@code echo_strength} that arrives when one of the caster's echoes of that
     * effect is due is the echo; any other is an original, which books its echo.
     */
    private static boolean isEcho(FxImpact fx, long now) {
        FxEffect e = fx.effect();
        if (e.stat("echo_strength", 0) <= 0) return false;
        String key = fx.caster() + "|" + e.hashCode();
        List<Long> due = echoesDue.computeIfAbsent(key, k -> new ArrayList<>());
        due.removeIf(t -> t < now - 10);
        for (int i = 0; i < due.size(); i++) {
            if (Math.abs(due.get(i) - now) <= 3) {
                due.remove(i);
                return true;
            }
        }
        due.add(now + Math.round(e.stat("echo_delay_ticks", 15)));
        return false;
    }

    /**
     * The echo ghost: the original leaves a pale afterimage where it struck that hangs until the echo; the echo
     * plays at half strength in pale violet, with a ghostly ring facing the viewer.
     */
    private static void echoGhost(FxContext ctx, Vec3 at, boolean isEcho, int waitTicks) {
        if (isEcho) {
            ctx.flash(at, 2.2f, 0xE4DCFF, 0.55f, 6);
            ctx.ring(at, HitFx.toCamera(at), 1.4f, false, 0xC9B8FF, true, 7, 0.75f);
            return;
        }
        VfxParticle ghost = ctx.particle(at, VfxTextures.SOFT_DOT, new int[]{0xDCD6FF}, true, 0.9f, Math.max(4, waitTicks));
        ghost.alpha = 0.3f;
        ghost.flicker = true;
        ghost.alphaCurve = VfxParticle.AlphaCurve.HARD;
        ctx.add(ghost, true);
        VfxEmitter.later(Math.max(1, waitTicks - 4), () -> ctx.ring(at, HitFx.toCamera(at), 1.0f, true, 0xC9B8FF, true, 4, 0.7f));
    }

    /** A split copy's ray from the wand along its own aim: the copies' rays draw the fan. */
    private static void splitRay(Vec3 start, Vec3 dir, Vec3 end, int rgb) {
        double len = Math.min(4, Math.max(1.5, start.distanceTo(end) * 0.5));
        VfxRibbon ray = new VfxRibbon(List.of(start, start.add(dir.scale(len * 0.5)), start.add(dir.scale(len))), 0.09f, 10);
        ray.ramp = new int[]{0xFFFFFF, rgb};
        ray.alpha = 0.8f;
        ray.growTicks = 2;
        ray.fadeTicks = 5;
        VfxRenderer.add(ray);
    }

    /**
     * AfterDelay's countdown where the next stage will start: a ground ring closing over the delay, a tick pulse every
     * second (every quarter second in the last one), and a flash at zero.
     */
    private static void countdown(FxContext ctx, Vec3 at, int ticks, int rgb, int startDelay) {
        VfxEmitter.later(Math.max(0, startDelay), () -> {
            Vec3 g = FxContext.ground(at, 4);
            Vec3 c = (g != null ? g : at).add(0, 0.02, 0);
            VfxDecal ring = VfxDecal.flat(c, 1.6f, VfxTextures.SHOCKWAVE_RING, rgb);
            ring.curve = VfxDecal.Curve.COLLAPSE;
            ring.scaleFrom = 0.15f;
            ring.popTicks = ticks;
            ring.holdTicks = 0;
            ring.fadeTicks = 2;
            ring.additive = true;
            ring.alpha = 0.9f;
            ring.tell = true;
            VfxRenderer.add(ring);
            VfxDecal hand = VfxDecal.flat(c.add(0, 0.01, 0), 0.18f, VfxTextures.CLOCK_HAND, 0xFFFFFF);
            hand.aspect = 4;
            hand.spin = 360f / Math.max(1, ticks);
            hand.popTicks = 0;
            hand.holdTicks = ticks;
            hand.fadeTicks = 2;
            hand.tell = true;
            VfxRenderer.add(hand);
            VfxRenderer.add(VfxEmitter.of(age -> {
                int left = ticks - age;
                boolean pulse = left > 20 ? age % 20 == 0 : left % 5 == 0;
                if (pulse && left > 0) {
                    ctx.ring(c, null, 0.5f, false, rgb, true, 4, 0.9f);
                    ctx.flash(at, 0.6f, 0xFFFFFF, 0.6f, 2);
                }
                if (left == 0) ctx.flash(at, 1.8f, rgb, 0.8f, 4);
                return age < ticks;
            }));
        });
    }

    // ---- traps: state from the server ----

    public static void trap(TrapFx t) {
        if (!t.live()) Spectacle.onStage(FxStage.TRAP, t, t.at());
        ShapeFx.Trap old = traps.remove(t.id());
        if (old != null) {
            // gone before its time: it sprang, so the element's trap breaks open
            if (!t.live() && old.sprang()) {
                FxContext ctx = new FxContext(t.id(), old.layer.element() == null ? 0 : 1, 1, false, FxMath.BUDGET[1]);
                PhaseFx.style(old.layer).trapTrigger(PhaseFx.spell(ctx, old.layer), old.at, old.radius);
            }
            old.end();
        }
        if (!t.live() || Minecraft.getInstance().level == null) return;
        debugLastTrap = t.at();
        ShapeFx.Trap shown = t.full() && t.effect() != null
                ? ShapeFx.trap(t.id(), ShapeFx.primary(ShapeFx.layers(t.effect())), t.at(), t.radius(), t.armTicks(), t.lifeTicks(), t.effect().rpm())
                : ShapeFx.faintTrap(t.at(), t.radius(), t.lifeTicks());
        traps.put(t.id(), shown);
    }

    static void clearTraps() {
        traps.clear();
    }
}
