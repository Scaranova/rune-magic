package com.runemagic.client.cinematic;

/** The maths of the cinematic camera move. No Minecraft types, so it is unit-tested. */
public final class CameraPath {

    public static final int MIN_TICKS = 40, MAX_TICKS = 80;
    /** Share of the move spent blending out of, and again back into, the player's own view. */
    static final double BLEND = 0.25;
    static final double SWEEP_DEGREES = 140, RADIUS = 4.5, LOW = 0.6, HIGH = 2.8;

    private CameraPath() {
    }

    public static int durationTicks(int keyMoments) {
        return Math.max(MIN_TICKS, Math.min(MAX_TICKS, 50 + 10 * keyMoments));
    }

    /** Smootherstep on [0, 1]: zero velocity and acceleration at both ends. */
    public static double ease(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * x * (x * (x * 6 - 15) + 10);
    }

    /** How much of the cinematic pose applies at progress t: 0 = the player's own view, 1 = fully detached. */
    public static double weight(double t) {
        return Math.min(ease(t / BLEND), ease((1 - t) / BLEND));
    }

    /** Factor on the weight while a skipped cinematic returns to the player. */
    public static double release(double ticksSinceSkip, double releaseTicks) {
        return 1 - ease(ticksSinceSkip / releaseTicks);
    }

    /** Camera offset {x, y, z} from the player's eyes, starting behind a player who faced {@code startYaw}. */
    public static double[] offset(double t, double startYaw) {
        double e = ease(t);
        double a = Math.toRadians(startYaw + SWEEP_DEGREES * e);
        // Minecraft yaw: forward is (-sin, cos), so behind is (sin, -cos).
        return new double[]{Math.sin(a) * RADIUS, LOW + (HIGH - LOW) * e, -Math.cos(a) * RADIUS};
    }

    /** Which of {@code count} focus points the camera is heading for at progress t. */
    public static int focusIndex(double t, int count) {
        double u = (t - 0.15) / 0.6;
        return Math.max(0, Math.min(count - 1, (int) Math.floor(u * count)));
    }

    /** Interpolates angles in degrees the short way round. */
    public static double lerpDegrees(double w, double from, double to) {
        double d = ((to - from) % 360 + 540) % 360 - 180;
        return from + w * d;
    }
}
