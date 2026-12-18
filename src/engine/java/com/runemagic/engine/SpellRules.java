package com.runemagic.engine;

import java.util.Map;

/**
 * Global tuning, loaded from {@code data/<ns>/spell_rules/default.json}.
 *
 * @param referenceRpm     RPM at which stat curves give their base value
 * @param minRpm           slower pieces fail ("under-speed")
 * @param maxRpm           faster pieces fail ("over-speed"); Create's own limit is 256
 * @param strengthExponent n identical runes give strength x n^this (0.75)
 * @param costExponent     n identical runes cost x n^this (1.3)
 * @param polishedStressMult a polished rune's stress is multiplied by this (0.8)
 * @param stressPerMana    a cast drains ceil(stress / this) units of the wand's mana reserve (4)
 * @param manaLabel        what the reserve is called in messages (the data sets "honey")
 * @param manaUnit         unit shown after reserve amounts (the data sets "mB"); may be empty
 * @param statLimits       upper limits on final stats
 * @param minModifierFactor floor of a modifier's factor {@code 1 + f * n^0.75}
 * @param castTime         how long a cast charges before it is ready
 * @param massiveFraction  a spell using at least this share of its wand's stress capacity is massive (0.75)
 * @param overchargeFraction a wand loaded to at least this share of its stress capacity is overcharged (0.95)
 * @param overcharge       what an overcharged spell gains: stat -> fraction (the data sets it; none by default)
 * @param overchargeCastTime factor on the charge time of an overcharged spell, at least 1
 * @param overchargeCooldown factor on the wait after an overcharged cast, at least 1
 * @param growthFrom       stress up to which a spell deals its runes' plain damage (32)
 * @param growthExponent   past it, damage is multiplied by (stress / growthFrom) ^ this; 0 = never grows
 */
public record SpellRules(double referenceRpm, double minRpm, double maxRpm, double strengthExponent,
                         double costExponent, double stressPerMana, String manaLabel, String manaUnit,
                         Map<String, Double> statLimits, double minModifierFactor, CastTimeCurve castTime,
                         double polishedStressMult, double massiveFraction, double overchargeFraction,
                         Map<String, Double> overcharge, double overchargeCastTime, double overchargeCooldown,
                         double growthFrom, double growthExponent) {

    /** Upper limits on final stats, unless the data sets its own. */
    public static final Map<String, Double> DEFAULT_LIMITS = Map.ofEntries(Map.entry("slow", 0.9),
            Map.entry("heal_reduction", 0.9), Map.entry("root_seconds", 4.0), Map.entry("silence_seconds", 3.0),
            Map.entry("armour_reduction", 10.0), Map.entry("blink", 8.0), Map.entry("echo_strength", 1.0),
            Map.entry("uplift", 3.0), Map.entry("slam", 2.5),
            Map.entry("zenith_height", 16.0),
            Map.entry("well_radius", 10.0), Map.entry("well_seconds", 6.0), Map.entry("well_pull", 1.0),
            Map.entry("bounces", 6.0));

    public static final SpellRules DEFAULT = new SpellRules(32, 1, 256, 0.75, 1.3, 4, "mana", "");

    public SpellRules {
        if (referenceRpm <= 0 || minRpm <= 0 || maxRpm < minRpm || stressPerMana <= 0)
            throw new IllegalArgumentException("invalid spell rules");
        if (castTime == null) castTime = CastTimeCurve.DEFAULT;
        if (!(massiveFraction > 0)) throw new IllegalArgumentException("massive fraction must be positive");
        if (!(overchargeFraction > 0)) throw new IllegalArgumentException("overcharge fraction must be positive");
        if (!(overchargeCastTime >= 1 && overchargeCooldown >= 1))
            throw new IllegalArgumentException("overcharge must not make casting quicker");
        if (!(growthFrom > 0 && growthExponent >= 0)) throw new IllegalArgumentException("damage growth must not shrink damage");
        overcharge = Map.copyOf(overcharge);
        if (manaLabel == null || manaLabel.isBlank()) throw new IllegalArgumentException("mana label must not be blank");
        manaUnit = manaUnit == null ? "" : manaUnit.strip();
        if (!(polishedStressMult > 0 && polishedStressMult <= 1))
            throw new IllegalArgumentException("polished stress multiplier must be in (0, 1]");
        statLimits = Map.copyOf(statLimits == null ? DEFAULT_LIMITS : statLimits);
    }

    public SpellRules(double referenceRpm, double minRpm, double maxRpm, double strengthExponent, double costExponent,
                      double stressPerMana, String manaLabel, String manaUnit) {
        this(referenceRpm, minRpm, maxRpm, strengthExponent, costExponent, stressPerMana, manaLabel, manaUnit,
                DEFAULT_LIMITS, 0.1, CastTimeCurve.DEFAULT, 0.8, 0.75, 0.95, Map.of(), 1, 1, 64, 0);
    }

    public SpellRules withOvercharge(Map<String, Double> gains) {
        return new SpellRules(referenceRpm, minRpm, maxRpm, strengthExponent, costExponent, stressPerMana, manaLabel, manaUnit,
                statLimits, minModifierFactor, castTime, polishedStressMult, massiveFraction, overchargeFraction, gains,
                overchargeCastTime, overchargeCooldown, growthFrom, growthExponent);
    }

    /** Whether a spell of the given stress overcharges a wand of the given capacity. */
    public boolean isOvercharged(int stress, int capacity) {
        return !overcharge.isEmpty() && stress <= capacity && stress >= overchargeFraction * capacity;
    }

    /** The stats that grow with the size of the spell: everything that hurts. */
    public static final java.util.Set<String> GROWING = java.util.Set.of("damage", "drain", "impact", "crush");

    /**
     * Factor on all damage of a spell of this stress, so that a bigger spell hits harder than a small one. The stress is
     * counted as if no rune were polished: polishing makes a spell lighter, never weaker.
     */
    public double growth(double plainStress) {
        return Math.pow(Math.max(1, plainStress / growthFrom), growthExponent);
    }

    /** Whether a spell of the given stress counts as massive on a wand of the given capacity. */
    public boolean isMassive(int stress, int capacity) {
        return stress >= massiveFraction * capacity;
    }

    /**
     * Whether a cast plays a cinematic: a massive cast on a brass-class wand, or a spell whose template or card asks
     * for one. Small and medium casts, and any cast on an andesite-class wand, never move the camera.
     */
    public boolean wantsCinematic(int stress, int capacity, boolean brassClass, boolean flagged) {
        return flagged || brassClass && isMassive(stress, capacity);
    }

    /** Strength multiplier of n identical runes: n^0.75 (x1, x1.68, x2.28...). */
    public double stackStrength(int n) {
        return Math.pow(n, strengthExponent);
    }

    /** Total cost multiplier of n identical runes: n^1.3. */
    public double stackCost(int n) {
        return Math.pow(n, costExponent);
    }

    /** A modifier's factor for fraction {@code f} at strength {@code s}, never below the floor. */
    public double modifierFactor(double f, double s) {
        return Math.max(minModifierFactor, 1 + f * s);
    }

    /** The value after the limit for that stat, if any. */
    public double limit(String stat, double value) {
        Double l = statLimits.get(stat);
        return l == null ? value : Math.min(l, value);
    }

    /** Mana a cast of the given stress drains: ceil(stress / stressPerMana). */
    public int manaCost(int stress) {
        if (stress <= 0) return 0;
        return (int) Math.ceil(stress / stressPerMana);
    }

    /** Null if the reserve covers the cost, else the failure shown to the player, e.g. "honey 40/64 mB" (have/need). */
    public SpellError checkMana(int have, int stress) {
        int need = manaCost(stress);
        if (have >= need) return null;
        return new SpellError(SpellError.Code.MANA_SHORT, null, manaLabel + " " + have + "/" + need
                + (manaUnit.isEmpty() ? "" : " " + manaUnit));
    }
}
