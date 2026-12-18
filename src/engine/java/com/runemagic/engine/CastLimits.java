package com.runemagic.engine;

/**
 * Damage safeguards. Damage of one cast is summed per target; the wand's cap applies first, then, when a player hits
 * a player, the PvP multiplier and the PvP cap.
 *
 * @param pvpMultiplier applied when caster and target are both players (0.6)
 * @param pvpCap        most damage one cast deals to one player (12 HP)
 */
public record CastLimits(double pvpMultiplier, double pvpCap) {

    public CastLimits {
        if (pvpCap < 0 || pvpMultiplier < 0) throw new IllegalArgumentException("limits must be >= 0");
    }

    /** What a target takes in total for {@code summed} raw damage from one cast. */
    public double finalDamage(double summed, boolean playerVsPlayer, double wandCap) {
        double d = Math.min(Math.max(0, summed), wandCap);
        return playerVsPlayer ? Math.min(d * pvpMultiplier, pvpCap) : d;
    }

    /**
     * Whether non-damage effects (burn, slow, root, knockback) may reach a player target. {@code canHarm} is the
     * server's own verdict (PvP setting, teams, creative); a multiplier of 0 also turns them off.
     */
    public boolean pvpEffectsAllowed(boolean canHarm) {
        return canHarm && pvpMultiplier > 0;
    }

    /** Durations of harmful effects (burn seconds) scale with the PvP multiplier, capped at the PvE value. */
    public double pvpDuration(double seconds, boolean playerVsPlayer) {
        return playerVsPlayer ? Math.max(0, seconds) * Math.min(1, pvpMultiplier) : Math.max(0, seconds);
    }

    /** Slowness level (0 = I) against players is capped at II. */
    public static int slowAmplifier(int amplifier, boolean playerTarget) {
        return playerTarget ? Math.min(amplifier, 1) : amplifier;
    }
}
