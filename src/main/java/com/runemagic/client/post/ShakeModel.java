package com.runemagic.client.post;

/**
 * Camera shake as trauma (docs/VFX-PASS2.md section 8): events add to one value that decays on its own, and the view
 * moves by its square times smooth noise, so it trembles and settles instead of jittering and is the same at any frame
 * rate. No Minecraft types, so it is unit-tested. Time is in ticks; angles in degrees at 100 % strength.
 */
public final class ShakeModel {

    public static final double MAX_TURN = 2.5, MAX_ROLL = 3;
    /** The charge may never spoil the aim: 0.2 degrees is 7 cm at 20 blocks. */
    public static final double MAX_TREMBLE = 0.2;
    private static final int TICKS = 20;
    /** From this trauma on an event is a massive spell's: it settles more slowly. */
    private static final double HEAVY = 0.45;
    /** The most a blast narrows the view, as a share of the field of view. */
    public static final double MAX_PUNCH = 0.16;
    private static final int PUNCH_TICKS = 9;
    private static final int KICK_TICKS = 6;

    private double trauma, tremble, previousTremble, decay = 1.5;
    private int trembleLeft;
    private double previousTrauma;
    private double kick;
    private double kickAt = Double.NEGATIVE_INFINITY;
    private double punch, punchAt = Double.NEGATIVE_INFINITY;
    private double swayFrom, swayTicks;
    private boolean handheld;
    private long now;

    public void tick() {
        now++;
        previousTrauma = trauma;
        previousTremble = tremble;
        trauma = Math.max(0, trauma - decay / TICKS);
        // a charge refreshes its tremble every tick; when it stops, the hand steadies
        if (trembleLeft > 0) trembleLeft--;
        else tremble = Math.max(0, tremble - 0.08);
    }

    /** The charge's fine tremble, a trauma floor; call it every tick it lasts. */
    public void tremble(double level) {
        tremble = Math.max(0, Math.min(0.35, level));
        trembleLeft = 2;
    }

    /** The release: the view jumps up by {@code degrees} and springs back, with some trauma after it. */
    public void kick(double degrees) {
        if (degrees <= 0) return;
        double left = Math.max(0, pitchKick(now));
        kick = Math.min(MAX_TURN, Math.max(left, degrees));
        kickAt = now;
        add(degrees / 5);
    }

    /** A blast: the view jumps in by {@code share} of its field of view. A weaker one never cuts a stronger one short. */
    public void punchIn(double share) {
        // what is left of the running one: on its first tick it has not yet moved the view
        double t = (now - punchAt) / PUNCH_TICKS;
        if (share <= (t < 1 ? punch * Math.pow(1 - t, 1.5) : 0)) return;
        punch = Math.min(MAX_PUNCH, share);
        punchAt = now;
    }

    /** How much narrower the view is now, as a share: in at once, then back past its place and to rest. */
    public double punch(double partial) {
        double t = (now + partial - punchAt) / PUNCH_TICKS;
        if (t < 0 || t >= 1) return 0;
        return punch * Math.min(1, t * 6) * Math.pow(1 - t, 1.5) * Math.cos(t * Math.PI * 1.3);
    }

    /** A hit: {@code amount} of trauma, already reduced by distance. */
    public void rumble(double amount) {
        add(amount);
    }

    private void add(double amount) {
        if (amount <= 0) return;
        decay = amount >= HEAVY || trauma > HEAVY ? 0.8 : 1.5;
        trauma = Math.min(1, trauma + amount);
    }

    /** A slow drift after a big spell, fading out over {@code ticks}. */
    public void sway(int ticks) {
        swayFrom = now;
        swayTicks = ticks;
    }

    /** The cinematic camera's constant, faint hand noise. */
    public void handheld(boolean on) {
        handheld = on;
    }

    public double trauma() {
        return trauma;
    }

    public void clear() {
        trauma = previousTrauma = tremble = previousTremble = 0;
        kickAt = punchAt = Double.NEGATIVE_INFINITY;
        swayTicks = 0;
        handheld = false;
    }

    /** How much of a hit {@code distance} blocks away is felt: all of it at the hit, nothing from {@code radius} on. */
    public static double falloff(double distance, double radius) {
        if (radius <= 0 || distance >= radius) return 0;
        double k = 1 - distance / radius;
        return k * k;
    }

    private double pitchKick(double time) {
        double t = (time - kickAt) / KICK_TICKS;
        if (t < 0 || t >= 1) return 0;
        // up within a tick and a half, then back with a small overshoot
        double rise = Math.min(1, t * 4);
        return kick * 1.5 * rise * Math.pow(1 - t, 1.5) * Math.cos(t * Math.PI * 0.95);
    }

    /** {yaw, pitch, roll} in degrees at {@code partial} of the way to the next tick. */
    public double[] offset(double partial) {
        double time = now + partial, seconds = time / TICKS;
        double shake = previousTrauma + (trauma - previousTrauma) * partial;
        // an event since the last tick shows at once; only the decay is smoothed
        if (trauma > previousTrauma) shake = trauma;
        shake *= shake;
        double yaw = MAX_TURN * shake * noise(1, seconds * 6), pitch = MAX_TURN * shake * noise(2, seconds * 6);
        double roll = MAX_ROLL * shake * noise(3, seconds * 6);
        double fine = previousTremble + (tremble - previousTremble) * partial;
        double fineAmp = Math.min(MAX_TREMBLE, MAX_TURN * fine * fine);
        yaw += fineAmp * noise(4, seconds * 12);
        pitch += fineAmp * noise(5, seconds * 12);
        pitch -= pitchKick(time);
        if (handheld) {
            yaw += 0.45 * noise(6, seconds * 1.3);
            pitch += 0.35 * noise(7, seconds * 1.3);
            roll += 0.5 * noise(8, seconds * 0.9);
        }
        double s = (time - swayFrom) / Math.max(1, swayTicks);
        if (swayTicks > 0 && s >= 0 && s < 1) {
            double k = 0.3 * (1 - s) * Math.min(1, s * 8);
            roll += k * Math.sin(2 * Math.PI * 0.4 * seconds);
            pitch += k * 0.6 * Math.sin(2 * Math.PI * 0.4 * seconds + 1.1);
        }
        return new double[]{clamp(yaw, MAX_TURN), clamp(pitch, MAX_TURN), clamp(roll, MAX_ROLL)};
    }

    private static double clamp(double v, double max) {
        return Math.max(-max, Math.min(max, v));
    }

    /** One-dimensional Perlin noise, -1 to 1, smooth everywhere. */
    static double noise(int seed, double x) {
        long i = (long) Math.floor(x);
        double f = x - i, w = f * f * f * (f * (f * 6 - 15) + 10);
        double a = slope(seed, i) * f, b = slope(seed, i + 1) * (f - 1);
        return Math.max(-1, Math.min(1, (a + (b - a) * w) * 2));
    }

    private static double slope(int seed, long i) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (seed * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFF) / (double) 0xFFFFF * 2 - 1;
    }
}
