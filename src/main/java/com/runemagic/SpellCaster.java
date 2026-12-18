package com.runemagic;

import com.runemagic.vfx.CastFxServer;

import com.runemagic.engine.CastLimits;
import com.runemagic.engine.CrowdControl;
import com.runemagic.engine.DamageLedger;
import com.runemagic.engine.Escapement;
import com.runemagic.engine.Direction;
import com.runemagic.engine.Reactions;
import com.runemagic.engine.Spell;
import com.runemagic.engine.SpellCompiler;
import com.runemagic.engine.WandSpec;
import com.runemagic.engine.WandTraits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Runs a compiled spell on the server. Entities only: damage, burning, effects, knockback, a short caster blink. It
 * never places or breaks blocks (traps are server-side timers, not blocks).
 * <p>
 * A cast may span many ticks (AfterDelay, Echo, Trap, OnExpiry). Its {@link DamageLedger} keeps the running damage
 * total per target: the wand's cap, then the PvP multiplier and cap, hold on that total; one effect hits a target at
 * most once per cast; a target takes damage from at most 2 reactions per cast. Every harmful thing that reaches a
 * player passes the same PvP gate.
 */
public final class SpellCaster {

    private static final int MAX_DEPTH = 8;
    private static final int REACTIONS_WITH_DAMAGE = 2;
    static final double FAN_DEGREES = 15;
    static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse("c:bosses"));
    private static final String ARMOUR_ID = "armour_reduction/";
    /** Live traps one caster may have; placing another ends the oldest. */
    private static final int MAX_TRAPS = 8;
    private static final int TRAP_CHECK_TICKS = 4;
    private static long castSerial;
    private static long taskSerial;

    private static CrowdControl roots;
    private static CrowdControl slows;
    private static CrowdControl silences;
    private static long crowdControlWindow = -1;
    private static Reactions marks;
    /** Ordered by due time; tasks due on the same tick run in the order they were added. */
    private static final PriorityQueue<Task> TASKS = new PriorityQueue<>(
            Comparator.comparingLong(Task::due).thenComparingLong(Task::serial));
    /** Armour reductions by target. They expire on their own clock, whatever happens to the caster. */
    private static final Map<UUID, List<ArmourCut>> ARMOUR = new HashMap<>();
    /** Keyed by caster entity: Deployers report their owner's UUID and must not share the owner's traps. */
    private static final Map<ServerPlayer, Deque<TrapState>> TRAPS = new WeakHashMap<>();
    private static final Map<UUID, Long> SILENCED = new HashMap<>();
    private static final Map<UUID, double[]> HEAL_REDUCTION = new HashMap<>(); // {fraction, until}

    private SpellCaster() {
    }

    private record Task(long due, long serial, Runnable run) {
    }

    private record ArmourCut(ResourceLocation id, double points, long expires) {
    }

    private static final class TrapState {
        long expires;
        boolean done;
        boolean evicted;
        /** Its visuals, kept in sync with the players who may see it. */
        int fx;

        TrapState(long expires) {
            this.expires = expires;
        }
    }

    /** One cast, alive until its last delayed part has run. */
    static final class Cast {
        final ServerPlayer caster;
        final ServerLevel level;
        final WandTraits traits;
        final CastLimits limits = new CastLimits(Config.PVP_DAMAGE_MULTIPLIER.get(), Config.PVP_DAMAGE_CAP.get());
        final DamageLedger ledger;
        final DamageSource source;
        final Map<LivingEntity, Double> batch = new LinkedHashMap<>();
        /** Raw damage in the batch by what dealt it (a piece id, or "!" + a reaction id), for training dummies only. */
        final Map<LivingEntity, Map<String, Double>> sources = new HashMap<>();
        /** Where this cast's gravity wells opened. */
        final List<Vec3> wells = new ArrayList<>();
        /** Strength the current leg of a bouncing effect owes to its bounces (1: none). */
        double bounceGain = 1;
        /** Which beat of an Escapement this is, from 1 (0: not one), and of how many: each beat may hit a target again. */
        final int beat, beats;
        /** Where this cast's Escapements run, and when it last launched each creature; shared by all its beats. */
        final List<Vec3> clocks;
        final Map<UUID, Long> launched;
        /** What this cast gives only once, however many beats it has: shields, blinks, helpful reactions. */
        final Set<String> once;
        /** Whether this cast repeats from the wand: its first beat is the cast itself. */
        boolean repeats;
        final Map<LivingEntity, Double> drain = new LinkedHashMap<>();
        final Map<LivingEntity, Double> burns = new LinkedHashMap<>();
        /** Sounds already played. */
        final Set<String> sounds = new HashSet<>();
        /** Where the core stage's effects landed, for the cinematic's camera path. */
        final List<Vec3> keyMoments = new ArrayList<>();
        /** The cast's visuals, for parts that resolve on later ticks; null outside a recorded cast. */
        final CastFxServer.Ref fx;
        /** Whether the cast is massive (Uplift launches higher and hits harder). */
        boolean massive;
        /** Id of this cast's attribute modifiers. */
        final ResourceLocation armourId;

        Cast(ServerPlayer caster, WandSpec wand) {
            this.fx = CastFxServer.ref();
            this.caster = caster;
            this.level = caster.serverLevel();
            this.traits = wand == null ? WandTraits.PLAIN : wand.traits();
            double server = Config.MAX_DAMAGE_PER_CAST.get();
            double cap = wand == null || wand.damageCap() <= 0 ? server : Math.min(server, wand.damageCap());
            this.ledger = new DamageLedger(limits, cap, REACTIONS_WITH_DAMAGE);
            this.source = level.damageSources().indirectMagic(caster, caster);
            this.armourId = ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, ARMOUR_ID + ++castSerial);
            this.beat = this.beats = 0;
            this.clocks = new ArrayList<>();
            this.launched = new HashMap<>();
            this.once = new HashSet<>();
        }

        /** A further paid volley of the same cast: creatures can be hit again, players stay under the one PvP cap. */
        Cast(Cast before) {
            this.fx = before.fx;
            this.caster = before.caster;
            this.level = before.level;
            this.traits = before.traits;
            this.ledger = before.ledger.nextVolley();
            this.source = before.source;
            this.massive = before.massive;
            this.repeats = before.repeats;
            this.armourId = ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, ARMOUR_ID + ++castSerial);
            this.beat = this.beats = 0;
            this.clocks = new ArrayList<>();
            this.launched = new HashMap<>();
            this.once = new HashSet<>();
        }

        /** One beat of an Escapement: the same cast under the same caps, but it may hit each target once more. */
        Cast(Cast of, int beat, int beats) {
            this.fx = of.fx;
            this.caster = of.caster;
            this.level = of.level;
            this.traits = of.traits;
            this.ledger = of.ledger;
            this.source = of.source;
            this.massive = of.massive;
            this.armourId = of.armourId;
            this.once = of.once;
            this.repeats = true;
            this.beat = beat;
            this.beats = beats;
            this.clocks = of.clocks;
            this.launched = of.launched;
        }
    }

    private static void ensureState() {
        long window = Config.ROOT_WINDOW_SECONDS.get() * 20L;
        if (roots == null || window != crowdControlWindow) {
            roots = new CrowdControl(window);
            slows = new CrowdControl(window);
            silences = new CrowdControl(window);
            crowdControlWindow = window;
        }
        Reactions loaded = RuneData.extras().reactions();
        if (marks != loaded) marks = loaded;
    }

    /** Forgets all crowd control, marks, timers and pending parts of casts; called when the server stops. */
    public static void reset() {
        roots = null;
        slows = null;
        silences = null;
        crowdControlWindow = -1;
        if (marks != null) marks.clear();
        marks = null;
        TASKS.clear();
        ARMOUR.clear();
        TRAPS.clear();
        com.runemagic.vfx.TrapFxServer.reset();
        SILENCED.clear();
        HEAL_REDUCTION.clear();
        Uplift.reset();
        GravityWell.reset();
    }

    /** Whether this entity is silenced (cannot cast) at the current game time. */
    public static boolean silenced(LivingEntity e) {
        Long until = SILENCED.get(e.getUUID());
        long now = e.level().getGameTime();
        return until != null && until > now && until - now <= 20 * 60;
    }

    /** Runs delayed parts of casts; call once per server tick. */
    public static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        Uplift.tick(now);
        GravityWell.tick(now);
        if (!ARMOUR.isEmpty()) expireArmour(server, now);
        com.runemagic.vfx.TrapFxServer.tick(server);
        if (TASKS.isEmpty()) return;
        List<Task> due = new ArrayList<>();
        while (!TASKS.isEmpty() && TASKS.peek().due() <= now) due.add(TASKS.poll());
        due.forEach(t -> t.run().run());
    }

    static void later(Cast c, int ticks, Runnable r) {
        TASKS.add(new Task(c.level.getGameTime() + Math.max(1, ticks), taskSerial++, () -> {
            if (Deliveries.present(c)) {
                boolean own = CastFxServer.resume(c.fx);
                CastFxServer.beat(c.beat, c.beats);
                try {
                    r.run();
                    flush(c);
                } finally {
                    if (own) CastFxServer.end();
                }
            }
        }));
    }

    /** Healing taken by a target under Cauterise is reduced. */
    public static void onHeal(LivingHealEvent event) {
        double[] r = HEAL_REDUCTION.get(event.getEntity().getUUID());
        if (r == null) return;
        if (r[1] <= event.getEntity().level().getGameTime()) {
            HEAL_REDUCTION.remove(event.getEntity().getUUID());
            return;
        }
        event.setAmount((float) (event.getAmount() * (1 - r[0])));
    }

    /** Casts with the plain-wand rules (no wand cap beyond the server's). */
    public static List<Vec3> cast(ServerPlayer caster, Spell.Stage spell) {
        return cast(caster, spell, null);
    }

    /** Runs a spell; returns where its effects landed (the cinematic's key moments). */
    public static List<Vec3> cast(ServerPlayer caster, Spell.Stage spell, WandSpec wand) {
        return cast(caster, spell, wand, false);
    }

    /**
     * Runs a spell; returns where its effects landed (the cinematic's key moments). {@code massive}: the cast is massive
     * (a template flagged massive, or past the rules' share of the wand's capacity), which some runes read (Uplift).
     */
    public static List<Vec3> cast(ServerPlayer caster, Spell.Stage spell, WandSpec wand, boolean massive) {
        ensureState();
        Cast c = new Cast(caster, wand);
        c.massive = massive;
        if (!Deliveries.start(c, spell)) runStage(c, spell, caster.getEyePosition(), caster.getLookAngle(), 0);
        for (Spell.Effect e : spell.effects()) {
            int beats = Escapement.beats(e.stats());
            if (beats <= 1) continue;
            c.repeats = true;
            // a drone and a charged blade beat when they strike, not when the wand is used
            if (!STRIKES_LATER.contains(c.traits.delivery()))
                beat(c, new Spell.Stage(spell.origin(), List.of(e)), beats, Escapement.ticks(e.stats()), 2, null, null, 0);
        }
        flush(c);
        long now = c.level.getGameTime();
        roots.prune(now);
        slows.prune(now);
        silences.prune(now);
        marks.prune(now);
        SILENCED.values().removeIf(t -> t <= now);
        HEAL_REDUCTION.values().removeIf(r -> r[1] <= now);
        SpellSounds.cast(c.level, caster, spell);
        return c.keyMoments;
    }

    /** Deals the damage gathered since the last flush, within what the ledger allows. */
    static void flush(Cast c) {
        c.batch.forEach((target, raw) -> {
            if (!target.isAlive()) return;
            double dealt = c.ledger.add(target.getUUID(), raw, pvp(c, target));
            if (dealt <= 0) return;
            // One hit for the whole batch: it ignores the target's hurt cooldown, which is restored if refused.
            int invulnerable = target.invulnerableTime;
            if (target instanceof TrainingDummyEntity dummy) dummy.expect(c.sources.get(target), raw, dealt);
            target.invulnerableTime = 0;
            Vec3 moving = target.getDeltaMovement();
            double rising = moving.y;
            if (target.hurt(c.source, (float) dealt)) {
                // a burst does not shove its target out of its own way: only the runes of a beat push
                if (c.repeats) target.setDeltaMovement(moving.x, target.getDeltaMovement().y, moving.z);
                keepRising(target, rising);
                double drained = c.drain.getOrDefault(target, 0.0);
                if (drained > 0) c.caster.heal((float) Math.min(drained, dealt));
            } else {
                target.invulnerableTime = invulnerable;
                c.ledger.refused(target.getUUID(), raw, dealt);
            }
        });
        c.batch.clear();
        c.sources.clear();
        c.drain.clear();
        c.burns.forEach((target, seconds) -> ignite(c, target, seconds));
        c.burns.clear();
    }

    /**
     * Sets a target burning for as long as the cast's damage cap allows, after the batch's direct damage. Vanilla fire
     * deals 1 HP each time the remaining ticks reach a multiple of 20 and ignition keeps the longer of the two fires,
     * so only the damage this ignition adds is charged.
     */
    private static void ignite(Cast c, LivingEntity target, double seconds) {
        if (!target.isAlive() || target.fireImmune()) return;
        int before = Math.max(0, target.getRemainingFireTicks());
        target.igniteForSeconds((float) seconds);
        int after = target.getRemainingFireTicks();
        if (after <= before) return;
        int granted = c.ledger.reserveBurn(target.getUUID(), after / 20 - before / 20, pvp(c, target));
        target.setRemainingFireTicks(Math.max(before, Math.min(after, (before / 20 + granted) * 20 + 19)));
    }

    // ---- stages and effects ----

    /**
     * Books the beats of an Escapement from number {@code first} on, the next one {@code ticks} from now. With {@code at}
     * they fall there; without, they leave the wand along the caster's aim of that moment, and none while silenced.
     */
    private static void beat(Cast c, Spell.Stage stage, int beats, int ticks, int first, Vec3 at, Vec3 dir, int depth) {
        for (int k = first; k <= beats; k++) {
            Cast b = new Cast(c, k, beats);
            double strength = k == beats ? Escapement.FINALE : 1;
            later(b, ticks * (k - first + 1), () -> {
                if (at != null) {
                    runStage(b, stage, at, dir, depth, strength);
                    return;
                }
                if (silenced(b.caster)) return;
                // an Artillery Wand throws a shell at each beat; what a blade, a barrier or a drone carries is there already
                if (depth == 0 && b.traits.delivery().equals("shell")) Deliveries.start(b, stage);
                else runStage(b, stage, b.caster.getEyePosition(), b.caster.getLookAngle(), 0, strength);
            });
        }
    }

    private static final Set<String> STRIKES_LATER = Set.of("drone", "imbue");

    /** The beats after the first of a core effect that struck now; {@code strike} gets each beat's cast and strength. */
    static void repeat(Cast c, Spell.Effect e, java.util.function.BiConsumer<Cast, Double> strike) {
        int beats = Escapement.beats(e.stats()), ticks = Escapement.ticks(e.stats());
        for (int k = 2; k <= beats; k++) {
            Cast b = new Cast(c, k, beats);
            double strength = k == beats ? Escapement.FINALE : 1;
            later(b, ticks * (k - 1), () -> strike.accept(b, strength));
        }
    }

    /** Starts the clock of an Escapement trigger; copies of one effect that land together share one. */
    private static void startClock(Cast c, Spell.Effect effect, Spell.Trigger t, Vec3 at, Vec3 dir, int depth) {
        boolean wand = t.stat(Escapement.FROM_WAND, 0) > 0;
        if (wand ? !c.clocks.isEmpty() : c.clocks.size() >= MAX_CLOCKS || c.clocks.stream().anyMatch(x -> x.distanceTo(at) < CLOCK_SPACING)) return;
        c.clocks.add(at);
        if (!wand) CastFxServer.clock(effect, depth, at, Escapement.beats(t.stats()), Escapement.ticks(t.stats()));
        beat(c, t.stage(), Escapement.beats(t.stats()), Escapement.ticks(t.stats()), 1, wand ? null : at, dir, depth + 1);
    }

    /** Escapements one cast may have running, and how far apart they must be. */
    static final int MAX_CLOCKS = 3;
    private static final double CLOCK_SPACING = 2;

    private static void runStage(Cast c, Spell.Stage stage, Vec3 origin, Vec3 dir, int depth) {
        runStage(c, stage, origin, dir, depth, 1);
    }

    private static void runStage(Cast c, Spell.Stage stage, Vec3 origin, Vec3 dir, int depth, double strength) {
        if (depth > MAX_DEPTH) return;
        // a triggered stage starts where its trigger fired (a hit, the end of a shot): a Pillar there stands on the
        // ground under that point, as one a shell or a drone delivered, instead of aiming its range onwards
        // Zenith casts from above the caster; in a triggered stage, from above the trigger point, down onto it
        for (Spell.Effect effect : stage.effects()) {
            Selector selector = null;
            if (Zenith.applies(effect)) selector = new Zenith.FromAbove(depth > 0 ? origin : null);
            else if (depth > 0 && path(effect.shapeId()).equals("pillar")) selector = LANDED;
            runEffect(c, effect, origin, dir, depth, strength, false, selector);
        }
    }

    /** A hit target and the factor on its damage (Chain jumps fall off). */
    record Hit(LivingEntity target, double factor) {
    }

    /** What a shape reached, and where it ended (the place triggers fire from). */
    record Reach(List<Hit> hits, Vec3 end) {
    }

    /** How an effect finds its targets from an origin and an aim. */
    @FunctionalInterface
    interface Selector {
        Reach find(Vec3 origin, Vec3 dir);
    }

    /**
     * The selector of a delivered effect whose {@code origin} is where it landed: the shapes select as usual, but a
     * Pillar stands on the ground under that point instead of aiming onwards from it.
     */
    static final Selector LANDED = (o, d) -> {
        throw new IllegalStateException("a marker, never asked");
    };

    /** Resolves one core effect of a delivered spell (a shell's landing, a charge's blow, a drone's shot) and deals its damage. */
    static void resolve(Cast c, Spell.Effect effect, Vec3 origin, Vec3 dir, Selector selector) {
        resolve(c, effect, origin, dir, selector, 1);
    }

    /** As above, with the strength a delivered effect gained on its way (a shell's bounces). */
    static void resolve(Cast c, Spell.Effect effect, Vec3 origin, Vec3 dir, Selector selector, double gain) {
        resolve(c, effect, origin, dir, selector, gain, 1);
    }

    /** As above, at {@code strength} (a beat's). */
    static void resolve(Cast c, Spell.Effect effect, Vec3 origin, Vec3 dir, Selector selector, double gain, double strength) {
        ensureState();
        boolean own = CastFxServer.resume(c.fx);
        try {
            c.bounceGain = gain;
            runEffect(c, effect, origin, dir, 0, gain * strength, false, selector);
            flush(c);
        } finally {
            c.bounceGain = 1;
            if (own) CastFxServer.end();
        }
    }

    /** Applies an effect's elements to what a standing delivery touched; with {@code triggers}, also fires its triggers. */
    static void touch(Cast c, Spell.Effect effect, Reach reach, Vec3 origin, Vec3 dir, boolean triggers) {
        ensureState();
        boolean own = CastFxServer.resume(c.fx);
        try {
            // only the creatures this effect has not reached yet get tells (a barrier touches every tick)
            List<LivingEntity> fresh = reach.hits().stream().map(Hit::target)
                    .filter(t -> !c.ledger.hitBefore(key(c, effect, false), t.getUUID())).toList();
            if (!fresh.isEmpty()) CastFxServer.effect(0, effect, "runemagic:hits", origin, dir, reach.end(), fresh);
            applyReach(c, effect, reach, origin, dir, 1, false);
            if (!fresh.isEmpty()) GravityWell.open(c, effect, reach, dir, 1, false);
            if (triggers) runTriggers(c, effect, reach, dir, 0, true);
            flush(c);
        } finally {
            if (own) CastFxServer.end();
        }
    }

    /** What a delivered effect that never acted still does: its OnExpiry triggers, at {@code at}, damage included. */
    static void expire(Cast c, Spell.Effect effect, Vec3 at, Vec3 dir) {
        ensureState();
        boolean own = CastFxServer.resume(c.fx);
        try {
            runTriggers(c, Deliveries.unused(effect), new Reach(List.of(), at), dir, 0, true);
            flush(c);
        } finally {
            if (own) CastFxServer.end();
        }
    }

    static void applyReach(Cast c, Spell.Effect effect, Reach reach, Vec3 o, Vec3 d, double strength, boolean echo) {
        int hostiles = (int) reach.hits().stream().filter(h -> !ally(c, h.target())).count();
        for (Hit h : reach.hits()) {
            if (!c.ledger.firstHit(key(c, effect, echo), h.target().getUUID())) continue;
            for (Spell.ElementEffect el : effect.elements())
                applyElement(c, el, h.target(), o, d, strength * h.factor(), echo, hostiles, key(c, effect, echo));
            Uplift.apply(c, effect, h.target(), strength * h.factor());
        }
    }

    /** What counts as one hit: an effect, its echo apart, once at each beat of an Escapement. */
    private static String key(Cast c, Spell.Effect e, boolean echo) {
        return System.identityHashCode(e) + (echo ? "e" : "") + (c.beat > 0 ? "b" + c.beat : "");
    }

    /** Whether this is the first time, over all the beats of the cast, for an effect's {@code what}. */
    private static boolean once(Cast c, String what, String effectKey) {
        return c.once.add(what + (c.beat > 0 ? effectKey.substring(0, effectKey.lastIndexOf('b')) : effectKey));
    }

    private static void runEffect(Cast c, Spell.Effect effect, Vec3 origin, Vec3 dir, int depth, double strength, boolean echo) {
        runEffect(c, effect, origin, dir, depth, strength, echo, null);
    }

    private static void runEffect(Cast c, Spell.Effect effect, Vec3 origin, Vec3 dir, int depth, double strength, boolean echo, Selector selector) {
        int copies = 1 + (int) Math.round(Math.max(0, effect.stat("projectiles", 0)));
        String shape = path(effect.shapeId());
        ParticleOptions look = effect.elements().isEmpty() ? ParticleTypes.ENCHANT : particle(effect.elements().get(0));
        // from above, the aim is resolved once: one strike on the spot, the others beside it
        Zenith.FromAbove above = selector instanceof Zenith.FromAbove a ? a.aim(c, effect, shape, origin, dir) : null;
        for (int k = 0; k < copies; k++) {
            double offset = k - (copies - 1) / 2.0;
            Vec3 d = dir, o = origin;
            Selector copy = selector;
            if (above != null) {
                copy = above.beside(effect, dir, k);
            } else if (copies > 1) {
                // a delivered Pillar stands where it lands and ignores the aim, so its copies spread sideways too
                if (shape.equals("sphere") || shape.equals("trap") || shape.equals("pillar") && selector == LANDED) {
                    Vec3 side = new Vec3(-dir.z, 0, dir.x).normalize();
                    o = origin.add(side.scale(offset * 2 * Math.max(1, effect.stat("radius", 2))));
                } else {
                    d = dir.yRot((float) Math.toRadians(offset * FAN_DEGREES));
                }
            }
            runCopy(c, effect, shape, look, o, d, depth, strength, echo, copy);
        }
        double echoStrength = Math.min(1, effect.stat("echo_strength", 0));
        if (!echo && echoStrength > 0) {
            later(c, (int) Math.round(effect.stat("echo_delay_ticks", 15)),
                    () -> runEffect(c, effect, origin, dir, depth, strength * echoStrength, true, selector));
        }
    }

    /** One copy of an effect at {@code o}; copies of one effect share its ledger key, so a target takes one of them. */
    private static void runCopy(Cast c, Spell.Effect effect, String shape, ParticleOptions look, Vec3 o, Vec3 d, int depth,
                                double strength, boolean echo, Selector selector) {
        if (selector instanceof Zenith.FromAbove above) {
            Zenith.run(c, effect, shape, look, o, above, depth, strength, echo);
            return;
        }
        boolean landed = selector == LANDED;
        if (landed) selector = null;
        if (shape.equals("trap") && selector == null) {
            trap(c, effect, o, d, depth, strength, echo, look);
            return;
        }
        if (shape.equals("pillar") && selector == null) {
            Pillar.run(c, effect, look, o, d, depth, strength, echo, landed);
            return;
        }
        if (selector == null && Ricochet.applies(c, effect, shape, depth)) {
            Ricochet.start(c, effect, shape, look, o, d, depth, strength, echo);
            return;
        }
        Reach reach = selector == null ? select(c, effect, shape, o, d, look) : selector.find(o, d);
        if (depth == 0 && !echo) c.keyMoments.add(reach.end());
        CastFxServer.effect(depth, effect, o, d, reach.end(), targets(reach));
        applyReach(c, effect, reach, o, d, strength, echo);
        GravityWell.open(c, effect, reach, d, strength, echo);
        if (!echo) runTriggers(c, effect, reach, d, depth, true);
    }

    /**
     * One shell of a barrage: a single copy of the core effect at {@code at} (the barrage places the copies itself), and
     * its echo, if any, {@code echo_delay_ticks} after this impact. Knockback pushes away from {@code at}.
     */
    static void resolveShell(Cast c, Spell.Effect effect, Vec3 at, Vec3 dir) {
        resolveShell(c, effect, at, dir, null);
    }

    /** As {@link #resolveShell(Cast, Spell.Effect, Vec3, Vec3)}, with the selector of a shell that strikes. */
    static void resolveShell(Cast c, Spell.Effect effect, Vec3 at, Vec3 dir, Selector selector) {
        resolveShell(c, effect, at, dir, selector, 1);
    }

    static void resolveShell(Cast c, Spell.Effect effect, Vec3 at, Vec3 dir, Selector selector, double gain) {
        ensureState();
        String shape = path(effect.shapeId());
        ParticleOptions look = effect.elements().isEmpty() ? ParticleTypes.ENCHANT : particle(effect.elements().get(0));
        boolean own = CastFxServer.resume(c.fx);
        try {
            c.bounceGain = gain;
            runCopy(c, effect, shape, look, at, dir, 0, gain, false, selector);
            flush(c);
        } finally {
            c.bounceGain = 1;
            if (own) CastFxServer.end();
        }
        double echoStrength = Math.min(1, effect.stat("echo_strength", 0));
        if (echoStrength > 0) {
            later(c, (int) Math.round(effect.stat("echo_delay_ticks", 15)),
                    () -> runCopy(c, effect, shape, look, at, dir, 0, echoStrength * gain, true, selector));
        }
    }

    /** OnHit, AfterDelay, OnExpiry and OnRedstone of an effect that has resolved ({@code instant}: not a trap). */
    static void runTriggers(Cast c, Spell.Effect effect, Reach reach, Vec3 dir, int depth, boolean instant) {
        // what a trigger sets off did not bounce
        double gain = c.bounceGain;
        c.bounceGain = 1;
        fireTriggers(c, effect, reach, dir, depth, instant);
        c.bounceGain = gain;
    }

    private static void fireTriggers(Cast c, Spell.Effect effect, Reach reach, Vec3 dir, int depth, boolean instant) {
        boolean hit = !reach.hits().isEmpty();
        Vec3 at = hit ? center(reach.hits().get(0).target()) : reach.end();
        for (Spell.Trigger t : effect.triggers()) {
            switch (t.type()) {
                case "on_hit" -> {
                    if (hit) runStage(c, t.stage(), at, dir, depth + 1);
                }
                case "after_delay" -> later(c, (int) Math.round(t.stat("delay_ticks", 20)),
                        () -> runStage(c, t.stage(), at, dir, depth + 1));
                case Escapement.TYPE -> startClock(c, effect, t, at, dir, depth);
                case "on_expiry" -> {
                    if (!hit) runStage(c, t.stage(), at, dir, depth + 1);
                }
                case "on_redstone" -> {
                    if (instant && c.level.hasNeighborSignal(BlockPos.containing(at))) runStage(c, t.stage(), at, dir, depth + 1);
                }
                default -> {
                }
            }
        }
    }

    // ---- shapes ----

    static Reach select(Cast c, Spell.Effect e, String shape, Vec3 origin, Vec3 dir, ParticleOptions look) {
        return select(c, e, shape, origin, dir, look, 0);
    }

    /** {@code length}: how far a cone, line, point or chain reaches, or 0 for the effect's own range. */
    static Reach select(Cast c, Spell.Effect e, String shape, Vec3 origin, Vec3 dir, ParticleOptions look, double length) {
        boolean attend = c.traits.delivery().equals("attend");
        Reach r = switch (shape) {
            case "cone" -> cone(c, origin, dir, reach(e, length, 6), e.stat("angle_degrees", 45), look);
            case "sphere" -> sphere(c, origin, e.stat("radius", 3), look);
            case "line" -> line(c, origin, dir, reach(e, length, 12), e.stat("width", 1), look);
            case "chain" -> chain(c, e, origin, dir, look, attend, reach(e, length, 10));
            default -> attend ? attendPoint(c, origin, dir, reach(e, length, 16), e.stat("lock_radius", 2))
                    : point(c, origin, dir, reach(e, length, 16), look);
        };
        if (c.traits.includeCaster() && !shape.equals("point") && !shape.equals("chain")
                && r.hits().stream().noneMatch(h -> h.target() == c.caster)) {
            List<Hit> hits = new ArrayList<>(r.hits());
            hits.add(new Hit(c.caster, 1));
            r = new Reach(hits, r.end());
        }
        return r;
    }

    private static double reach(Spell.Effect e, double length, double standard) {
        return length > 0 ? length : e.stat("range", standard);
    }

    /** Whether this wand locks onto a creature for this shape (see {@link #select}): a Mote, or a helping Chain. */
    static boolean attends(Cast c, Spell.Effect e, String shape) {
        if (!c.traits.delivery().equals("attend")) return false;
        return switch (shape) {
            case "cone", "sphere", "line" -> false;
            case "chain" -> e.elements().stream().anyMatch(SpellCaster::helps);
            default -> true;
        };
    }

    static Vec3 aimEnd(Cast c, Vec3 origin, Vec3 dir, double range) {
        Vec3 end = origin.add(dir.normalize().scale(range));
        HitResult block = c.level.clip(new ClipContext(origin, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.caster));
        return block.getType() != HitResult.Type.MISS ? block.getLocation() : end;
    }

    private static Reach point(Cast c, Vec3 origin, Vec3 dir, double range, ParticleOptions look) {
        Vec3 end = aimEnd(c, origin, dir, range);
        AABB box = new AABB(origin, end).inflate(1);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(c.level, c.caster, origin, end, box, e -> valid(c, e));
        Vec3 stop = hit == null ? end : hit.getLocation();
        return new Reach(hit != null && hit.getEntity() instanceof LivingEntity le ? List.of(new Hit(le, 1)) : List.of(), stop);
    }

    /** Mender's Mote: the creature nearest the crosshair within lock_radius of the aim; with nothing there, the caster. */
    static Reach attendPoint(Cast c, Vec3 origin, Vec3 dir, double range, double lock) {
        Vec3 end = aimEnd(c, origin, dir, range);
        LivingEntity best = null;
        double bestD = lock;
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, end).inflate(lock), e -> valid(c, e))) {
            double d = distanceToSegment(center(e), origin, end);
            if (d <= bestD && clear(c, origin, center(e))) {
                best = e;
                bestD = d;
            }
        }
        LivingEntity target = best == null ? c.caster : best;
        return new Reach(List.of(new Hit(target, 1)), center(target));
    }

    private static Reach line(Cast c, Vec3 origin, Vec3 dir, double range, double width, ParticleOptions look) {
        Vec3 end = aimEnd(c, origin, dir, range);
        List<Hit> out = new ArrayList<>();
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, end).inflate(width / 2 + 1), e -> valid(c, e))) {
            if (distanceToSegment(center(e), origin, end) <= width / 2 + e.getBbWidth() / 2 && clear(c, origin, center(e)))
                out.add(new Hit(e, 1));
        }
        out.sort(Comparator.comparingDouble(h -> h.target().distanceToSqr(origin)));
        return new Reach(out, end);
    }

    private static Reach cone(Cast c, Vec3 origin, Vec3 dir, double range, double angleDeg, ParticleOptions look) {
        double cosHalf = Math.cos(Math.toRadians(Mth.clamp(angleDeg, 1, 180) / 2));
        Vec3 d = dir.normalize();
        List<Hit> out = new ArrayList<>();
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, origin).inflate(range), e -> valid(c, e))) {
            Vec3 to = center(e).subtract(origin);
            double dist = to.length();
            if (dist > range || dist < 1e-6) continue;
            if (to.normalize().dot(d) >= cosHalf && clear(c, origin, center(e))) out.add(new Hit(e, 1));
        }
        out.sort(Comparator.comparingDouble(h -> h.target().distanceToSqr(origin)));
        return new Reach(out, aimEnd(c, origin, dir, range));
    }

    private static Reach sphere(Cast c, Vec3 origin, double radius, ParticleOptions look) {
        List<Hit> out = new ArrayList<>();
        for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, origin).inflate(radius), e -> valid(c, e))) {
            if (center(e).distanceTo(origin) <= radius && clear(c, origin, center(e))) out.add(new Hit(e, 1));
        }
        out.sort(Comparator.comparingDouble(h -> h.target().distanceToSqr(origin)));
        return new Reach(out, origin);
    }

    /**
     * Chain: the first creature on the aim within range, then up to {@code jumps} more, each the nearest within
     * {@code jump_range} of the last, with damage x{@code jump_falloff} per jump. On the Mender Wand a chain carrying
     * healing or a shield starts at the ally nearest the crosshair (or the caster) and jumps to the most wounded ally.
     */
    private static Reach chain(Cast c, Spell.Effect e, Vec3 origin, Vec3 dir, ParticleOptions look, boolean attend, double range) {
        boolean helps = e.elements().stream().anyMatch(SpellCaster::helps);
        Reach first = attend && helps ? attendPoint(c, origin, dir, range, e.stat("lock_radius", 2))
                : point(c, origin, dir, range, look);
        return chainFrom(c, e, first, look, attend && helps);
    }

    /** A chain whose first link is already chosen. */
    static Reach chainFrom(Cast c, Spell.Effect e, Reach first, ParticleOptions look, boolean toAllies) {
        if (first.hits().isEmpty()) return first;
        List<Hit> out = new ArrayList<>(first.hits());
        LivingEntity last = out.get(0).target();
        int jumps = (int) Math.round(e.stat("jumps", 3));
        double jumpRange = e.stat("jump_range", 4), falloff = e.stat("jump_falloff", 0.8), factor = 1;
        for (int j = 0; j < jumps; j++) {
            LivingEntity from = last;
            List<LivingEntity> near = c.level.getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(jumpRange),
                    x -> (valid(c, x) || x == c.caster && toAllies) && out.stream().noneMatch(h -> h.target() == x)
                            && x.distanceTo(from) <= jumpRange && clear(c, center(from), center(x)));
            if (toAllies) {
                near.removeIf(x -> !ally(c, x));
                near.sort(Comparator.comparingDouble(x -> x.getHealth() / x.getMaxHealth()));
            } else {
                near.sort(Comparator.comparingDouble(x -> x.distanceToSqr(from)));
            }
            if (near.isEmpty()) break;
            factor *= falloff;
            last = near.get(0);
            out.add(new Hit(last, factor));
        }
        return new Reach(out, center(last));
    }

    /**
     * Trap: a server-side timer at the aimed spot (no block). After arm_seconds, the first creature within
     * trigger_radius sets it off: the elements hit everything within radius, then OnHit fires there. If it expires
     * untouched, OnExpiry fires. A rising redstone signal at its block fires OnRedstone.
     */
    private static void trap(Cast c, Spell.Effect e, Vec3 origin, Vec3 dir, int depth, double strength, boolean echo, ParticleOptions look) {
        Vec3 aimed = aimEnd(c, origin, dir, e.stat("range", 5));
        // The trap lies on the ground below the aimed spot (it is not a block).
        HitResult ground = c.level.clip(new ClipContext(aimed, aimed.subtract(0, 8, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.caster));
        Vec3 at = ground.getType() == HitResult.Type.MISS ? aimed : ground.getLocation().add(0, 0.05, 0);
        long start = c.level.getGameTime();
        long armed = start + Math.round(e.stat("arm_seconds", 1) * 20);
        long expires = start + Math.max(20, Math.round(e.stat("lifetime_seconds", 30) * 20));
        double trigger = e.stat("trigger_radius", 1.5), radius = e.stat("radius", 2.5);
        boolean[] powered = {c.level.hasNeighborSignal(BlockPos.containing(at))};
        TrapState state = track(c.caster, start, expires);
        // not an impact for everyone near: the trap's visuals go only to those allowed to see it
        state.fx = com.runemagic.vfx.TrapFxServer.place(c.level, c.caster, e, at, armed, expires);
        Runnable[] step = new Runnable[1];
        step[0] = () -> {
            long now = c.level.getGameTime();
            boolean signal = c.level.hasNeighborSignal(BlockPos.containing(at));
            if (signal && !powered[0] && !echo) {
                for (Spell.Trigger t : e.triggers())
                    if (t.type().equals("on_redstone")) runStage(c, t.stage(), at, dir, depth + 1);
            }
            powered[0] = signal;
            if (now >= armed && !state.evicted) {
                List<LivingEntity> in = c.level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(trigger),
                        x -> valid(c, x) && !(c.traits.delivery().equals("barrier") && ally(c, x))
                                && center(x).distanceTo(at) <= trigger + x.getBbHeight() / 2);
                if (!in.isEmpty()) {
                    state.done = true;
                    com.runemagic.vfx.TrapFxServer.remove(state.fx);
                    Reach blast = sphere(c, at, radius, look);
                    CastFxServer.effect(depth, e, "runemagic:sphere", at, dir, at, targets(blast));
                    int hostiles = (int) blast.hits().stream().filter(h -> !ally(c, h.target())).count();
                    for (Hit h : blast.hits()) {
                        if (!c.ledger.firstHit(key(c, e, echo), h.target().getUUID())) continue;
                        for (Spell.ElementEffect el : e.elements())
                            applyElement(c, el, h.target(), at, dir, strength, echo, hostiles, key(c, e, echo));
                        Uplift.apply(c, e, h.target(), strength);
                    }
                    GravityWell.open(c, e, blast, dir, strength, echo);
                    if (!echo) {
                        for (Spell.Trigger t : e.triggers()) {
                            if (t.type().equals("on_hit")) runStage(c, t.stage(), center(in.get(0)), dir, depth + 1);
                            if (t.type().equals(Escapement.TYPE)) startClock(c, e, t, at, dir, depth);
                            if (t.type().equals("after_delay"))
                                later(c, (int) Math.round(t.stat("delay_ticks", 20)), () -> runStage(c, t.stage(), at, dir, depth + 1));
                        }
                    }
                    return;
                }
            }
            if (now >= state.expires) {
                state.done = true;
                com.runemagic.vfx.TrapFxServer.remove(state.fx);
                if (!echo) for (Spell.Trigger t : e.triggers())
                    if (t.type().equals("on_expiry")) runStage(c, t.stage(), at, dir, depth + 1);
                return;
            }
            later(c, (int) Math.min(TRAP_CHECK_TICKS, state.expires - now), step[0]);
        };
        later(c, TRAP_CHECK_TICKS, step[0]);
    }

    /** Counts a new trap of this caster; beyond the limit the oldest expires at its next check. */
    private static TrapState track(ServerPlayer caster, long now, long expires) {
        Deque<TrapState> live = TRAPS.computeIfAbsent(caster, k -> new ArrayDeque<>());
        live.removeIf(t -> t.done || t.expires < now);
        while (live.size() >= MAX_TRAPS) {
            TrapState oldest = live.pollFirst();
            oldest.evicted = true;
            oldest.expires = now;
        }
        TrapState state = new TrapState(expires);
        live.addLast(state);
        return state;
    }

    // ---- elements ----

    private static boolean helps(Spell.ElementEffect el) {
        String id = path(el.elementId());
        boolean cw = el.polarity() == Direction.CW;
        return id.equals("life") && cw || id.equals("earth") && !cw;
    }

    private static void applyElement(Cast c, Spell.ElementEffect el, LivingEntity target, Vec3 origin, Vec3 dir,
                                     double strength, boolean echo, int hostilesHit, String effectKey) {
        Map<String, Double> s = el.stats();
        boolean cw = el.polarity() == Direction.CW;
        String element = path(el.elementId());
        boolean ally = ally(c, target);
        boolean help = helps(el);
        // Wands without friendly fire: help only allies, harm only others.
        if (!c.traits.friendlyFire() && (help ? !ally : ally) && !(element.equals("earth") && !cw)) return;
        // The caster is only reached by help (include_caster); never hurt yourself.
        if (target == c.caster && !help) return;
        boolean harmOk = harmAllowed(c, target);
        if (!help && harmOk && target instanceof Player victim && !(c.caster instanceof net.neoforged.neoforge.common.util.FakePlayer))
            com.runemagic.cinematic.CinematicServer.tag(c.caster, victim);
        double bonus = mobBonus(target, el.elementId());
        double scale = strength * bonus;
        boolean boss = target.getType().is(BOSSES);
        switch (element) {
            case "fire" -> {
                if (!harmOk) return;
                if (cw) {
                    addDamage(c, target, stat(s, "damage") * scale, el.elementId());
                    double burn = c.limits.pvpDuration(stat(s, "burn_seconds") * scale, pvp(c, target));
                    if (burn > 0) {
                        c.burns.merge(target, burn, Math::max);
                        CastFxServer.applied(target, "burn_ticks", burn * 20);
                    }
                } else {
                    c.burns.remove(target);
                    target.clearFire();
                    slow(c, target, stat(s, "slow"), stat(s, "duration_seconds"));
                }
            }
            case "frost" -> {
                if (!harmOk) return;
                if (cw) {
                    addDamage(c, target, stat(s, "damage") * scale, el.elementId());
                    slow(c, target, stat(s, "slow"), stat(s, "duration_seconds"));
                } else if (!boss) {
                    root(c, target, stat(s, "root_seconds"));
                }
            }
            case "storm" -> {
                if (!harmOk) return;
                double group = target instanceof Player ? 1 : 1 + Math.min(0.25, 0.05 * Math.max(0, hostilesHit - 1));
                addDamage(c, target, stat(s, "damage") * scale * group, el.elementId());
                if (cw) {
                    if (!boss) push(target, origin, stat(s, "knockback"), true);
                    stormChain(c, target, (int) Math.round(stat(s, "chain_targets")),
                            stat(s, "damage") * scale * Math.min(1, stat(s, "chain_damage_factor")),
                            Math.min(stat(s, "chain_radius"), 8), effectKey);
                } else if (!boss) {
                    push(target, origin, stat(s, "pull"), false);
                }
            }
            case "life" -> {
                if (cw) {
                    double heal = stat(s, "heal") * strength;
                    if (target.getType().is(EntityTypeTags.UNDEAD)) {
                        if (harmOk) addDamage(c, target, heal / 2 * el.stats().getOrDefault(SpellCompiler.GROWTH, 1.0), el.elementId());
                    } else {
                        target.heal((float) heal);
                        CastFxServer.applied(target, "heal", heal);
                    }
                } else {
                    if (!harmOk) return;
                    double drain = stat(s, "drain") * scale;
                    addDamage(c, target, drain, el.elementId());
                    c.drain.merge(target, drain, Double::sum);
                }
            }
            case "earth" -> {
                if (cw) {
                    if (!harmOk) return;
                    addDamage(c, target, stat(s, "damage") * scale, el.elementId());
                    if (!boss) push(target, origin, stat(s, "knockback"), true);
                    armourReduction(c, target, stat(s, "armour_reduction"), stat(s, "duration_seconds"));
                } else {
                    double shield = stat(s, "shield") * strength, seconds = stat(s, "duration_seconds");
                    // absorption is refilled whenever it is given: one shield each for the whole cast
                    if (once(c, "shield", effectKey)) shield(c.caster, shield, seconds);
                    if (ally && target != c.caster) {
                        if (c.traits.shareShield() && once(c, target.getUUID() + "shield", effectKey)) shield(target, shield, seconds);
                    } else if (harmOk && target != c.caster) {
                        slow(c, target, stat(s, "slow"), seconds);
                    }
                }
            }
            case "void" -> {
                if (!harmOk) return;
                if (cw) {
                    addDamage(c, target, stat(s, "damage") * scale, el.elementId());
                    if (once(c, "blink", effectKey)) blink(c, dir, stat(s, "blink"));
                } else {
                    if (!boss) push(target, origin, stat(s, "pull"), false);
                    if (!boss) silence(c, target, stat(s, "silence_seconds"));
                }
            }
            default -> {
                // Elements without game code yet (datapack additions) do nothing rather than fail.
            }
        }
        if (c.sounds.add(el.elementId() + el.polarity())) SpellSounds.impact(c.level, target, el);
        // An echo leaves no mark and sets off no reaction.
        if (!echo && marks != null) {
            Reactions.Fired fired = marks.hit(target.getUUID(), el.elementId(), el.polarity(), el.rpm(), c.level.getGameTime(),
                    RuneData.server().rules());
            if (fired != null) {
                try {
                    react(c, fired, target, origin, el);
                } finally {
                    CastFxServer.reactionDone();
                }
            }
        }
    }

    // ---- reactions ----

    /** Grants an advancement whose only criterion is named after it and can only be met from code. */
    private static void award(ServerPlayer player, String name) {
        var advancement = player.server.getAdvancements().get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, name));
        if (advancement != null) player.getAdvancements().award(advancement, name);
    }

    private static void react(Cast c, Reactions.Fired fired, LivingEntity target, Vec3 origin, Spell.ElementEffect el) {
        Map<String, Double> s = fired.stats();
        boolean helpful = fired.def().appliesTo().equals("caster") || fired.def().appliesTo().equals("allies");
        // its help is not shared out over the beats: a later one does not give it again
        if (helpful && !c.once.add("reaction:" + fired.def().id()) && c.beat > 0) return;
        List<LivingEntity> who = new ArrayList<>();
        switch (fired.def().appliesTo()) {
            case "area" -> {
                double r = stat(s, "radius");
                who.add(target);
                who.addAll(c.level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(r),
                        e -> e != target && valid(c, e) && !ally(c, e) && e.distanceTo(target) <= r));
            }
            case "chain" -> {
                who.add(target);
                LivingEntity last = target;
                for (int i = 0; i < (int) Math.round(stat(s, "chain_targets")); i++) {
                    LivingEntity from = last;
                    double jr = stat(s, "jump_range");
                    LivingEntity next = c.level.getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(jr),
                                    e -> valid(c, e) && !ally(c, e) && !who.contains(e) && e.distanceTo(from) <= jr)
                            .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(from))).orElse(null);
                    if (next == null) break;
                    CastFxServer.link("runemagic:storm", true, center(from), center(next));
                    who.add(next);
                    last = next;
                }
            }
            case "caster" -> who.add(c.caster);
            case "allies" -> {
                double r = s.containsKey("range") ? stat(s, "range") : stat(s, "radius");
                List<LivingEntity> allies = new ArrayList<>(c.level.getEntitiesOfClass(LivingEntity.class,
                        target.getBoundingBox().inflate(r), e -> e.isAlive() && ally(c, e) && e.distanceTo(target) <= r));
                if (!allies.contains(c.caster)) allies.add(c.caster);
                if (s.containsKey("heal")) { // Transfusion: the most wounded ally only
                    allies.sort(Comparator.comparingDouble(e -> e.getHealth() / e.getMaxHealth()));
                    who.add(allies.get(0));
                } else {
                    who.addAll(allies);
                }
            }
            default -> who.add(target);
        }
        CastFxServer.reaction(fired.def().id(), s, List.of(el), center(target), who);
        if (c.sounds.add(fired.def().id())) {
            SpellSounds.reaction(c.level, target, fired.def().id());
            award(c.caster, "reaction");
        }
        double seconds = stat(s, "duration_seconds");
        for (LivingEntity e : who) {
            if (helpful) {
                if (s.containsKey("heal")) e.heal((float) stat(s, "heal"));
                if (s.containsKey("shield")) shield(e, stat(s, "shield"), seconds);
                if (s.containsKey("speed")) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                        (int) Math.round(seconds * 20), Mth.clamp((int) Math.round(stat(s, "speed") * 5) - 1, 0, 3)), c.caster);
                if (s.containsKey("heal_per_second")) regen(c, e, stat(s, "heal_per_second"), seconds);
                continue;
            }
            if (!harmAllowed(c, e)) continue;
            boolean boss = e.getType().is(BOSSES);
            double growth = el.stats().getOrDefault(SpellCompiler.GROWTH, 1.0);
            double damage = (stat(s, "damage") + stat(s, "drain")) * growth;
            if (damage > 0 && c.ledger.reactionDamage(e.getUUID())) {
                addDamage(c, e, damage, "!" + fired.def().id());
                if (s.containsKey("drain")) c.drain.merge(e, stat(s, "drain") * growth, Double::sum);
            }
            if (!boss) {
                push(e, center(target), stat(s, "knockback"), true);
                if (e != target) push(e, center(target), stat(s, "pull"), false);
                if (stat(s, "knock_up") > 0) {
                    e.setDeltaMovement(e.getDeltaMovement().add(0, stat(s, "knock_up"), 0));
                    e.hurtMarked = true;
                }
                if (stat(s, "blind_seconds") > 0) e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                        (int) Math.round(c.limits.pvpDuration(stat(s, "blind_seconds"), pvp(c, e)) * 20)), c.caster);
                if (stat(s, "root_seconds") > 0) root(c, e, stat(s, "root_seconds"));
                if (stat(s, "silence_seconds") > 0) silence(c, e, stat(s, "silence_seconds"));
            }
            if (stat(s, "slow") > 0) slow(c, e, stat(s, "slow"), seconds);
            armourReduction(c, e, stat(s, "armour_reduction"), seconds);
            if (stat(s, "heal_reduction") > 0) HEAL_REDUCTION.put(e.getUUID(),
                    new double[]{stat(s, "heal_reduction"), c.level.getGameTime() + Math.round(seconds * 20)});
        }
    }

    // ---- statuses ----

    /** @param from what deals it: a piece id, or "!" + a reaction id (shown by training dummies) */
    static void addDamage(Cast c, LivingEntity target, double amount, String from) {
        if (amount <= 0) return;
        c.batch.merge(target, amount, Double::sum);
        if (!(target instanceof TrainingDummyEntity)) return;
        Map<String, Double> by = c.sources.computeIfAbsent(target, k -> new LinkedHashMap<>());
        // reactions never grow with bounces
        double own = from.startsWith("!") ? amount : amount / c.bounceGain;
        by.merge(from, own, Double::sum);
        if (amount > own) by.merge(Ricochet.ID, amount - own, Double::sum);
    }

    /** Slowness. Against players: diminishing like roots (2nd within the window half, 3rd cancelled), at most II. */
    private static void slow(Cast c, LivingEntity target, double slow, double seconds) {
        int ticks = (int) Math.round(seconds * 20);
        if (slow <= 0 || ticks <= 0) return;
        boolean player = target instanceof Player;
        int amplifier = CastLimits.slowAmplifier(Mth.clamp((int) Math.round(slow * 5) - 1, 0, 4), player);
        if (player) ticks = slows.root(target.getUUID(), ticks, c.level.getGameTime());
        if (ticks <= 0) return;
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, amplifier), c.caster);
        CastFxServer.applied(target, "slow_ticks", ticks);
    }

    /** Root with diminishing returns: the second within the window lasts half, the third is cancelled. */
    private static void root(Cast c, LivingEntity target, double seconds) {
        int ticks = roots.root(target.getUUID(), (int) Math.round(seconds * 20), c.level.getGameTime());
        if (ticks <= 0) return;
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 6), c.caster);
        CastFxServer.applied(target, "root_ticks", ticks);
        target.setDeltaMovement(0, Math.min(target.getDeltaMovement().y, 0), 0);
        target.hurtMarked = true;
    }

    /** Silence (cannot cast), diminishing like roots. */
    private static void silence(Cast c, LivingEntity target, double seconds) {
        int ticks = silences.root(target.getUUID(), (int) Math.round(seconds * 20), c.level.getGameTime());
        if (ticks <= 0) return;
        SILENCED.merge(target.getUUID(), c.level.getGameTime() + ticks, Math::max);
        CastFxServer.applied(target, "silence_ticks", ticks);
    }

    private static void shield(LivingEntity e, double hp, double seconds) {
        if (hp <= 0 || seconds <= 0) return;
        e.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, (int) Math.round(seconds * 20),
                Mth.clamp((int) Math.ceil(hp / 4) - 1, 0, 9)));
        CastFxServer.applied(e, "shield", hp);
        CastFxServer.applied(e, "shield_ticks", seconds * 20);
    }

    /**
     * Armour points off for a while, as a transient modifier (never saved). Each cast has its own modifier id and
     * expiry; of the reductions still running on a target only the strongest applies. {@link #tick} takes them off.
     */
    private static void armourReduction(Cast c, LivingEntity e, double points, double seconds) {
        if (e.getAttribute(Attributes.ARMOR) == null || points <= 0 || seconds <= 0) return;
        long now = c.level.getGameTime();
        List<ArmourCut> cuts = ARMOUR.computeIfAbsent(e.getUUID(), k -> new ArrayList<>());
        cuts.removeIf(cut -> cut.expires() <= now);
        cuts.add(new ArmourCut(c.armourId, points, now + Math.round(seconds * 20)));
        applyArmour(e, cuts);
        CastFxServer.applied(e, "armour_reduction", points);
    }

    private static void applyArmour(LivingEntity e, List<ArmourCut> cuts) {
        var armour = e.getAttribute(Attributes.ARMOR);
        if (armour == null) return;
        ArmourCut strongest = cuts.stream().max(Comparator.comparingDouble(ArmourCut::points)).orElse(null);
        for (AttributeModifier m : List.copyOf(armour.getModifiers())) {
            if (m.id().getNamespace().equals(ItemIds.MOD) && m.id().getPath().startsWith(ARMOUR_ID)) armour.removeModifier(m.id());
        }
        if (strongest != null) armour.addTransientModifier(
                new AttributeModifier(strongest.id(), -strongest.points(), AttributeModifier.Operation.ADD_VALUE));
    }

    /** A target that is gone (logged out, unloaded) took its transient modifier with it; only the record is dropped. */
    private static void expireArmour(MinecraftServer server, long now) {
        ARMOUR.entrySet().removeIf(entry -> {
            List<ArmourCut> cuts = entry.getValue();
            if (!cuts.removeIf(cut -> cut.expires() <= now)) return false;
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(entry.getKey()) instanceof LivingEntity e) applyArmour(e, cuts);
            }
            return cuts.isEmpty();
        });
    }

    private static void regen(Cast c, LivingEntity e, double perSecond, double seconds) {
        for (int i = 1; i <= (int) Math.floor(seconds); i++) later(c, i * 20, () -> {
            if (e.isAlive()) e.heal((float) perSecond);
        });
    }

    /** Moves the caster up to {@code blocks} along the aim, stopping before a wall. */
    private static void blink(Cast c, Vec3 dir, double blocks) {
        if (blocks <= 0) return;
        Vec3 from = c.caster.position().add(0, 0.5, 0);
        Vec3 to = from.add(new Vec3(dir.x, 0, dir.z).normalize().scale(blocks));
        HitResult wall = c.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.caster));
        Vec3 stop = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation().subtract(new Vec3(dir.x, 0, dir.z).normalize().scale(0.6));
        AABB box = c.caster.getBoundingBox().move(stop.subtract(from));
        if (!c.level.noCollision(c.caster, box)) return;
        c.caster.teleportTo(stop.x, c.caster.getY(), stop.z);
        c.level.sendParticles(ParticleTypes.PORTAL, stop.x, c.caster.getY() + 1, stop.z, 20, 0.3, 0.5, 0.3, 0.1);
    }

    /** Vanilla knockback holds a target that still stands on the ground to 0.4 upwards: a launch given just before must survive it. */
    private static void keepRising(LivingEntity target, double rising) {
        Vec3 v = target.getDeltaMovement();
        if (rising > 0.4 && v.y < rising) target.setDeltaMovement(v.x, rising, v.z);
    }

    /** Knockback away from (or, with {@code away} false, towards) the origin. */
    private static void push(LivingEntity target, Vec3 origin, double strength, boolean away) {
        if (strength <= 0) return;
        double dx = target.getX() - origin.x, dz = target.getZ() - origin.z;
        if (dx * dx + dz * dz < 1e-6) return;
        // LivingEntity.knockback moves the target against (x, z).
        double rising = target.getDeltaMovement().y;
        if (away) target.knockback(strength, -dx, -dz);
        else target.knockback(strength, dx, dz);
        keepRising(target, rising);
        target.hurtMarked = true;
    }

    /** Storm's own chain: extra targets near the one hit; each counts as a hit of the same effect (hit once). */
    private static void stormChain(Cast c, LivingEntity from, int count, double damage, double radius, String effectKey) {
        if (count <= 0 || damage <= 0 || radius <= 0) return;
        List<LivingEntity> near = c.level.getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(radius),
                e -> e != from && valid(c, e) && !ally(c, e) && clear(c, center(from), center(e)));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(from)));
        int n = 0;
        for (LivingEntity e : near) {
            if (n >= count) break;
            if (!harmAllowed(c, e) || !c.ledger.firstHit(effectKey, e.getUUID())) continue;
            addDamage(c, e, damage, "runemagic:storm");
            CastFxServer.affected(e);
            CastFxServer.link("runemagic:storm", true, center(from), center(e));
            n++;
        }
    }

    // ---- who is who ----

    /** Mob-type bonus: the largest factor among matching tags applies; x0 always wins; no matching tag: x1. */
    private static double mobBonus(LivingEntity target, String elementId) {
        double best = -1;
        for (RuneData.MobBonus b : RuneData.extras().bonuses()) {
            if (!target.getType().is(TagKey.create(Registries.ENTITY_TYPE, b.tag()))) continue;
            double f = b.multipliers().getOrDefault(elementId, 1.0);
            if (f == 0) return 0;
            best = Math.max(best, f);
        }
        return best < 0 ? 1 : best;
    }

    /** Caster, teammates, own tamed animals, villagers, iron golems, and all players when PvP is off. */
    static boolean ally(Cast c, LivingEntity e) {
        if (e == c.caster || c.caster.isAlliedTo(e)) return true;
        if (e instanceof Player) return !c.level.getServer().isPvpAllowed() || !c.caster.canHarmPlayer((Player) e);
        if (e instanceof TamableAnimal t && c.caster.getUUID().equals(t.getOwnerUUID())) return true;
        return e instanceof AbstractVillager || e instanceof IronGolem;
    }

    /** The PvP gate: against players the server decides, and a PvP multiplier of 0 turns all harm off. */
    static boolean harmAllowed(Cast c, LivingEntity target) {
        if (target == c.caster) return false;
        if (!pvp(c, target)) return true;
        Player p = (Player) target;
        return c.limits.pvpEffectsAllowed(c.caster.canHarmPlayer(p) && !p.getAbilities().invulnerable);
    }

    static boolean valid(Cast c, Entity e) {
        return valid(c.caster, e);
    }

    static boolean valid(ServerPlayer caster, Entity e) {
        return e != caster && e instanceof LivingEntity le && le.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
                && !(e instanceof Player && DeployerCasting.sparesPlayers(caster));
    }

    /** Caster and target are different players: PvP rules apply. */
    static boolean pvp(Cast c, LivingEntity target) {
        return target instanceof Player && target != c.caster;
    }

    static boolean clear(Cast c, Vec3 from, Vec3 to) {
        return c.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c.caster)).getType() == HitResult.Type.MISS;
    }

    static List<LivingEntity> targets(Reach r) {
        return r.hits().stream().map(Hit::target).toList();
    }

    static Vec3 center(Entity e) {
        return e.position().add(0, e.getBbHeight() / 2, 0);
    }

    private static double distanceToSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double len = ab.lengthSqr();
        double t = len < 1e-9 ? 0 : Mth.clamp(p.subtract(a).dot(ab) / len, 0, 1);
        return p.distanceTo(a.add(ab.scale(t)));
    }


    static ParticleOptions look(Spell.Effect e) {
        return e.elements().isEmpty() ? ParticleTypes.ENCHANT : particle(e.elements().get(0));
    }

    private static ParticleOptions particle(Spell.ElementEffect el) {
        boolean cw = el.polarity() == Direction.CW;
        return switch (path(el.elementId())) {
            case "fire" -> cw ? ParticleTypes.FLAME : ParticleTypes.SMOKE;
            case "frost" -> ParticleTypes.SNOWFLAKE;
            case "storm" -> ParticleTypes.ELECTRIC_SPARK;
            case "life" -> cw ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.DAMAGE_INDICATOR;
            case "earth" -> cw ? ParticleTypes.CRIT : ParticleTypes.WAX_ON;
            case "void" -> cw ? ParticleTypes.PORTAL : ParticleTypes.REVERSE_PORTAL;
            default -> ParticleTypes.ENCHANT;
        };
    }

    private static double stat(Map<String, Double> stats, String key) {
        return stats.getOrDefault(key, 0.0);
    }

    private static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }
}
