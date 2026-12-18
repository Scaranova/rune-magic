package com.runemagic.client.cinematic;

import com.runemagic.client.ClientConfig;
import com.runemagic.client.post.ScreenFx;
import com.runemagic.client.vfx.CameraShake;
import com.runemagic.client.vfx.FxSource;
import com.runemagic.client.vfx.VfxClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Client half of spell cinematics (docs/VFX-PASS2.md section 8). Owns at most one running camera move;
 * {@code CameraMixin} asks it for the pose each frame. Each cast is shot in one {@link CameraStyle}, picked at random;
 * {@link StyleRunner} decides the cuts from the spell's beats; here
 * are the player, the walls, the settings and the safety rules. Purely visual: the player entity, its input and the
 * spell are untouched. The camera only moves once the spell is released: the charge stays in the player's own view, so
 * aiming is never taken away.
 */
public final class CinematicDirector {

    /** Camera pose for one frame. {@code detached}: far enough from the head to draw the player model. */
    public record Pose(Vec3 position, float yaw, float pitch, boolean detached) {
    }

    private record Pending(String kind, Vec3 at, double size, long time, long told) {
    }

    private static final double RELEASE_TICKS = 8;
    /** No new cinematic for this long after one ends, so repeated casts do not keep the camera away. */
    private static final long GAP_TICKS = 100;
    private static final double MODEL_DISTANCE = 0.8;
    /** Rough size of a massive spell, for the framing. */
    private static final double SIZE = 6;
    /** What arrives this long before the cinematic starts still counts for it. */
    private static final int KEEP = 5;
    private static final int BRASS = 0xFFC247;

    /** Dev only (client/VfxShoot): pins the camera so screenshots of different styles match. */
    public static Pose fixedPose;
    /** Debug (screenshots): cinematics received and cinematics started, and charges received. */
    public static int debugRequests, debugStarts, debugCharges;
    private static long ticks;
    private static long earliestStart;

    /** Debug (screenshots): the style to shoot in (an id), and the seed of the random choices; null: random. */
    public static String debugStyle;
    public static Long debugSeed;

    private static StyleRunner runner;
    private static CameraStyle lastStyle;
    /** How black the screen is this frame (the fading ending). */
    private static double fade;
    private static ClientLevel level;
    /** Tick of the release, time 0 of the shots. */
    private static long startTick;
    private static double skipTime;
    private static int lastHurtTime;
    private static float lastHealth;
    private static boolean modelShown;
    /** This frame's field-of-view factor and roll, for the viewport events. */
    private static double fov = 1, roll;
    private static boolean returning;

    /** The set piece and colour of the spell being cast, told just before its cinematic starts (or during the hold). */
    private static String scriptId;
    private static int scriptRgb = BRASS;
    private static long scriptTold = Long.MIN_VALUE / 2;
    private static boolean family;
    private static final List<Pending> pending = new ArrayList<>();
    private static Supplier<Vec3> ride;
    private static long rideTold = Long.MIN_VALUE / 2;

    private CinematicDirector() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(CinematicDirector::onTick);
        NeoForge.EVENT_BUS.addListener(CinematicDirector::onKey);
        NeoForge.EVENT_BUS.addListener(CinematicDirector::onScreen);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> stop());
        NeoForge.EVENT_BUS.addListener((RenderHandEvent e) -> {
            if (modelShown) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Pre e) -> {
            // drawn only while a cinematic runs, so it can never stick
            if (isPlaying() && fade > 0.01) {
                e.getGuiGraphics().fill(0, 0, e.getGuiGraphics().guiWidth(), e.getGuiGraphics().guiHeight(),
                        (int) (Math.min(1, fade) * 255) << 24);
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre e) -> {
            // the shot alone: no hearts, hotbar, chat or crosshair (the bars and filters are drawn before the layers)
            if (isPlaying()) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> {
            if (isPlaying() && fov != 1) e.setFOV(e.getFOV() * fov);
        });
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeCameraAngles e) -> {
            // the shake adds its own part, before or after
            if (isPlaying() && roll != 0) e.setRoll(e.getRoll() + (float) roll);
        });
    }

    /** True while the cinematic camera is running. */
    public static boolean isPlaying() {
        return runner != null;
    }

    /** Debug (screenshots): {place of the shot in its style, progress 0..1 within it}, or null when nothing is on screen. */
    public static double[] debugProgress() {
        if (!isPlaying()) return null;
        return new double[]{runner.index(), runner.progress(ticks - startTick)};
    }

    /** Debug (screenshots): the camera move on screen ("END" on the way back), or "". */
    public static String debugShot() {
        if (!isPlaying()) return "";
        return runner.ending(ticks - startTick) ? "END" : runner.shot().move().name();
    }

    /** Debug (screenshots): the style of the running or last cinematic, or "". */
    public static String debugStyleShown() {
        return lastStyle == null ? "" : lastStyle.id();
    }

    /** Debug (screenshots): lets the next cinematic start at once, and this frame's FOV factor and roll. */
    public static void debugClearGap() {
        earliestStart = 0;
    }

    public static double debugFov() {
        return fov;
    }

    public static double debugRoll() {
        return roll;
    }

    private static boolean allowed(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (ticks < earliestStart || player == null || mc.level == null || mc.screen != null) return false;
        if (!ClientConfig.SPELL_CINEMATICS.get()
                || ClientConfig.CINEMATIC_INTENSITY.get() == ClientConfig.CinematicIntensity.OFF) return false;
        if (!player.isAlive() || player.isSleeping()) return false;
        if (!mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != player) return false;
        return player.hurtTime <= 0;
    }

    private static boolean calm() {
        return ClientConfig.CINEMATIC_INTENSITY.get() == ClientConfig.CinematicIntensity.CALM;
    }

    /**
     * A hold for a cinematic cast began. The camera stays in the player's view while they aim;
     * only counted, for the screenshot harness.
     */
    public static void charge(int chargeTicks) {
        debugCharges++;
    }

    /** The server's word that the cinematic must end (the caster was tagged in PvP): back to the player at once. */
    public static void cancel() {
        pending.clear();
        stop();
    }

    /** The cast happened: the camera leaves the player's eyes, framed by their aim of this moment. */
    public static void start(Vec3 aim, List<Vec3> keyMoments) {
        debugRequests++;
        Minecraft mc = Minecraft.getInstance();
        if (isPlaying() || !allowed(mc)) return;
        LocalPlayer player = mc.player;
        level = mc.level;
        startTick = ticks;
        skipTime = -1;
        returning = false;
        lastHurtTime = player.hurtTime;
        lastHealth = player.getHealth();
        String id = ticks - scriptTold <= KEEP ? scriptId : null;
        if (id == null) scriptRgb = BRASS;
        scriptId = null;
        family = !CameraStyle.SUITS.containsKey(id == null ? "" : id);
        if (ticks - rideTold > KEEP) ride = null;
        java.util.Random random = debugSeed != null ? new java.util.Random(debugSeed) : new java.util.Random();
        CameraStyle style = CameraStyle.pick(id, calm(), lastStyle, random);
        for (CameraStyle forced : CameraStyle.ALL) if (forced.id().equals(debugStyle)) style = forced;
        lastStyle = style;
        fade = 0;
        Vec3 target = keyMoments.isEmpty() ? aim : keyMoments.get(0);
        runner = new StyleRunner(style, StyleRunner.Take.random(random), arr(player.getEyePosition()), player.getYRot(), arr(target), SIZE);
        for (Pending p : pending) if (ticks - p.told <= KEEP) apply(p);
        pending.clear();
        ScreenFx.play(ScreenFx.Filter.CINEMA_FRAME, 1, style.ticks() + 20, 0, null, source(player));
        if (!calm()) CameraShake.handheld(true);
        debugStarts++;
    }

    /**
     * The set piece the cinematic of the spell being cast is for (it decides the camera styles), and its colour. Told at the release, or
     * at any tick of the hold before it; an unknown id gets the family's styles.
     */
    public static void script(String setPieceId, int rgb) {
        scriptId = setPieceId;
        scriptRgb = rgb;
        scriptTold = ticks;
    }

    public static void script(String setPieceId) {
        script(setPieceId, BRASS);
    }

    /**
     * The spell reaches a moment its shots may wait for ({@code imp}, {@code burst}, {@code echo}, {@code shell1},
     * {@code tell}, {@code lock}, {@code quiet}, {@code land}, {@code fire}, {@code last}), {@code inTicks} from now: say
     * it as early as it is known, so the camera is there before it. Any other name marks a place for a RACK or PUSH
     * ({@code wall}, {@code ally}, ...). Local caster only; a call up to {@value #KEEP} ticks before the start counts.
     *
     * @param size rough radius in blocks of what happens there, for the framing
     */
    public static void beat(String kind, Vec3 at, double size, int inTicks) {
        Pending p = new Pending(kind, at, size, ticks + inTicks, ticks);
        if (isPlaying()) apply(p);
        else {
            pending.removeIf(o -> ticks - o.told > KEEP);
            pending.add(p);
        }
    }

    private static void apply(Pending p) {
        if (p.kind.isEmpty()) runner.retarget(arr(p.at), p.size);
        else runner.beat(p.kind, p.time - startTick, arr(p.at), p.size);
    }

    /** What a chase shot follows (a shell, a drone); {@code head} gives null once it is gone. */
    public static void ride(Supplier<Vec3> head) {
        ride = head;
        rideTold = ticks;
    }

    /**
     * Frames the cinematic on {@code centre}: where an Artillery Strike's shells will land, a Pillar's column. Called by
     * the visuals when that packet arrives, which is just before the cinematic starts.
     *
     * @param size rough size in blocks, for the framing
     */
    public static void focus(Vec3 centre, double size, int holdTicks) {
        beat("", centre, size, 0);
    }

    /** A hit of the caster's spell: the first is the impact; a spell without a set piece has its second beat here too. */
    public static void addKeyMoment(Vec3 point) {
        boolean first = isPlaying() ? !runner.knows("imp") : pending.stream().noneMatch(p -> p.kind.equals("imp"));
        if (first) {
            beat("imp", point, 0, 0);
            hitAt = ticks;
        } else if (isPlaying() && family && ticks - hitAt >= 8 && !runner.knows("echo")) beat("echo", point, 0, 0);
    }

    private static long hitAt;

    private static FxSource source(LocalPlayer me) {
        return new FxSource(me.getId(), family ? 2 : 3, true);
    }

    /** Ends the cinematic at once, back in the player's view. */
    private static void stop() {
        if (isPlaying()) {
            earliestStart = ticks + GAP_TICKS;
            ScreenFx.finish(ScreenFx.Filter.CINEMA_FRAME, 6);
            CameraShake.handheld(false);
            VfxClock.scale(1, 0);
        }
        runner = null;
        fade = 0;
        modelShown = false;
        level = null;
        ride = null;
        fov = 1;
        roll = 0;
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        ticks++;
        if (!isPlaying()) return;
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || mc.level != level || mc.getCameraEntity() != player
                || !mc.options.getCameraType().isFirstPerson()) {
            stop();
            return;
        }
        // Being hurt cuts the camera immediately: it must never cost a fight.
        if (player.hurtTime > lastHurtTime || player.getHealth() < lastHealth) {
            stop();
            return;
        }
        lastHurtTime = player.hurtTime;
        lastHealth = player.getHealth();
        double time = ticks - startTick;
        for (StyleRunner.Cue cue : runner.tick(time)) play(cue, player);
        if (!returning && runner.ending(time)) {
            returning = true;
            ScreenFx.finish(ScreenFx.Filter.CINEMA_FRAME, runner.style().ending().ticks);
            CameraShake.handheld(false);
        }
        if (runner.done(time) || (skipTime >= 0 && ticks - skipTime >= RELEASE_TICKS)) stop();
    }

    /** The world answers the camera: the decoration slows or freezes, and the screen marks it. */
    private static void play(StyleRunner.Cue cue, LocalPlayer player) {
        FxSource source = source(player);
        Vec3 at = vec(cue.at());
        // calm: the world is left alone
        if (calm() && cue.kind() != StyleRunner.Cue.Kind.CUT) return;
        switch (cue.kind()) {
            case SLOW -> VfxClock.scale(0.3, cue.ticks());
            case FREEZE -> {
                VfxClock.hitStop(cue.ticks());
                ScreenFx.play(ScreenFx.Filter.IMPACT_FRAME, 1, cue.ticks() + 1, scriptRgb, at, source);
                ScreenFx.play(ScreenFx.Filter.INK_EDGES, 1, cue.ticks() + 6, scriptRgb, at, source);
            }
            case CUT -> {
                chooseSide(player);
                if (runner.shot().move() == CameraStyle.Move.CHASE) {
                    ScreenFx.play(ScreenFx.Filter.AFTER_IMAGE, 1, 8, scriptRgb, null, source);
                    ScreenFx.play(ScreenFx.Filter.SPEED_LINES, 1, 10, scriptRgb, null, source);
                }
            }
        }
    }

    /** Takes the planned position, its mirror or one three blocks higher: the first with a clear view of the subject. */
    private static void chooseSide(LocalPlayer player) {
        double time = ticks - startTick + 3;
        int best = 0;
        double most = -1;
        for (int v = 0; v < 3 && most < 0.97; v++) {
            runner.variant(v);
            StyleRunner.Frame f = runner.frame(time, scene(player, 1));
            Vec3 from = vec(f.anchor()), to = vec(f.pos());
            double clear = clip(player, from, to).distanceTo(from) / Math.max(1e-3, to.distanceTo(from));
            if (clear > most + 0.02) {
                most = clear;
                best = v;
            }
        }
        runner.variant(best);
    }

    private static StyleRunner.Scene scene(LocalPlayer player, float partialTick) {
        Vec3 head = ride == null ? null : ride.get();
        return new StyleRunner.Scene(arr(player.getEyePosition(partialTick)), head == null ? null : arr(head));
    }

    private static void skip() {
        if (isPlaying() && skipTime < 0) skipTime = ticks;
    }

    private static void onKey(InputEvent.Key event) {
        // Only a fresh press: a key already held when the spell was cast does not skip.
        if (!isPlaying() || event.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        var o = mc.options;
        int key = event.getKey(), scan = event.getScanCode();
        if (o.keyUp.matches(key, scan) || o.keyDown.matches(key, scan) || o.keyLeft.matches(key, scan)
                || o.keyRight.matches(key, scan) || o.keyJump.matches(key, scan) || o.keyShift.matches(key, scan)) {
            skip();
        }
    }

    private static void onScreen(ScreenEvent.Opening event) {
        // Any screen ends the cinematic, so Esc skips it. Never cancel the pause screen: in singleplayer
        // Minecraft pauses the sound engine right after opening it.
        if (event.getNewScreen() != null) stop();
    }

    /** The camera pose for this frame, or null to leave the vanilla camera alone. */
    public static Pose pose(float partialTick) {
        if (fixedPose != null) return fixedPose;
        fov = 1;
        roll = 0;
        if (!isPlaying()) return null;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.level() != level) return null;
        double time = ticks - startTick + partialTick;
        if (time < 0) return null;

        Vec3 eye = player.getEyePosition(partialTick);
        StyleRunner.Frame f = runner.frame(time, scene(player, partialTick));
        fade = f.fade();
        double w = f.weight();
        if (skipTime >= 0) w *= CameraPath.release(ticks + partialTick - skipTime, RELEASE_TICKS);
        Vec3 shot = vec(f.pos());
        Vec3 wanted = eye.add(shot.subtract(eye).scale(w));
        // never through a wall: the camera stays on the near side of whatever hides what it must see
        Vec3 anchor = w < 0.999 ? eye : vec(f.anchor());
        Vec3 position = clip(player, anchor, wanted);

        Vec3 look = vec(f.look()).subtract(position);
        float ownYaw = player.getViewYRot(partialTick), ownPitch = player.getViewXRot(partialTick);
        double yaw = ownYaw, pitch = ownPitch;
        if (look.lengthSqr() > 1e-6) {
            double toYaw = Math.toDegrees(Math.atan2(-look.x, look.z));
            double toPitch = -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance()));
            yaw = CameraPath.lerpDegrees(w, ownYaw, toYaw);
            pitch = Mth.lerp(w, ownPitch, toPitch);
        }
        fov = 1 + (f.fov() - 1) * w;
        roll = f.roll() * w;
        modelShown = position.distanceTo(eye) > MODEL_DISTANCE;
        return new Pose(position, (float) yaw, (float) pitch, modelShown);
    }

    private static double[] arr(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    private static Vec3 vec(double[] a) {
        return new Vec3(a[0], a[1], a[2]);
    }

    /** Pulls the camera in front of any block between it and the anchor, like vanilla third person. */
    private static Vec3 clip(LocalPlayer player, Vec3 eye, Vec3 wanted) {
        Vec3 offset = wanted.subtract(eye);
        double length = offset.length();
        if (length < 1e-6) return eye;
        double allowed = length;
        for (int i = 0; i < 8; i++) {
            Vec3 from = eye.add(((i & 1) * 2 - 1) * 0.1, ((i >> 1 & 1) * 2 - 1) * 0.1, ((i >> 2 & 1) * 2 - 1) * 0.1);
            HitResult hit = player.level().clip(new ClipContext(from, from.add(offset), ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS) allowed = Math.min(allowed, hit.getLocation().distanceTo(from));
        }
        return eye.add(offset.scale(allowed / length));
    }
}
