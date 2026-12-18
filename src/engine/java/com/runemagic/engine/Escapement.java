package com.runemagic.engine;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The clock trigger: its stage casts several times, each beat at a share of its strength. Clockwise it beats where the
 * effect before it landed; counter-clockwise it beats from the wand, along the caster's aim of that moment. Set right on
 * the core (where a cog always turns counter-clockwise) it needs no Shape before it: the core's own effects repeat.
 */
public final class Escapement {

    public static final String TYPE = "escapement";
    /** Stats of the trigger, or of a core effect that repeats. */
    public static final String BEATS = "beats", TICKS = "beat_ticks", FROM_WAND = "from_wand";
    private static final String TOTAL = "beat_total";
    /** The last beat is this much stronger than the others. */
    public static final double FINALE = 1.5;
    public static final int MIN_BEATS = 2, MAX_BEATS = 10, MIN_TICKS = 4, MAX_TICKS = 40;
    /** What a beat gives only its share of. Wells, shields and blinks are not shared out: a cast gives them once. */
    private static final Set<String> SHARED = Set.of("damage", "heal", "drain", "impact", "knockback", "pull");

    private Escapement() {
    }

    static boolean is(PieceDef d) {
        return d.is(PieceDef.Family.TRIGGER) && TYPE.equals(d.trigger());
    }

    /** How many times this casts; 1 for anything without an Escapement. */
    public static int beats(Map<String, Double> stats) {
        Double n = stats.get(BEATS);
        return n == null ? 1 : (int) Math.max(MIN_BEATS, Math.min(MAX_BEATS, Math.round(n)));
    }

    public static int ticks(Map<String, Double> stats) {
        return (int) Math.max(MIN_TICKS, Math.min(MAX_TICKS, Math.round(stats.getOrDefault(TICKS, 12.0))));
    }

    /** Strength of one beat, so that all of them with the finale add up to {@code beat_total}. Duration adds beats, not share. */
    static double share(Map<String, Double> stats) {
        return Math.min(1, stats.getOrDefault(TOTAL, 1.0) / (beats(stats) - 1 + FINALE));
    }

    static void share(Map<String, Double> stats, double share) {
        if (share != 1) stats.replaceAll((k, v) -> SHARED.contains(k) ? v * share : v);
    }

    /** The clock as the game runs it: whole beats and ticks. */
    static void settle(Map<String, Double> stats) {
        if (!stats.containsKey(BEATS)) return;
        int n = beats(stats), t = ticks(stats);
        stats.put(BEATS, (double) n);
        stats.put(TICKS, (double) t);
        stats.remove(TOTAL);
    }

    /** The clock alone, for the effects of a core stage that repeats. */
    static Map<String, Double> clock(Map<String, Double> stats) {
        Map<String, Double> out = new HashMap<>();
        out.put(BEATS, (double) beats(stats));
        out.put(TICKS, (double) ticks(stats));
        return out;
    }

    /** Ticks this stage keeps the wand busy after the cast: its longest burst from the wand. */
    static int burst(Spell.Stage stage) {
        int most = 0;
        for (Spell.Effect e : stage.effects()) {
            most = Math.max(most, (beats(e.stats()) - 1) * ticks(e.stats()));
            for (Spell.Trigger t : e.triggers()) {
                if (t.type().equals(TYPE) && t.stat(FROM_WAND, 0) > 0) most = Math.max(most, beats(t.stats()) * ticks(t.stats()));
                int later = burst(t.stage());
                if (later > 0 && t.type().equals("after_delay")) later += (int) Math.round(t.stat("delay_ticks", 20));
                most = Math.max(most, later);
            }
        }
        return most;
    }
}
