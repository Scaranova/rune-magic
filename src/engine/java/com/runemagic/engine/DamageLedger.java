package com.runemagic.engine;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Damage of one cast, which may span many ticks (delays, echoes, traps). The cap holds on the running total per
 * target: each batch deals only what the total allows beyond what was already dealt. Also keeps the hit-once rule
 * (one effect hits a target at most once per cast) and the limit of damaging reactions per target.
 */
public final class DamageLedger {

    private final CastLimits limits;
    private final double wandCap;
    private final int reactionLimit;
    private final Map<UUID, Double> raw = new HashMap<>();
    private final Map<UUID, Double> dealt = new HashMap<>();
    private final Map<UUID, Double> burned = new HashMap<>();
    private final Map<UUID, Integer> reactions = new HashMap<>();
    private final Set<String> hits = new HashSet<>();
    /** The first volley's ledger: it keeps the totals of players for every volley of the cast. */
    private final DamageLedger first;
    private final Set<UUID> players = new HashSet<>();

    public DamageLedger(CastLimits limits, double wandCap, int reactionLimit) {
        this(limits, wandCap, reactionLimit, null);
    }

    private DamageLedger(CastLimits limits, double wandCap, int reactionLimit, DamageLedger first) {
        this.limits = limits;
        this.wandCap = wandCap;
        this.reactionLimit = reactionLimit;
        this.first = first == null ? this : first;
    }

    /** Ledger of a further volley paid like a cast: fresh for creatures, while players stay under the first one's cap. */
    public DamageLedger nextVolley() {
        return new DamageLedger(limits, wandCap, reactionLimit, first);
    }

    private DamageLedger of(UUID target) {
        return first.players.contains(target) ? first : this;
    }

    /** True the first time this effect reaches this target in the cast; false after. */
    public boolean firstHit(String effectKey, UUID target) {
        return hits.add(effectKey + "|" + target);
    }

    /** Whether this effect already reached this target in the cast (does not count it). */
    public boolean hitBefore(String effectKey, UUID target) {
        return hits.contains(effectKey + "|" + target);
    }

    /** True if one more damaging reaction may hurt this target in this cast (and counts it). */
    public boolean reactionDamage(UUID target) {
        int n = reactions.getOrDefault(target, 0);
        if (n >= reactionLimit) return false;
        reactions.put(target, n + 1);
        return true;
    }

    /** Adds raw damage for a target and returns what to deal now (never negative). */
    public double add(UUID target, double amount, boolean pvp) {
        if (pvp) first.players.add(target);
        if (of(target) != this) return first.add(target, amount, pvp);
        double total = raw.merge(target, Math.max(0, amount), Double::sum);
        double allowed = Math.min(limits.finalDamage(total, pvp, wandCap),
                cap(pvp) - burned.getOrDefault(target, 0.0));
        double done = dealt.getOrDefault(target, 0.0);
        double now = Math.max(0, allowed - done);
        dealt.put(target, done + now);
        return now;
    }

    /**
     * Reserves up to {@code hp} of burn damage (1 HP per burn second) under the target's cap and returns how much the
     * burn may deal. Burn is in final HP: against players its duration was already shortened, so the PvP multiplier
     * is not applied again. What is reserved is no longer available to later direct damage of the cast.
     */
    public int reserveBurn(UUID target, int hp, boolean pvp) {
        if (pvp) first.players.add(target);
        if (of(target) != this) return first.reserveBurn(target, hp, pvp);
        double room = cap(pvp) - dealt(target) - burned.getOrDefault(target, 0.0);
        int granted = (int) Math.min(Math.max(0, hp), Math.max(0, Math.floor(room + 1e-6)));
        if (granted > 0) burned.merge(target, (double) granted, Double::sum);
        return granted;
    }

    /** The most one target can take from the cast. */
    private double cap(boolean pvp) {
        return limits.finalDamage(Double.MAX_VALUE, pvp, wandCap);
    }

    /** Damage dealt so far to a target. */
    public double dealt(UUID target) {
        return of(target).dealt.getOrDefault(target, 0.0);
    }

    /** The batch was refused by the game (invulnerable): forget it so a later batch may still land. */
    public void refused(UUID target, double rawAmount, double dealtAmount) {
        of(target).dealt.merge(target, -dealtAmount, Double::sum);
        of(target).raw.merge(target, -Math.max(0, rawAmount), Double::sum);
    }
}
