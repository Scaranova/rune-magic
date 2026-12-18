package com.runemagic.client.vfx;

/**
 * The numbers of a charge: its tier, how everything grows with the charged fraction {@code p} (0 to 1), and
 * how the circles lock once ready. Nothing here levels off before ready: size, light, speed, density and pitch all
 * keep rising. Free of Minecraft types.
 */
final class ChargePlan {

    static final int SMALL = 0, MEDIUM = 1, LARGE = 2, MASSIVE = 3;
    /** Ticks the circles take to snap into line, and a release or a fizzle to clear them. */
    static final int LOCK = 4, CAST_OUT = 4, FIZZLE = 10;
    /** Ticks of one slow breath of the armed loop. */
    static final int BREATH = 32;
    /** Rays of the star that stands at the wand once ready. */
    static final int RAYS = 12;

    /** Particles a tick at the end of the charge, by tier. */
    private static final double[] RATE = {2.5, 5, 8, 16};
    /** Longest a charge particle lives. */
    static final int MOTE_LIFE = 22;

    private ChargePlan() {
    }

    /** @param power the packet's: about 0.1 small, 0.25 medium, 0.45 large, 0.6 and up massive */
    static int tier(float power, boolean massive) {
        return massive ? MASSIVE : power >= 0.35f ? LARGE : power >= 0.17f ? MEDIUM : SMALL;
    }

    /** Size and light: from a third to full, gathering pace. */
    static double grow(double p) {
        return 0.3 + 0.7 * Math.pow(FxMath.clamp01(p), 1.25);
    }

    /** How far a part that starts at fraction {@code from} has assembled over the next {@code span}, 0 to 1. */
    static double birth(double p, double from, double span) {
        return FxMath.smooth(FxMath.clamp01((p - from) / span));
    }

    /**
     * Degrees turned after fraction {@code p} of a charge of {@code ticks}: the speed goes from {@code w0} to
     * {@code w1} degrees a tick, so the turn itself is smooth whatever the frame rate.
     */
    static double turned(double p, double ticks, double w0, double w1) {
        p = FxMath.clamp01(p);
        return ticks * (w0 * p + (w1 - w0) * p * p * p / 3);
    }

    /** The angle of a circle {@code since} ticks after ready: it runs on to the next 45 degree mark and stays there. */
    static double locked(double angle, double since) {
        double mark = (Math.floor(angle / 45) + 1) * 45;
        return angle + (mark - angle) * FxMath.pop(FxMath.clamp01(since / LOCK));
    }

    /** Size factor of the jolt as the circles lock: 1.22 down to 1. */
    static double jolt(double since) {
        double t = FxMath.clamp01(since / (LOCK * 2.0));
        return 1 + 0.22 * (1 - t) * (1 - t);
    }

    /** The armed loop's slow breath, 0 to 1. */
    static double breath(double since) {
        return 0.5 - 0.5 * Math.cos(since * Math.PI * 2 / BREATH);
    }

    /** Particles to spawn on this tick, before the viewer's quality and distance. */
    static double rate(int tier, double p, boolean ready) {
        return ready ? RATE[tier] * 0.3 : RATE[tier] * (0.2 + 0.8 * p * p);
    }

    /** Pitch of the charge's sounds: rises the whole way. */
    static float pitch(double p) {
        return (float) (0.55 + 1.05 * FxMath.clamp01(p));
    }

    /** Ticks between two clicks of a trigger's outer gear, or two notes of the element: ever closer. */
    static int interval(double p) {
        return (int) Math.round(9 - 6 * FxMath.clamp01(p));
    }

    /** How hard the arm trembles, 0 to 1: only near the end, only for big spells; a ready hold keeps a little. */
    static double tremble(int tier, double p, boolean ready) {
        double most = switch (tier) {
            case LARGE -> 0.45;
            case MASSIVE -> 1;
            default -> 0;
        };
        double t = FxMath.clamp01((p - 0.5) / 0.5);
        return most * (ready ? 0.3 : t * t);
    }

    /**
     * Largest half size for a circle that must leave the aim free: {@code off} blocks beside the line of sight.
     */
    static double clear(double half, double off) {
        return Math.min(half, Math.max(0.04, 0.75 * off));
    }
}
