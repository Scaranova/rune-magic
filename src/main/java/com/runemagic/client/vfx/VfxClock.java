package com.runemagic.client.vfx;

/**
 * The mod's own decoration clock (docs/VFX-PASS2.md, slow beats and hit-stops). The world never slows: only visuals
 * marked as decoration follow this clock. Tells and server-timed schedules run in real time. Free of Minecraft types.
 */
public final class VfxClock {

    /** Longest hit-stop: a freeze is 2 or 3 ticks. */
    static final int MAX_STOP = 6;

    private static double factor = 1, rate = 1, carry;
    private static int scaleTicks, stopTicks;

    private VfxClock() {
    }

    /** Runs decoration at {@code f} (0..1) times real speed for the next {@code ticks} ticks; the latest call wins. */
    public static void scale(double f, int ticks) {
        factor = FxMath.clamp01(f);
        scaleTicks = Math.max(0, ticks);
    }

    /** Freezes decoration for {@code ticks} ticks. */
    public static void hitStop(int ticks) {
        stopTicks = Math.max(stopTicks, Math.min(MAX_STOP, ticks));
    }

    public static void reset() {
        factor = rate = 1;
        carry = 0;
        scaleTicks = stopTicks = 0;
    }

    /** Advances one client tick; whether decoration takes a step on it. */
    static boolean tick() {
        if (stopTicks > 0) {
            stopTicks--;
            if (scaleTicks > 0) scaleTicks--;
            rate = 0;
            return false;
        }
        if (scaleTicks <= 0) {
            rate = 1;
            carry = 0;
            return true;
        }
        scaleTicks--;
        rate = factor;
        carry += rate;
        if (carry < 1 - 1e-9) return false;
        carry = Math.max(0, carry - 1);
        return true;
    }

    /** The interpolation factor of decoration for a frame at real partial tick {@code partial}. */
    static float partial(float partial) {
        if (rate == 0) return 1;
        if (rate == 1 && carry == 0) return partial;
        return (float) Math.min(1, carry + partial * rate);
    }
}
