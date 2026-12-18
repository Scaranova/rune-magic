package com.runemagic.engine;

/**
 * Speed-to-stat curve: {@code base * (rpm / referenceRpm) ^ exponent}.
 * A negative exponent rewards low speed (damage, duration, area), a positive one high speed (range, projectile speed).
 */
public record StatCurve(double base, double exponent) {

    public static StatCurve constant(double value) {
        return new StatCurve(value, 0);
    }

    public double at(double rpm, double referenceRpm) {
        return exponent == 0 ? base : base * Math.pow(rpm / referenceRpm, exponent);
    }
}
