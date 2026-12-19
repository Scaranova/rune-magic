package com.runemagic.client.vfx;


import java.util.Random;

/**
 * The maths of the spell visuals, free of rendering so it can be unit-tested: the named curves of docs/VFX.md
 * section 9, the scale and budget rules of sections 3 and 12, seeded arcs (section 5, Storm) and the cone fan
 * (section 6).
 */
public final class FxMath {

    /** Particles per cast after the scale multiplier (section 12): small, medium, massive. */
    public static final int[] BUDGET = {100, 320, 800};
    /** Particle multiplier per scale (section 3). */
    public static final int[] MULTIPLIER = {1, 2, 4};
    /** After-layer life per scale, ticks (section 3 "linger"). */
    public static final int[] LINGER = {10, 24, 50};
    /** Glyph hold per scale, ticks (section 4). */
    public static final int[] GLYPH_HOLD = {6, 10, 20};
    /** Particles of a spectacle cast's sky, impact and aftermath, on top of its massive budget. */
    public static final int SPECTACLE_BUDGET = 2000;
    /** Shares of a cast's particles: charge, release and travel, impact, linger (docs/VFX-PASS2.md section 2). */
    public static final double[] PHASE_SHARE = {0.15, 0.25, 0.40, 0.20};

    private FxMath() {
    }

    /**
     * Several lights can meet at the wand. Keep their cores visible but let the scene show through
     * when a soft flash alone would cover the view. Use the actual camera, including a moving shot.
     */
    static float flashGain(float distanceSquared, float halfSize) {
        if (halfSize <= 0 || distanceSquared >= 2.25f * halfSize * halfSize) return 1;
        double t = distanceSquared / (2.25 * halfSize * halfSize);
        return (float) (0.08 + 0.92 * smooth(t));
    }

    // ---- curves (section 9), t in 0..1 ----

    /** Ease-out-back with overshoot 1.2: glyph pop-in, trap snap. */
    public static double pop(double t) {
        t = clamp01(t);
        double c1 = 1.2, c3 = c1 + 1;
        return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2);
    }

    /** Ease-out-cubic: CW rings, impact spreads. */
    public static double burst(double t) {
        t = clamp01(t);
        return 1 - Math.pow(1 - t, 3);
    }

    /** Ease-in-quad: CCW rings, pulls, tethers. */
    public static double collapse(double t) {
        t = clamp01(t);
        return t * t;
    }

    /** Alpha 1 until 0.3, then smoothstep to 0. */
    public static double fade(double t) {
        t = clamp01(t);
        return t < 0.3 ? 1 : 1 - smooth((t - 0.3) / 0.7);
    }

    /** Size factor: 0.6 to 1 by 0.2, then linear to {@code growTo} (1.4 in the doc, smoke uses more). */
    public static double grow(double t, double growTo) {
        t = clamp01(t);
        return t < 0.2 ? 0.6 + 2 * t : 1 + (growTo - 1) * (t - 0.2) / 0.8;
    }

    /** 0.85 + 0.15 noise(seed, tick). */
    public static double flicker(int seed, long tick) {
        return 0.85 + 0.15 * hash(seed, (int) tick);
    }

    public static double smooth(double t) {
        t = clamp01(t);
        return t * t * (3 - 2 * t);
    }

    public static double clamp01(double t) {
        return t < 0 ? 0 : t > 1 ? 1 : t;
    }

    /** Deterministic value noise in [0, 1). */
    public static double hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0x7fffffff) / (double) 0x80000000L;
    }

    // ---- scale, stacks, budget ----

    /** Sprite size factor of an element stacked n times: n^0.375 (section 3). */
    public static double stackSize(int n) {
        return Math.pow(Math.max(1, n), 0.375);
    }

    /** Particle count factor of an element stacked n times: n^0.75. */
    public static double stackCount(int n) {
        return Math.pow(Math.max(1, n), 0.75);
    }

    /**
     * Takes one effect's particles from its cast's budget ({@code left[0]}, started at {@link #BUDGET}): the effect's
     * share is the cast budget halved per trigger level, and it never gets more than is left. Once the cast's budget
     * is spent, its effects get 0 (tells still show: they never count against a budget).
     */
    public static int take(int[] left, int scale, int depth) {
        int share = BUDGET[Math.max(0, Math.min(2, scale))] >> Math.min(8, Math.max(0, depth));
        int give = Math.max(0, Math.min(left[0], share));
        left[0] -= give;
        return give;
    }

    /** Burst particles one barrage shell owns: its landing and its echo, apart from the cast's budget. */
    public static final int SHELL_BUDGET = 360;

    /** Takes a barrage shell's burst from that shell's own pool: the landing leaves a third for its echo. */
    public static int takeShell(int[] left, boolean first) {
        int share = first ? SHELL_BUDGET * 2 / 3 : SHELL_BUDGET / 3;
        int give = Math.max(0, Math.min(left[0], share));
        left[0] -= give;
        return give;
    }

    /**
     * Scales the wanted counts down so they fit {@code budget}, keeping their ratios. Each count is first multiplied
     * by {@code multiplier} (scale, stacks, quality, distance).
     */
    public static int[] fit(int budget, double multiplier, int... base) {
        double total = 0;
        double[] want = new double[base.length];
        for (int i = 0; i < base.length; i++) total += want[i] = base[i] * Math.max(0, multiplier);
        double k = total > budget ? budget / total : 1;
        int[] out = new int[base.length];
        for (int i = 0; i < base.length; i++) out[i] = (int) Math.floor(want[i] * k);
        return out;
    }

    /**
     * Level-of-detail factor by camera distance (section 12): full under 16 blocks, half to 48, a quarter (core and
     * tells only) to 96, nothing beyond.
     */
    public static double lod(double distance) {
        if (distance < 16) return 1;
        if (distance < 48) return 0.5;
        if (distance < 96) return 0.25;
        return 0;
    }

    /** Glyph ring speed in degrees per second: 6 x rpm, compressed above 64 rpm (section 4). */
    public static double glyphDegPerSecond(double rpm) {
        rpm = Math.abs(rpm);
        return rpm <= 64 ? 6 * rpm : 384 * Math.sqrt(rpm / 64);
    }

    /** Sound pitch from rpm and polarity, before the per-sound base pitch (section 11). */
    public static double pitch(double rpm, boolean cw) {
        double p = Math.max(0.7, Math.min(1.4, Math.pow(Math.max(1e-3, Math.abs(rpm)) / 32, 0.25)));
        return cw ? p : p * 0.9;
    }

    // ---- arcs ----

    /** Arc jitter for a rune speed: 15 % at 16 rpm and below, 8 % at 128 and above. */
    public static double arcJitter(double rpm) {
        double t = clamp01((Math.log(Math.max(1, rpm)) / Math.log(2) - 4) / 3);
        return 0.15 - 0.07 * t;
    }

    /** Two orbiting wires leave eight segments free even on a small cast. */
    static int windingSteps(double length) {
        return Math.clamp((int) Math.ceil(length * 1.5), 6, 20);
    }

    /** Steps of each of the two wires when the cast has {@code room} ribbon segments left: every leg of a ricochet leaves some for the next. 0 = no room. */
    static int windingSteps(double length, int room) {
        return room < 8 ? 0 : Math.min(windingSteps(length), Math.max(4, room / 4));
    }

    static double windingRadius(double length, double t) {
        return t <= 0 || t >= 1 ? 0 : 0.38 * Math.min(1, length * 0.3) * Math.sin(Math.PI * t);
    }

    // ---- cone ----

    /** Drag of cone particles; their start speed makes them reach their distance in {@link #CONE_TICKS}. */
    public static final double CONE_DRAG = 0.86;
    public static final int CONE_TICKS = 8;

    /** Start speed for a particle with drag {@link #CONE_DRAG} to cover {@code reach} in {@link #CONE_TICKS} ticks. */
    public static double coneSpeed(double reach) {
        double perSpeed = (1 - Math.pow(CONE_DRAG, CONE_TICKS)) / (1 - CONE_DRAG);
        return reach / perSpeed;
    }

    /** Distance covered after {@code ticks} by a particle with start speed {@code speed} and drag {@link #CONE_DRAG}. */
    public static double coneTravel(double speed, int ticks) {
        return speed * (1 - Math.pow(CONE_DRAG, ticks)) / (1 - CONE_DRAG);
    }

    /** Angle off the aim of a seeded fan particle: uniform over the cone's cross-section, within {@code half}. */
    public static double fanTheta(double half, Random rnd) {
        return half * Math.sqrt(rnd.nextDouble());
    }
}
