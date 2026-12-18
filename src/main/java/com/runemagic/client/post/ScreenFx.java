package com.runemagic.client.post;

import com.runemagic.client.ClientConfig;
import com.runemagic.client.vfx.CameraShake;
import com.runemagic.client.vfx.FxClient;
import com.runemagic.client.vfx.FxSource;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Screen filters (docs/VFX-PASS2.md section 9): which run now and how strong. Callers say what happened and pass the
 * {@link FxSource}; scale, distance, settings and fairness are applied here. {@link PostPipeline} draws the filters that
 * need a shader, {@link ScreenOverlay} the plain ones.
 *
 * <p>{@link #charge}, {@link #release} and {@link #impact} play an element's whole default sequence, camera shake
 * included; {@link #play} adds one filter on top, for a spell's signature.
 */
public final class ScreenFx {

    /** One per row of the filter table. */
    public enum Filter {
        HIT_FLASH, BLOOM, RIPPLE, COLOUR_POP, INK_EDGES, IMPACT_FRAME, ABERRATION, AFTER_IMAGE, STREAK, GOD_RAYS,
        WHITE_OUT, FROST_LENS, HEAT_SHIMMER, EDGE_CRACKS, VOID_SWIRL, GRADE, SPEED_LINES, CINEMA_FRAME,
        // a blast's (BlastForce): pressure wave, burning light, broken glass, printed dots, torn picture, charred edges
        SHOCK_FRONT, FLARE, SHATTER, HALFTONE, GLITCH, SCORCH
    }

    /** A filter running now; {@code strength} already holds size, distance and settings. */
    record Playing(Filter filter, float strength, long start, int ticks, int rgb, Vec3 at, int tier) {
        float now(double time) {
            return strength * FilterTable.envelope(filter, time - start, ticks);
        }
    }

    private static final int MAX = 48;
    /** Ticks a pressure wave draws in before it runs out. */
    private static final double PULL = 2;
    private static final List<Playing> playing = new ArrayList<>();
    private static long ticks;
    private static long lastFlash = Long.MIN_VALUE / 2;
    private static long lastFlare = -100;
    /** When the current window of filters from a caster who can harm this player began. */
    private static long hostileStart = Long.MIN_VALUE / 2;
    private static Matrix4f view, projection;
    private static Vec3 camera = Vec3.ZERO;

    /** Dev only (client/VfxShoot): filters played so far. */
    public static int debugPlayed;
    public static String debugState = "";

    private ScreenFx() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            if (Minecraft.getInstance().isPaused()) return;
            ticks++;
            playing.removeIf(p -> ticks - p.start >= p.ticks);
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> playing.clear());
        // the spell effects are drawn at this stage with normal priority: one picture before them, one after
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && glowing()) PostPipeline.capture(false);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && glowing()) PostPipeline.capture(true);
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && !playing.isEmpty()) {
                view = new Matrix4f(e.getModelViewMatrix());
                projection = new Matrix4f(e.getProjectionMatrix());
                camera = e.getCamera().getPosition();
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Pre e) -> {
            if (!playing.isEmpty()) {
                ScreenOverlay.draw(e.getGuiGraphics(), playing, ticks + e.getPartialTick().getGameTimeDeltaPartialTick(false));
            }
        });
    }

    // ---- what callers play ----

    /**
     * @param strength 1 for the table's strength at the source's tier
     * @param rgb      the spell's colour
     * @param at       the point the filter belongs to (ripple centre, light source), or null
     */
    public static void play(Filter filter, float strength, int duration, int rgb, Vec3 at, FxSource source) {
        ClientConfig.ScreenFilters mode = ClientConfig.SCREEN_FILTERS.get();
        if (duration <= 0 || mode == ClientConfig.ScreenFilters.OFF) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean own = FxClient.isLocal(source.caster());
        // the caster's alone: lines from their own aim, and the frame of their own cinematic
        if (!own && (filter == Filter.SPEED_LINES || filter == Filter.CINEMA_FRAME)) return;
        float s = strength * FilterTable.strength(filter, source.tier(), source.force());
        if (!own && !FxClient.affected(source.caster())) {
            s *= FilterTable.seen(false, distance(at, source.caster()), FxClient.reach(source.tier()));
        }
        if (mode == ClientConfig.ScreenFilters.SUBTLE) {
            if (!FilterTable.subtle(filter)) return;
            s *= FilterTable.SUBTLE;
        }
        if (FilterTable.distorts(filter)) s *= mc.options.screenEffectScale().get().floatValue();
        if (filter == Filter.WHITE_OUT && mc.options.hideLightningFlash().get()) return;
        if (filter == Filter.FLARE && !ClientConfig.FLASHES.get()) return;
        if (s <= 0.01f) return;
        // it lights much of the view: never in quick succession, whoever casts
        if (filter == Filter.FLARE && ticks >= lastFlare && ticks - lastFlare < FilterTable.FLASH_GAP) return;
        // a player the caster can harm is never blinded for long
        boolean hostile = !own && !source.safe();
        if (hostile) {
            long start = FilterTable.hostileWindow(ticks, hostileStart);
            if (FilterTable.hostileDuration(ticks, start, duration) <= 0) return;
        }
        if (FilterTable.flashes(filter)) {
            if (!ClientConfig.FLASHES.get() || !takeFlash()) return;
        }
        if (playing.size() >= MAX) playing.remove(0);
        if (filter == Filter.IMPACT_FRAME) duration = Math.min(duration, 4);
        if (filter == Filter.WHITE_OUT) duration = Math.min(duration, 5);
        if (filter == Filter.HIT_FLASH) duration = Math.min(duration, 3);
        if (hostile) {
            hostileStart = FilterTable.hostileWindow(ticks, hostileStart);
            duration = FilterTable.hostileDuration(ticks, hostileStart, duration);
        }
        if (filter == Filter.FLARE) lastFlare = ticks;
        playing.add(new Playing(filter, s, ticks, duration, rgb, at, source.tier()));
        debugPlayed++;
    }

    /** Every tick of a hold, {@code progress} 0 to 1: the world loses its colour, the hand trembles. */
    public static void charge(float progress, int rgb, FxSource source) {
        // a hold is the caster's alone: nothing has hit anyone yet
        if (!FxClient.isLocal(source.caster())) return;
        float[] level = {0.05f, 0.15f, 0.30f, 0.35f}, from = {0, 0.05f, 0.10f, 0.10f};
        int tier = Math.max(0, Math.min(3, source.tier()));
        CameraShake.tremble(from[tier] + (level[tier] - from[tier]) * progress, source);
        if (tier >= 2) sustain(Filter.COLOUR_POP, 0.25f + 0.75f * progress, rgb, source);
        // the circles lock: the last moment before the release
        if (tier == 3 && progress > 0.8f) sustain(Filter.INK_EDGES, (progress - 0.8f) * 5 * 0.7f, rgb, source);
    }

    /** The spell leaves the wand: kick, lens, speed lines, and the glow of everything that follows. */
    public static void release(String element, int rgb, Vec3 aim, FxSource source) {
        CameraShake.release(source);
        play(Filter.ABERRATION, 1, 7, rgb, aim, source);
        play(Filter.AFTER_IMAGE, 1, 6, rgb, aim, source);
        play(Filter.SPEED_LINES, 1, 7, rgb, aim, source);
        play(Filter.GRADE, 1, source.tier() == 3 ? 90 : 50, rgb, null, source);
        play(Filter.BLOOM, 1, source.tier() >= 2 ? 80 : 30, rgb, aim, source);
    }

    /**
     * A hit lands: rumble, ripple and the element's own mark on the screen.
     *
     * @param shape the spell's shape ("sphere", "line", ...)
     * @param echo  a second beat: the rumble at 60 %, and no edge of its own
     */
    public static void impact(String element, String shape, int rgb, Vec3 at, boolean echo, FxSource source) {
        CameraShake.impact(at, echo, source);
        if (source.tier() == 0) play(Filter.HIT_FLASH, 1, 3, rgb, at, source);
        if (shape.equals("sphere") || shape.equals("pillar") || shape.equals("shell")) play(Filter.RIPPLE, echo ? 0.7f : 1, 16, rgb, at, source);
        if (shape.equals("line") || shape.equals("pillar")) play(Filter.STREAK, 1, 12, rgb, at, source);
        switch (element) {
            case "storm" -> play(Filter.WHITE_OUT, echo ? 0.6f : 1, 5, rgb, at, source);
            case "void" -> play(Filter.VOID_SWIRL, 1, 14, rgb, at, source);
            case "life" -> play(Filter.GOD_RAYS, 1, 40, rgb, at, source);
            default -> {
            }
        }
        if (echo) return;
        switch (element) {
            case "fire" -> play(Filter.HEAT_SHIMMER, 1, 50, rgb, at, source);
            case "frost" -> play(Filter.FROST_LENS, 1, 60, rgb, at, source);
            case "earth" -> play(Filter.EDGE_CRACKS, 1, 20, rgb, at, source);
            default -> {
            }
        }
    }

    /**
     * A violent hit, on top of {@link #impact}: the spell's Power runes and its burst decide {@code force}
     * ({@link com.runemagic.vfx.BlastForce}), 0 to 1.
     */
    public static void blast(String element, int rgb, Vec3 at, float force, FxSource from) {
        FxSource source = from.withForce(Math.max(force, from.force()));
        CameraShake.blast(at, force, source);
        float k = 0.6f + 0.4f * force;
        play(Filter.SHOCK_FRONT, k, 18, rgb, at, source);
        play(Filter.FLARE, k, 12, rgb, at, source);
        play(Filter.ABERRATION, k, 10, rgb, at, source);
        play(Filter.HALFTONE, k, 11, rgb, at, source);
        switch (element) {
            case "storm" -> play(Filter.GLITCH, k, 12, rgb, at, source);
            // frost and earth mark the edges themselves
            case "frost", "earth" -> {
            }
            default -> play(Filter.SCORCH, k, 18 + (int) (26 * force), rgb, at, source);
        }
        if (force >= com.runemagic.vfx.BlastForce.HEAVY) {
            play(Filter.SHATTER, k, 16, rgb, at, source);
            play(Filter.AFTER_IMAGE, 0.8f, 5, rgb, at, source);
        }
    }

    /** A filter refreshed every tick it should last, instead of stacking. */
    public static void sustain(Filter filter, float strength, int rgb, FxSource source) {
        playing.removeIf(p -> p.filter == filter && p.tier == source.tier());
        play(filter, strength, 8, rgb, null, source);
        // it is already under way: no new fade in
        int i = playing.size() - 1;
        if (i >= 0 && playing.get(i).filter == filter) {
            Playing p = playing.get(i);
            playing.set(i, new Playing(p.filter, p.strength, p.start - 3, p.ticks, p.rgb, p.at, p.tier));
        }
    }

    /** Lets a running filter fade out over the next {@code left} ticks (the cinematic's frame at its end). */
    public static void finish(Filter filter, int left) {
        playing.replaceAll(p -> p.filter != filter ? p
                : new Playing(p.filter, p.strength, p.start, (int) Math.min(p.ticks, ticks - p.start + left), p.rgb, p.at, p.tier));
    }

    /**
     * One timer for every full-screen flash (filters and the massive cast's white flash): true and counted when one may
     * show now; further apart with "reduce flashing".
     */
    public static boolean takeFlash() {
        if (ticks - lastFlash < (reduceFlashing() ? FilterTable.FLASH_GAP : 4)) return false;
        lastFlash = ticks;
        return true;
    }

    static boolean reduceFlashing() {
        return ClientConfig.REDUCE_FLASHING.get();
    }

    private static double distance(Vec3 at, int caster) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 from = at;
        if (from == null) {
            Entity e = mc.level.getEntity(caster);
            if (e == null) return Double.MAX_VALUE;
            from = e.position();
        }
        return mc.gameRenderer.getMainCamera().getPosition().distanceTo(from);
    }

    // ---- the frame ----

    private static boolean glowing() {
        if (playing.isEmpty() || FxClient.shaderPackActive()) return false;
        for (Playing p : playing) if (p.filter == Filter.BLOOM || p.filter == Filter.STREAK || p.filter == Filter.GOD_RAYS) return true;
        return false;
    }

    /** Called by {@code GameRendererMixin} once the world and the hand are drawn. */
    public static void frame(DeltaTracker delta) {
        if (playing.isEmpty() || FxClient.shaderPackActive() || !PostPipeline.available()) return;
        PostParams p = params(ticks + delta.getGameTimeDeltaPartialTick(false), delta.getRealtimeDeltaTicks());
        debugState = String.format(java.util.Locale.ROOT, "glow %.2f white %.2f frame %.2f", p.glows() ? p.glow[3] : 0, p.whiteOut, p.frame[3]);
        PostPipeline.draw(p);
    }

    private static PostParams params(double time, float frameTicks) {
        PostParams out = new PostParams();
        // subtle: nothing bends, and nothing is shown inverted
        boolean bend = ClientConfig.SCREEN_FILTERS.get() == ClientConfig.ScreenFilters.FULL, reduce = reduceFlashing() || !bend;
        float glow = 0;
        int ripples = 0;
        for (int i = playing.size() - 1; i >= 0; i--) {
            Playing p = playing.get(i);
            float s = p.now(time);
            if (s <= 0) continue;
            double age = time - p.start;
            switch (p.filter) {
                case BLOOM, STREAK, GOD_RAYS -> {
                    // one kind of glow at a time: the strongest, a spell's own kind before the plain one
                    float rank = p.filter == Filter.BLOOM ? s * 0.6f : s;
                    if (rank <= glow) continue;
                    float[] at = screen(p.at);
                    if (p.filter == Filter.GOD_RAYS && at == null) continue;
                    glow = rank;
                    out.glowMode = p.filter == Filter.BLOOM ? PostParams.GlowMode.BLOOM
                            : p.filter == Filter.STREAK ? PostParams.GlowMode.STREAK : PostParams.GlowMode.RAYS;
                    colour(out.glow, p.rgb, s * (p.filter == Filter.BLOOM ? 1.1f : 1.3f));
                    if (at != null) {
                        out.lightX = at[0];
                        out.lightY = at[1];
                    }
                }
                case RIPPLE -> {
                    float[] at = screen(p.at);
                    if (at == null || ripples == 2) continue;
                    // runs out with the shockwave on the ground
                    double blocks = 1 + age * (0.8 + 0.35 * p.tier);
                    float[] r = out.ripples[ripples++];
                    r[0] = at[0];
                    r[1] = at[1];
                    r[2] = (float) Math.min(1.6, blocks * at[2]);
                    r[3] = s;
                }
                case COLOUR_POP -> colour(out.pop, p.rgb, Math.max(out.pop[3], s * 0.9f));
                case INK_EDGES -> out.ink = Math.max(out.ink, s);
                case IMPACT_FRAME -> {
                    // two-tone frames; with reduced flashing one held frame that fades, never inverted
                    float fade = reduce ? (float) Math.min(1, Math.min((age + 0.5) / 2, (p.ticks - age) / 2)) : 1;
                    if (reduce) colour(out.frame, 0x0A0A0C, Math.min(0.85f, s) * fade);
                    else colour(out.frame, dark(p.rgb), Math.min(1, s * 1.3f));
                    out.frameInvert = !reduce && ((int) age) % 2 == 0 ? 1 : 0;
                }
                case ABERRATION -> {
                    float[] at = screen(p.at);
                    if (s <= out.lens[3]) continue;
                    out.lens[0] = at == null ? 0.5f : clamp(at[0]);
                    out.lens[1] = at == null ? 0.5f : clamp(at[1]);
                    out.lens[2] = s;
                    out.lens[3] = s;
                }
                // the same length of trail at any frame rate
                case AFTER_IMAGE -> out.feedback = Math.max(out.feedback, (float) Math.min(0.9, Math.pow(0.45, Math.max(0.02, frameTicks)) * Math.min(1, s * 1.2)));
                case WHITE_OUT -> out.whiteOut = Math.max(out.whiteOut, reduce ? Math.min(0.15f, s * 0.15f) : s * 0.7f);
                case HEAT_SHIMMER -> {
                    out.shimmer = bend ? Math.max(out.shimmer, s) : 0;
                    out.shimmerTime = (float) (time / 20 % 1000);
                }
                case VOID_SWIRL -> {
                    float[] at = screen(p.at);
                    if (at == null) continue;
                    out.swirl[0] = at[0];
                    out.swirl[1] = at[1];
                    out.swirl[2] = 0.55f;
                    out.swirl[3] = bend ? s * 1.1f : 0;
                    out.swirlDark = s * (reduce ? 0.7f : 0.25f);
                    out.swirlNegative = reduce || age >= 5 ? 0 : s * 0.8f;
                }
                case GRADE -> {
                    colour(out.grade, p.rgb, Math.max(out.grade[3], s * 0.32f));
                    out.vignette = Math.max(out.vignette, s * 0.4f);
                }
                case SHOCK_FRONT -> {
                    float[] at = screen(p.at);
                    // a blast round the viewer: the wave runs out from the middle of their view
                    if (at == null && p.at != null && p.at.distanceToSqr(camera) < 9) at = new float[]{0.5f, 0.5f, 0.15f};
                    if (at == null || s <= out.front[3]) continue;
                    // the air is drawn in for an instant, then the wave runs out
                    out.frontPull = age < PULL ? s * (float) (age / PULL) : 0;
                    out.front[0] = at[0];
                    out.front[1] = at[1];
                    out.front[2] = age < PULL ? 0.0f : (float) Math.min(2.2, (age - PULL) * (1.1 + 0.3 * p.tier) * Math.max(at[2], 0.05));
                    out.front[3] = s;
                    colour(out.frontTint, p.rgb, 1);
                }
                case FLARE -> {
                    float[] at = screen(p.at);
                    if (at == null || s <= out.flareTint[3]) continue;
                    // with reduced flashing a small, dimmer light that leaves most of the screen alone
                    colour(out.flareTint, p.rgb, s * (reduce ? 0.8f : 1));
                    out.flare[0] = at[0];
                    out.flare[1] = at[1];
                    out.flare[2] = reduce ? 0.23f : 0.38f;
                    out.flare[3] = (float) (age * 0.02);
                }
                case SHATTER -> {
                    float[] at = screen(p.at);
                    if (!bend || s <= out.shatter[3]) continue;
                    out.shatter[0] = at == null ? 0.5f : clamp(at[0]);
                    out.shatter[1] = at == null ? 0.5f : clamp(at[1]);
                    out.shatter[2] = p.start % 61;
                    out.shatter[3] = s;
                }
                case HALFTONE -> colour(out.dots, p.rgb, Math.max(out.dots[3], s * 0.75f));
                case GLITCH -> {
                    out.glitch = bend ? Math.max(out.glitch, s) : 0;
                    out.glitchSeed = (float) ((long) (time / (reduce ? 4 : 2)) % 89);
                }
                case SCORCH -> colour(out.scorch, p.rgb, Math.max(out.scorch[3], s));
                case CINEMA_FRAME -> {
                    out.grain = Math.max(out.grain, s);
                    out.grainSeed = (float) ((long) (time * 1.2) % 97);
                }
                default -> {
                }
            }
        }
        return out;
    }

    /** Where a point is on the screen: x and y (0 to 1, y up) and how many screen heights a block there spans; null behind the camera. */
    private static float[] screen(Vec3 at) {
        if (at == null || view == null) return null;
        Vec3 d = at.subtract(camera);
        Vector4f v = new Vector4f((float) d.x, (float) d.y, (float) d.z, 1).mul(view);
        float depth = -v.z;
        if (depth < 0.5f) return null;
        v.mul(projection);
        return new float[]{v.x / v.w * 0.5f + 0.5f, v.y / v.w * 0.5f + 0.5f, projection.m11() * 0.5f / depth};
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private static int dark(int rgb) {
        return (int) ((rgb >> 16 & 255) * 0.3f) << 16 | (int) ((rgb >> 8 & 255) * 0.3f) << 8 | (int) ((rgb & 255) * 0.3f);
    }

    private static void colour(float[] into, int rgb, float strength) {
        into[0] = (rgb >> 16 & 255) / 255f;
        into[1] = (rgb >> 8 & 255) / 255f;
        into[2] = (rgb & 255) / 255f;
        into[3] = strength;
    }
}
