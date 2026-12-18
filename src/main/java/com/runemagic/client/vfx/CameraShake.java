package com.runemagic.client.vfx;

import com.runemagic.client.ClientConfig;
import com.runemagic.client.post.ShakeModel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The trauma shake model of docs/VFX-PASS2.md section 8 in the game; the maths is {@link ShakeModel}. Callers never
 * check distance, config or fairness; they pass the {@link FxSource}. Only the view turns: the player's aim does not.
 */
public final class CameraShake {

    // per size: small, medium, massive, set piece
    private static final float[] KICK = {0.3f, 0.8f, 1.5f, 2.5f};
    private static final float[] RUMBLE = {0.10f, 0.25f, 0.50f, 0.80f};
    private static final float[] RADIUS = {8, 16, 32, 48};
    /** Later hits of one spell (an echo, a barrage's other shells) shake less. */
    private static final float ECHO = 0.6f;

    private static final ShakeModel model = new ShakeModel();

    private CameraShake() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            if (!Minecraft.getInstance().isPaused()) model.tick();
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> model.clear());
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov e) -> {
            double k = ClientConfig.SCREEN_SHAKE.get() / 100.0 * Minecraft.getInstance().options.fovEffectScale().get();
            double p = k <= 0 ? 0 : model.punch(e.getPartialTick()) * k;
            if (p != 0) e.setFOV(e.getFOV() * (1 - p));
        });
        // the one place the shake reaches the view, in and out of a cinematic
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeCameraAngles e) -> {
            float[] o = offset((float) e.getPartialTick());
            if (o[0] == 0 && o[1] == 0 && o[2] == 0) return;
            e.setYaw(e.getYaw() + o[0]);
            e.setPitch(e.getPitch() + o[1]);
            e.setRoll(e.getRoll() + o[2]);
        });
    }

    /** The charge tremble: a trauma floor, called each tick of a hold. */
    public static void tremble(float level, FxSource source) {
        if (source.safe() && FxClient.isLocal(source.caster())) model.tremble(level);
    }

    /** The release kick, in degrees of pitch: the caster's alone. */
    public static void kick(float degrees, FxSource source) {
        if (source.safe() && FxClient.isLocal(source.caster())) model.kick(degrees);
    }

    /**
     * Trauma added by a hit at {@code at}. Full for whoever the spell affects; for a bystander it falls off to nothing
     * at the size's reach; the caster's falls off to nothing at {@code radius}.
     */
    public static void rumble(float trauma, Vec3 at, float radius, FxSource source) {
        var me = Minecraft.getInstance().player;
        if (me == null) return;
        boolean own = FxClient.isLocal(source.caster());
        if (!own && FxClient.affected(source.caster())) {
            model.rumble(trauma);
            return;
        }
        double reach = own ? radius : FxClient.reach(source.tier());
        if (reach > 0) model.rumble(trauma * ShakeModel.falloff(me.position().distanceTo(at), reach));
    }

    /** The slow drift after a massive spell. */
    public static void sway(int ticks, FxSource source) {
        if (source.safe() && FxClient.isLocal(source.caster()) && ClientConfig.CINEMATIC_INTENSITY.get() == ClientConfig.CinematicIntensity.FULL) {
            model.sway(ticks);
        }
    }

    /** The release of a spell of this size. */
    public static void release(FxSource source) {
        kick(KICK[tier(source)], source);
    }

    /** A hit of a spell of this size. */
    public static void impact(Vec3 at, boolean echo, FxSource source) {
        int t = tier(source);
        rumble(RUMBLE[t] * (echo ? ECHO : 1), at, RADIUS[t], source);
        if (t >= 2 && !echo) sway(60, source);
    }

    /** A blast: the view jumps in and springs back, and shakes longer. Never the view of a player the caster could harm. */
    public static void blast(Vec3 at, float force, FxSource source) {
        int t = tier(source);
        rumble(0.30f * force, at, RADIUS[t] * 1.5f, source);
        var me = Minecraft.getInstance().player;
        if (me == null || !source.safe()) return;
        boolean own = FxClient.isLocal(source.caster());
        double reach = own ? RADIUS[t] * 1.5 : FxClient.reach(t);
        double felt = !own && FxClient.affected(source.caster()) ? 1 : ShakeModel.falloff(me.position().distanceTo(at), reach);
        model.punchIn(felt * force * (0.5 + 0.17 * t) * ShakeModel.MAX_PUNCH);
    }

    /** The cinematic camera is held by a hand. */
    public static void handheld(boolean on) {
        model.handheld(on);
    }

    /** An old-style shake of {@code degrees}: trauma up to that level, never stacked on a stronger one. */
    static void atLeast(double degrees) {
        model.rumble(Math.sqrt(Math.min(1, Math.max(0, degrees) / ShakeModel.MAX_TURN)) - model.trauma());
    }

    private static int tier(FxSource s) {
        return Math.max(0, Math.min(3, s.tier()));
    }

    /** Camera offset now as {yaw, pitch, roll} in degrees, after the player's "Camera shake" setting. */
    public static float[] offset(float partialTick) {
        double k = ClientConfig.SCREEN_SHAKE.get() / 100.0;
        if (k <= 0) return new float[3];
        double[] o = model.offset(partialTick);
        return new float[]{(float) (o[0] * k), (float) (o[1] * k), (float) (o[2] * k)};
    }
}
