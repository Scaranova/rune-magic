package com.runemagic;

import com.runemagic.DeliveryFx.Kind;
import com.runemagic.SpellCaster.Cast;
import com.runemagic.SpellCaster.Hit;
import com.runemagic.SpellCaster.Reach;
import com.runemagic.engine.Spell;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How the core effects of a spell leave the wand when the wand does not cast directly: shells, barriers, melee charges
 * and a drone. Only the core stage is delivered; triggered stages run as on any wand. Every hit goes through
 * {@link SpellCaster}, so the cast's ledger, damage caps, PvP gate and reactions hold until its last part is gone.
 */
public final class Deliveries {

    static final Set<String> BUILT = Set.of("direct", "attend", "shell", "barrier", "imbue", "drone");

    private Deliveries() {
    }

    /** Sends the spell on its way; false if this wand casts directly. */
    static boolean start(Cast c, Spell.Stage spell) {
        Vec3 eye = c.caster.getEyePosition(), aim = c.caster.getLookAngle();
        switch (c.traits.delivery()) {
            case "shell" -> {
                // Spheres with Split fall as one barrage on the aimed spot; every other Shape flies as its own shell.
                List<Spell.Effect> barrage = Barrage.effects(spell);
                if (!barrage.isEmpty()) Barrage.start(c, barrage);
                for (Spell.Effect e : spell.effects()) {
                    if (Barrage.applies(e)) continue;
                    if (Zenith.applies(e)) Zenith.shells(c, e, eye, aim);
                    else ShellEntity.launch(c, e, eye, aim);
                }
            }
            case "barrier" -> {
                for (Spell.Effect e : spell.effects()) {
                    if (shape(e).equals("trap")) SpellCaster.resolve(c, e, eye, aim, null);
                    else BarrierEntity.raise(c, e, eye, aim);
                }
            }
            case "imbue" -> imbue(c, spell);
            case "drone" -> DroneEntity.launch(c, spell);
            default -> {
                return false;
            }
        }
        return true;
    }

    static String shape(Spell.Effect e) {
        return e.shapeId().substring(e.shapeId().indexOf(':') + 1);
    }

    /** Whether the caster can still own live parts of this cast. */
    static boolean present(Cast c) {
        return !c.caster.isRemoved() && c.caster.isAlive() && c.caster.serverLevel() == c.level;
    }

    static Reach only(LivingEntity target) {
        return new Reach(List.of(new Hit(target, 1)), SpellCaster.center(target));
    }

    // ---- imbue: charges waiting for a melee blow ----

    private record Charge(Cast cast, Spell.Effect effect, long expires) {
        boolean swing() {
            String s = shape(effect);
            return s.equals("line") || s.equals("cone");
        }

        boolean parry() {
            return shape(effect).equals("trap");
        }
    }

    // Keyed by the caster entity, not its UUID: a Deployer's fake player reports its owner's UUID.
    private static final Map<ServerPlayer, List<Charge>> CHARGES = new HashMap<>();
    /** Attack strength at the end of the previous tick: a swing resets the ticker before anyone can read it. */
    private static final Map<ServerPlayer, Float> STRENGTH = new HashMap<>();

    private static void imbue(Cast c, Spell.Stage spell) {
        List<Charge> charges = new ArrayList<>();
        long now = c.level.getGameTime();
        for (Spell.Effect e : spell.effects()) {
            double seconds = shape(e).equals("trap") ? e.stat("lifetime_seconds", 6) : e.stat("imbue_seconds", 8);
            charges.add(new Charge(c, e, now + Math.max(1, Math.round(seconds * 20))));
        }
        // Recasting replaces the charges left.
        CHARGES.put(c.caster, charges);
        DeliveryFx.fire(Kind.BLADE_CHARGE, c.caster, c.caster.position(), null);
    }

    /** Charges a player has waiting. */
    public static int charges(ServerPlayer player) {
        return CHARGES.getOrDefault(player, List.of()).size();
    }

    static void register(IEventBus bus) {
        bus.addListener(Deliveries::onDamage);
        bus.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p) tickCharges(p);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) forget(p);
        });
        bus.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) forget(p);
        });
        bus.addListener((ServerStoppedEvent e) -> {
            CHARGES.clear();
            STRENGTH.clear();
            DroneEntity.reset();
        });
    }

    private static void forget(ServerPlayer player) {
        CHARGES.remove(player);
        STRENGTH.remove(player);
    }

    /** Expires unused charges (OnExpiry fires) and releases Thrust and Sweep on a full-strength swing, hit or miss. */
    public static void tickCharges(ServerPlayer p) {
        List<Charge> charges = CHARGES.get(p);
        if (charges == null) return;
        boolean swung = p.swinging && p.swingTime <= 0 && STRENGTH.getOrDefault(p, 0f) >= 0.9f;
        STRENGTH.put(p, p.getAttackStrengthScale(0.5f));
        long now = p.level().getGameTime();
        List<Charge> done = new ArrayList<>();
        for (Charge ch : charges) {
            if (!present(ch.cast) || now >= ch.expires || (swung && ch.swing())) done.add(ch);
        }
        charges.removeAll(done);
        if (charges.isEmpty()) forget(p);
        for (Charge ch : done) {
            if (!present(ch.cast)) continue;
            if (now < ch.expires) {
                swing(ch.cast, p, ch.effect, 1);
                SpellCaster.repeat(ch.cast, ch.effect, (c, strength) -> {
                    if (!SpellCaster.silenced(p)) swing(c, p, ch.effect, strength);
                });
            } else {
                SpellCaster.expire(ch.cast, ch.effect, p.position(), p.getLookAngle());
            }
        }
    }

    private static void swing(Cast c, ServerPlayer p, Spell.Effect e, double strength) {
        Vec3 eye = p.getEyePosition();
        DeliveryFx.fire(Kind.BLADE_DISCHARGE, p, eye, e);
        SpellCaster.resolve(c, e, eye, p.getLookAngle(), Zenith.applies(e) ? new Zenith.FromAbove(null) : null, 1, strength);
    }

    /** The effect with only its OnExpiry triggers: what a charge or shell that never acted still does. */
    static Spell.Effect unused(Spell.Effect e) {
        return new Spell.Effect(e.cell(), e.shapeId(), e.rpm(), e.stats(), e.elements(),
                e.triggers().stream().filter(t -> t.type().equals("on_expiry")).toList());
    }

    private static void onDamage(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        var source = event.getSource();
        Entity direct = source.getDirectEntity();
        if (direct == null || direct != source.getEntity() || !(direct instanceof LivingEntity attacker)) return;
        if (source.is(DamageTypeTags.AVOIDS_GUARDIAN_THORNS) || source.is(DamageTypes.THORNS)) return;
        if (attacker instanceof ServerPlayer p && source.is(DamageTypes.PLAYER_ATTACK)) release(p, victim, false);
        if (victim instanceof ServerPlayer p && attacker != p) release(p, attacker, true);
    }

    /** A melee blow by the player (or, for Parry, against them): fires the charges waiting for it. */
    private static void release(ServerPlayer p, LivingEntity other, boolean parry) {
        List<Charge> charges = CHARGES.get(p);
        if (charges == null) return;
        List<Charge> fire = charges.stream().filter(ch -> !ch.swing() && ch.parry() == parry).toList();
        if (fire.isEmpty()) return;
        charges.removeAll(fire);
        if (charges.isEmpty()) forget(p);
        for (Charge ch : fire) {
            Cast c = ch.cast;
            // Next tick: the blow itself finishes first, and no damage is dealt from inside a damage event.
            SpellCaster.later(c, 1, () -> {
                if (!present(c)) return;
                strike(c, p, ch.effect, other, 1);
                SpellCaster.repeat(c, ch.effect, (b, strength) -> {
                    // the blow goes on ringing in the one it struck, as long as they stay close
                    if (other.isAlive() && other.level() == p.level() && other.distanceTo(p) <= ECHO_REACH && !SpellCaster.silenced(p))
                        strike(b, p, ch.effect, other, strength);
                });
            });
        }
    }

    /** How far from the bearer the beats of a charged blow still reach its victim. */
    private static final double ECHO_REACH = 8;

    private static void strike(Cast c, ServerPlayer p, Spell.Effect e, LivingEntity other, double strength) {
        Vec3 at = SpellCaster.center(other), aim = p.getLookAngle();
        DeliveryFx.fire(Kind.BLADE_DISCHARGE, p, at, e);
        if (Zenith.applies(e)) {
            // from above onto the creature the blow was traded with
            SpellCaster.resolve(c, e, p.getEyePosition(), aim, new Zenith.FromAbove(at, other), 1, strength);
            return;
        }
        switch (shape(e)) {
            case "sphere" -> SpellCaster.resolve(c, e, at, aim, null, 1, strength);
            case "chain" -> SpellCaster.resolve(c, e, at, aim,
                    (o, d) -> SpellCaster.chainFrom(c, e, only(other), SpellCaster.look(e), false), 1, strength);
            default -> SpellCaster.resolve(c, e, at, aim, (o, d) -> only(other), 1, strength);
        }
    }
}
