package com.runemagic.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** What works together in a spell, for the wand screen: rune synergies, and the reactions its own elements set off. */
public final class Synergies {

    /** Two runes working together, and the slots they stand in. */
    public record Link(String id, String name, String description, String runeA, String runeB, List<Cell> a, List<Cell> b) {
    }

    private Synergies() {
    }

    /**
     * Every synergy in the spell, then every reaction it sets off by itself on one target that all its parts hit.
     *
     * @param friendlyFire the wand's trait: without it a healing rune never meets a harmful one on the same target
     */
    public static List<Link> links(Spell.Stage spell, Reactions reactions, boolean friendlyFire) {
        Map<String, Link> out = new LinkedHashMap<>();
        runes(spell, out);
        if (friendlyFire) {
            react(spell, reactions, e -> true, out);
        } else {
            react(spell, reactions, e -> !heals(e), out);
            react(spell, reactions, e -> heals(e) || shields(e), out);
        }
        return List.copyOf(out.values());
    }

    private static boolean heals(Spell.ElementEffect e) {
        return e.stats().containsKey("heal");
    }

    private static boolean shields(Spell.ElementEffect e) {
        return e.stats().containsKey("shield");
    }

    private static void runes(Spell.Stage stage, Map<String, Link> out) {
        for (Spell.Effect e : stage.effects()) {
            for (Synergy.Active s : e.synergies()) {
                Synergy d = s.synergy();
                out.putIfAbsent(d.id() + e.cell(), new Link(d.id(), d.name(), d.description(), d.a(), d.b(), s.a(), s.b()));
            }
            for (Spell.Trigger t : e.triggers()) runes(t.stage(), out);
        }
    }

    /** An element landing {@code at} ticks after the cast. */
    private record Landing(int at, Spell.ElementEffect element) {
    }

    /** Plays the hits in the order the game deals them, then each trap's by itself: who steps in it, and when, is open. */
    private static void react(Spell.Stage spell, Reactions reactions, Predicate<Spell.ElementEffect> lands, Map<String, Link> out) {
        List<List<Landing>> plays = new ArrayList<>();
        plays.add(new ArrayList<>());
        land(spell, 0, plays.get(0), plays);
        for (List<Landing> play : plays) {
            play.sort(Comparator.comparingInt(Landing::at)); // stable: hits of one tick keep their order
            Landing mark = null;
            for (Landing hit : play) {
                Spell.ElementEffect el = hit.element();
                if (!lands.test(el)) continue;
                if (mark != null && hit.at() - mark.at() >= reactions.markTicks()) mark = null;
                Spell.ElementEffect m = mark == null ? null : mark.element();
                boolean renews = m != null && m.elementId().equals(el.elementId()) && m.polarity() == el.polarity();
                Reactions.Def d = m == null || renews ? null : reactions.lookup(m.elementId(), el.elementId());
                if (d == null) {
                    mark = hit;
                    continue;
                }
                out.putIfAbsent(d.id(), new Link(d.id(), d.name(), d.description(), m.elementId(), el.elementId(), m.cells(), el.cells()));
                mark = null;
            }
        }
    }

    /** Collects a stage's hits. An echo's are left out: it leaves no mark and sets off no reaction. */
    private static void land(Spell.Stage stage, int start, List<Landing> play, List<List<Landing>> plays) {
        int i = 0;
        for (Spell.Effect e : stage.effects()) {
            // a drone fires its shapes one after another
            int at = start + i++ * (int) Math.round(e.stat("fire_interval_ticks", 0));
            List<Landing> into = play;
            if (e.shapeId().endsWith(":trap")) {
                into = new ArrayList<>();
                plays.add(into);
            } else if (e.shapeId().endsWith(":pillar")) {
                at += (int) Math.max(1, Math.round(e.stat("telegraph_ticks", 0)));
            } else if (e.stat("zenith_height", 0) > 0) {
                at += (int) Math.max(1, Math.round(e.stat("zenith_delay_ticks", 0)));
            }
            for (Spell.ElementEffect el : e.elements()) into.add(new Landing(at, el));
            for (Spell.Trigger t : e.triggers()) {
                // the other triggers fire at another place or only sometimes: not counted on
                if (t.type().equals("on_hit")) land(t.stage(), at, into, plays);
                else if (t.type().equals("after_delay")) land(t.stage(), at + (int) Math.round(t.stat("delay_ticks", 20)), into, plays);
                else if (t.type().equals(Escapement.TYPE) && t.stat(Escapement.FROM_WAND, 0) <= 0) {
                    for (int k = 1; k <= Escapement.beats(t.stats()); k++) land(t.stage(), at + k * Escapement.ticks(t.stats()), into, plays);
                }
            }
        }
    }

    /** The runes that can work with this one, with the name of what they make. */
    public static Map<String, String> partners(String rune, RuneRegistry registry, Reactions reactions) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Synergy s : registry.synergies().values()) {
            if (s.a().equals(rune)) out.put(s.b(), s.name());
            else if (s.b().equals(rune)) out.put(s.a(), s.name());
        }
        for (String other : registry.pieces().keySet()) {
            Reactions.Def d = reactions.lookup(rune, other);
            if (d != null) out.put(other, d.name());
        }
        return out;
    }

    /** The links of {@code after} that are not in {@code before}. */
    public static List<Link> gained(List<Link> before, List<Link> after) {
        List<String> had = new ArrayList<>(before.stream().map(Link::id).toList());
        return after.stream().filter(l -> !had.remove(l.id())).toList();
    }
}
