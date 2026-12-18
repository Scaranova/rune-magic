package com.runemagic.vfx;

import com.runemagic.engine.Cell;
import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Direction;
import com.runemagic.engine.Escapement;
import com.runemagic.engine.Spell;
import com.runemagic.engine.SpellRules;
import com.runemagic.engine.WandSpec;
import com.runemagic.DeployerCasting;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Server half of the spell visuals (docs/VFX.md section 2). The caster code reports what really happened through a
 * small recorder API, and this class sends it to every player near the cast: one {@link FxBundle} per player and tick,
 * holding the cast's glyph event and the effects it resolved. Fire and forget: the cast never waits on visuals.
 * Every cast is recorded, so its later parts (a trap someone walks into) can still be shown; range is checked when
 * sending, at the cast or at each impact, and each player gets at most {@link #MAX_PER_TICK} events a tick.
 *
 * <p>Around a cast (server thread only):
 * <pre>
 *   CastFxServer.begin(caster, wand, result, rules);                // before running the spell
 *   try {
 *     ... CastFxServer.effect(depth, effect, origin, dir, end, hits); // once per resolved effect
 *     ... CastFxServer.applied(target, "root_ticks", ticks);         // values really applied to its hits
 *     ... CastFxServer.link(elementId, cw, from, to);                // extra hops (a Storm chain)
 *     ... CastFxServer.reaction(id, stats, parents, at, hits);       // a reaction, drawn instead of its elements
 *   } finally {
 *     CastFxServer.end();                                            // sends everything recorded
 *   }
 * </pre>
 * Work that runs on later ticks (traps, shells, echoes, AfterDelay) keeps {@link #ref()} and runs between
 * {@link #resume(Ref)} and {@link #end()}: the same calls then send impacts only, near where they happen.
 * A reaction is nested: {@link #reaction} opens it, {@link #reactionDone()} closes it and reopens the effect that set
 * it off, so the effect's later victims keep their applied values. Traps are not drawn from here but kept in sync
 * as state by {@link TrapFxServer}, which shows them only to the players allowed to see them.
 */
public final class CastFxServer {

    /** Below this share of capacity a cast is small (VFX.md section 3); massive comes from the rules. */
    static final double MEDIUM_FRACTION = 0.40;
    /** Players within this distance of the cast receive its visuals (beyond 96 blocks clients draw nothing). */
    static final double RANGE = 96, MASSIVE_RANGE = 128;
    /** Most cast and effect events one player receives per tick; the rest are dropped (visuals only). */
    static final int MAX_PER_TICK = 64;

    private static int counter;
    private static Recording current;
    private static long capTick = Long.MIN_VALUE;
    private static final Map<UUID, Integer> sentThisTick = new HashMap<>();
    /** Tests only: when set, payloads go here instead of over the network. */
    public static BiConsumer<ServerPlayer, CustomPacketPayload> sink;
    /** The players of a level who may receive visuals; tests put their own here. */
    public static Function<ServerLevel, List<ServerPlayer>> players = ServerLevel::players;

    /** Identifies a cast for effects resolved later (traps, shells, AfterDelay). */
    public static final class Ref {
        final ServerLevel level;
        final Entity casterEntity;
        final int caster, seed, scale;
        final Map<Cell, Float> rpm;
        final float force;
        int hops;

        Ref(ServerLevel level, Entity caster, int seed, int scale, Map<Cell, Float> rpm, float force) {
            this.level = level;
            this.casterEntity = caster;
            this.caster = caster.getId();
            this.seed = seed;
            this.scale = scale;
            this.rpm = rpm;
            this.force = force;
        }
    }

    private static final class Recording {
        final Ref ref;
        /** Null when resumed for work on a later tick: only impacts are sent. */
        final CastFx cast;
        final List<FxImpact> impacts = new ArrayList<>();
        /** The effect being recorded: applied values and links attach to it until the next one opens. */
        FxImpact open;
        Map<Integer, Map<String, Double>> applied = new LinkedHashMap<>();
        List<FxImpact.Link> links = new ArrayList<>();
        /** Entities changed without being a hit of an impact (a Storm chain jump): they get the visuals wherever they are. */
        final Set<Integer> affected = new HashSet<>();
        /** The beat of an Escapement being recorded, 0 for none. */
        int beat, beats;
        /** Effects interrupted by a reaction: {open, applied, links}. */
        final java.util.ArrayDeque<Object[]> outer = new java.util.ArrayDeque<>();

        Recording(Ref ref, CastFx cast) {
            this.ref = ref;
            this.cast = cast;
        }
    }

    private CastFxServer() {
    }

    // ---- recorder ----

    /** Starts recording a cast; always pair with {@link #end()}. Who is near is checked only when sending. */
    public static void begin(Entity caster, WandSpec wand, CompileResult result, SpellRules rules) {
        begin(caster, wand, result, rules, false);
    }

    /**
     * @param spectacle the cast gets the spectacle tier above massive: the casts that get a cinematic
     */
    public static void begin(Entity caster, WandSpec wand, CompileResult result, SpellRules rules, boolean spectacle) {
        if (!(caster.level() instanceof ServerLevel level)) return;
        int scale = spectacle ? CastFx.MASSIVE : scale(rules, result.stress(), result.capacity());
        // always recorded: a trap laid alone must still show its blast to whoever comes later
        int seed = Objects.hash(caster.getUUID(), level.getGameTime(), counter++);
        List<CastFx.Cell> cells = new ArrayList<>();
        Map<Cell, Float> rpm = new LinkedHashMap<>();
        result.rotations().forEach((cell, r) -> {
            cells.add(new CastFx.Cell(r.pieceId(), cell.row(), cell.col(), (float) r.rpm(), r.direction() == Direction.CW));
            rpm.put(cell, (float) r.rpm());
        });
        CastFx cast = new CastFx(caster.getId(), caster.getEyePosition(), caster.getLookAngle(), seed, scale,
                wand.material(), (float) wand.rpm(), cells, spectacle);
        current = new Recording(new Ref(level, caster, seed, scale, rpm, cast.force()), cast);
    }

    /**
     * Resumes recording for work of an earlier cast that runs now (a trap tick, a shell landing, an echo). Returns
     * whether it opened a recording; only then call {@link #end()}. Inside a recording, or without a ref, it does nothing.
     */
    public static boolean resume(Ref ref) {
        if (ref == null || current != null) return false;
        current = new Recording(ref, null);
        return true;
    }

    /** Marks what is recorded from here as one beat of an Escapement. */
    public static void beat(int beat, int beats) {
        if (current == null) return;
        current.beat = beat;
        current.beats = beats;
    }

    /** The scale of the cast being recorded, 0 when none. */
    public static int currentScale() {
        return current == null ? 0 : current.ref.scale;
    }

    /** What the Power runes of the cast being recorded give ({@link BlastForce}), 0 when none. */
    public static float currentForce() {
        return current == null ? 0 : current.ref.force;
    }

    public static Ref ref() {
        return current == null ? null : current.ref;
    }

    /**
     * Records a resolved effect: where it started, where it stopped and whom it hit, in hit order.
     *
     * @param depth 0 for the core stage, n for a stage triggered n deep
     * @param end   a Point's stop, a Line's end, a trap's place, a Sphere's centre
     */
    public static void effect(int depth, Spell.Effect effect, Vec3 origin, Vec3 dir, Vec3 end, List<? extends Entity> hits) {
        effect(depth, effect, effect.shapeId(), origin, dir, end, hits);
    }

    /** As {@link #effect(int, Spell.Effect, Vec3, Vec3, Vec3, List)}, drawn as another shape (a trap going off is a sphere). */
    public static void effect(int depth, Spell.Effect effect, String shapeId, Vec3 origin, Vec3 dir, Vec3 end,
                              List<? extends Entity> hits) {
        Recording r = current;
        if (r == null) return;
        close(r);
        FxEffect d = describe(r.ref, effect);
        r.open = impact(r.ref, depth, new FxEffect(shapeId, d.rpm(), d.stats(), d.elements()), origin, dir, end, hits, "");
    }

    /** An Escapement starts beating at {@code at}: its clock wheel, in the colours of the effect that set it off. */
    public static void clock(Spell.Effect effect, int depth, Vec3 at, int beats, int ticks) {
        Recording r = current;
        if (r == null) return;
        r.impacts.add(impact(r.ref, depth, new FxEffect(FxEffect.CLOCK_SHAPE, (float) effect.rpm(),
                Map.of(FxEffect.CLOCK_STAT, (double) beats, FxEffect.CLOCK_TICKS_STAT, (double) ticks), describe(r.ref, effect).elements()),
                at, Vec3.ZERO, at, List.of(), ""));
    }

    /** A value really applied to a victim of the current effect ({@code root_ticks}, {@code burn_ticks}, {@code shield}...). */
    public static void applied(Entity target, String key, double value) {
        if (current == null || value <= 0) return;
        affected(target);
        current.applied.computeIfAbsent(target.getId(), k -> new LinkedHashMap<>()).merge(key, value, Math::max);
    }

    /** Someone the current cast changes who is not one of an effect's hits: they get its visuals at any distance. */
    public static void affected(Entity target) {
        if (current != null) current.affected.add(target.getId());
    }

    /** An extra hop of the current effect, e.g. a Storm chain jump, drawn as a link. */
    public static void link(String elementId, boolean cw, Vec3 from, Vec3 to) {
        if (current != null) current.links.add(new FxImpact.Link(elementId, cw, from, to));
    }

    /**
     * A reaction fired: drawn instead of its two elements' layers, on {@code hits}.
     *
     * @param stats the reaction's resolved stats (radius, duration_seconds...)
     */
    public static void reaction(String id, Map<String, Double> stats, List<Spell.ElementEffect> parents, Vec3 at,
                                List<? extends Entity> hits) {
        Recording r = current;
        if (r == null) return;
        r.outer.push(new Object[]{r.open, r.applied, r.links});
        r.open = null;
        r.applied = new LinkedHashMap<>();
        r.links = new ArrayList<>();
        List<FxEffect.Element> els = new ArrayList<>();
        for (Spell.ElementEffect el : parents) els.add(element(r.ref, el));
        r.open = impact(r.ref, 0, new FxEffect("runemagic:reaction", 0, stats, els), at, Vec3.ZERO, at, hits, id);
    }

    /** Closes the reaction opened last and reopens the effect it interrupted; pair with {@link #reaction}. */
    @SuppressWarnings("unchecked")
    public static void reactionDone() {
        Recording r = current;
        if (r == null || r.outer.isEmpty()) return;
        close(r);
        Object[] o = r.outer.pop();
        r.open = (FxImpact) o[0];
        r.applied = (Map<Integer, Map<String, Double>>) o[1];
        r.links = (List<FxImpact.Link>) o[2];
    }

    /**
     * Sends the recorded cast and its effects: to every player the cast affected (hit, launched, healed), however far,
     * and to the players near the cast or near where an effect landed.
     */
    public static void end() {
        Recording r = current;
        current = null;
        if (r == null) return;
        while (!r.outer.isEmpty()) reactionDone(r);
        close(r);
        double range = range(r.ref.scale);
        for (ServerPlayer p : players.apply(r.ref.level)) {
            if (p.level() != r.ref.level || p instanceof FakePlayer) continue;
            boolean touched = r.affected.contains(p.getId()) || r.impacts.stream().anyMatch(i -> hits(i, p));
            List<FxImpact> list = r.impacts;
            if (r.cast != null) {
                if (!touched && !within(p, r.cast.origin(), range) && r.impacts.stream().noneMatch(i -> within(p, i.end(), range))) {
                    continue;
                }
            } else {
                // resumed: only the effects that touch this player or happen near it
                list = r.impacts.stream().filter(i -> r.affected.contains(p.getId()) || hits(i, p) || within(p, i.end(), range))
                        .toList();
                if (list.isEmpty()) continue;
            }
            deliver(p, shake(r.ref.casterEntity, p), r.cast, list);
        }
    }

    private static boolean hits(FxImpact i, ServerPlayer p) {
        for (FxImpact.Hit h : i.hits()) if (h.entity() == p.getId()) return true;
        return false;
    }

    private static boolean within(ServerPlayer p, Vec3 at, double range) {
        return p.distanceToSqr(at) <= range * range;
    }

    private static void reactionDone(Recording r) {
        Recording saved = current;
        current = r;
        reactionDone();
        current = saved;
    }

    private static double range(int scale) {
        return scale == CastFx.MASSIVE ? MASSIVE_RANGE : RANGE;
    }

    /** Real players of {@code level} within {@code range} of {@code at}. */
    static List<ServerPlayer> near(ServerLevel level, Vec3 at, double range) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : players.apply(level)) {
            if (p.level() == level && !(p instanceof FakePlayer) && p.distanceToSqr(at) <= range * range) out.add(p);
        }
        return out;
    }

    /**
     * Whether {@code viewer} is on the caster's side: the caster, a teammate, a player it cannot harm (PvP off, team
     * rules), or anyone when the caster is not a player or is a Deployer that spares players.
     */
    public static boolean friendly(Entity caster, ServerPlayer viewer) {
        if (viewer == caster || !(caster instanceof Player cp)) return true;
        if (caster instanceof FakePlayer fake && DeployerCasting.sparesPlayers(fake)) return true;
        if (cp.isAlliedTo(viewer)) return true;
        return !viewer.server.isPvpAllowed() || !cp.canHarmPlayer(viewer);
    }

    /**
     * The shake flag of a bundle: true for the caster's side and everyone near a Deployer's cast, false for players the
     * caster could harm (their client keeps the screen filters short).
     */
    static boolean shake(Entity caster, ServerPlayer viewer) {
        return caster instanceof FakePlayer || friendly(caster, viewer);
    }

    /** How many more events {@code p} may receive this tick. */
    private static int room(ServerPlayer p) {
        long now = p.serverLevel().getServer().getTickCount();
        if (now != capTick) {
            capTick = now;
            sentThisTick.clear();
        }
        return MAX_PER_TICK - sentThisTick.getOrDefault(p.getUUID(), 0);
    }

    /**
     * Takes {@code units} of {@code p}'s events for this tick, all or none: whether there was room. For payloads other
     * than bundles that cost the client as much (a barrage draws a tell per shell).
     */
    static boolean take(ServerPlayer p, int units) {
        if (room(p) < units) return false;
        sentThisTick.merge(p.getUUID(), units, Integer::sum);
        return true;
    }

    /** One bundle to one player, cut to what is left of its events for this tick. */
    private static void deliver(ServerPlayer p, boolean shake, CastFx cast, List<FxImpact> impacts) {
        int room = room(p);
        if (room <= 0) return;
        int used = MAX_PER_TICK - room;
        if (cast != null && room == 1 && !impacts.isEmpty()) cast = null; // the effects matter more than the glyph
        int castUnits = cast == null ? 0 : 1;
        List<FxImpact> kept = impacts;
        if (impacts.size() > room - castUnits) {
            // over the cap: what hit this player is the last to be dropped
            kept = new ArrayList<>(impacts);
            kept.sort(Comparator.comparing((FxImpact i) -> !hits(i, p)));
            kept = kept.subList(0, room - castUnits);
        }
        if (cast == null && kept.isEmpty()) return;
        sentThisTick.put(p.getUUID(), used + castUnits + kept.size());
        deliver(p, new FxBundle(shake, cast, List.copyOf(kept)));
    }

    /**
     * Sends to every player near {@code at}, as far as a cast of that size is seen.
     *
     * @param counted takes one of the player's events of this tick and skips a player who has none left
     */
    public static void broadcast(ServerLevel level, Vec3 at, boolean massive, CustomPacketPayload payload, boolean counted) {
        for (ServerPlayer p : near(level, at, range(massive ? CastFx.MASSIVE : CastFx.MEDIUM))) {
            if (!counted || take(p, 1)) deliver(p, payload);
        }
    }

    static void deliver(ServerPlayer p, CustomPacketPayload payload) {
        if (sink != null) sink.accept(p, payload);
        // Clients without the mod (and test mock players) never negotiated the channel: skip them.
        else if (p.connection != null && p.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(p, payload);
    }

    /** How a trap or other lasting effect looks, from the cast being recorded (or plainly, outside one). */
    static FxEffect describe(Spell.Effect e) {
        Ref ref = current == null ? null : current.ref;
        return describe(ref, e);
    }

    // ---- internals ----

    private static FxImpact impact(Ref ref, int depth, FxEffect effect, Vec3 origin, Vec3 dir, Vec3 end,
                                   List<? extends Entity> hits, String reaction) {
        int hop = ref.hops++;
        int beat = current == null ? 0 : current.beat;
        if (ref.force > 0 || beat > 0) {
            Map<String, Double> stats = new LinkedHashMap<>(effect.stats());
            if (ref.force > 0) stats.put(FxEffect.FORCE_STAT, (double) ref.force);
            if (beat > 0) {
                stats.put(FxEffect.BEAT_STAT, (double) beat);
                stats.put(FxEffect.BEATS_STAT, (double) current.beats);
            }
            effect = new FxEffect(effect.shape(), effect.rpm(), stats, effect.elements());
        }
        List<FxImpact.Hit> hs = new ArrayList<>();
        for (Entity e : hits) hs.add(new FxImpact.Hit(e.getId(), e.position().add(0, e.getBbHeight() / 2, 0), Map.of()));
        return new FxImpact(ref.caster, ref.seed + hop, hop, ref.scale, depth, effect, origin, dir, end, hs, List.of(), reaction);
    }

    /** Finishes the open effect: attaches the applied values and links recorded since it opened. */
    private static void close(Recording r) {
        FxImpact o = r.open;
        if (o == null) return;
        List<FxImpact.Hit> hits = new ArrayList<>();
        for (FxImpact.Hit h : o.hits()) {
            hits.add(new FxImpact.Hit(h.entity(), h.pos(), Map.copyOf(r.applied.getOrDefault(h.entity(), Map.of()))));
        }
        r.impacts.add(new FxImpact(o.caster(), o.seed(), o.hop(), o.scale(), o.depth(), o.effect(), o.origin(), o.dir(),
                o.end(), hits, List.copyOf(r.links), o.reaction()));
        r.open = null;
        r.applied.clear();
        r.links.clear();
    }

    private static FxEffect describe(Ref ref, Spell.Effect e) {
        List<FxEffect.Element> els = new ArrayList<>();
        for (Spell.ElementEffect el : e.elements()) els.add(element(ref, el));
        Map<String, Double> stats = e.stats();
        for (Spell.Trigger t : e.triggers()) {
            boolean clock = t.type().equals(Escapement.TYPE) && t.stat(Escapement.FROM_WAND, 0) <= 0;
            if (!clock && !t.type().equals("after_delay")) continue;
            stats = new java.util.LinkedHashMap<>(stats);
            if (clock) {
                stats.put(FxEffect.CLOCK_STAT, (double) Escapement.beats(t.stats()));
                stats.put(FxEffect.CLOCK_TICKS_STAT, (double) Escapement.ticks(t.stats()));
                continue;
            }
            stats.put(FxEffect.DELAY_STAT, t.stat("delay_ticks", 20));
        }
        return new FxEffect(e.shapeId(), (float) e.rpm(), stats, els);
    }

    private static FxEffect.Element element(Ref ref, Spell.ElementEffect el) {
        float rpm = el.cells().isEmpty() || ref == null ? 32 : ref.rpm.getOrDefault(el.cells().get(0), 32f);
        return new FxEffect.Element(el.elementId(), el.polarity() == Direction.CW, el.count(), rpm, el.stats());
    }

    static int scale(SpellRules rules, int stress, int capacity) {
        if (rules.isMassive(stress, capacity)) return CastFx.MASSIVE;
        return capacity > 0 && stress >= MEDIUM_FRACTION * capacity ? CastFx.MEDIUM : CastFx.SMALL;
    }
}
