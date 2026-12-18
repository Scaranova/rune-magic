package com.runemagic;

import com.runemagic.SpellCaster.Cast;
import com.runemagic.SpellCaster.Reach;
import com.runemagic.cinematic.CinematicServer;
import com.runemagic.engine.CrowdControl;
import com.runemagic.engine.Direction;
import com.runemagic.engine.Spell;
import com.runemagic.vfx.CastFx;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.FxWell;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Gravity Well modifier: where its effect lands, a well opens and drags every enemy within {@code well_radius} to one
 * point for {@code well_seconds}. Both directions gather. Clockwise it is short and violent and ends in an implosion that
 * deals {@code crush} damage to whoever is at its heart, through the cast's ledger (all the caps); counter-clockwise it
 * pulls more gently and holds much longer. Entities only. As with Uplift, allies, the caster and bosses are never moved,
 * walls block the pull, and against players the pull has diminishing returns (second well within the window half as long,
 * third none).
 */
final class GravityWell {

    static final String ID = "runemagic:gravity_well";
    /** Most wells one cast opens (shells and split copies each have a landing point). */
    private static final int MAX_WELLS = 4;
    /** Most wells one caster keeps open, and most creatures one well drags in a tick (the nearest; cramming starts at 24). */
    private static final int MAX_LIVE = 8, MAX_DRAGGED = 20;
    /** Sight checks one well makes in a tick. */
    private static final int MAX_LOOKS = 40;
    /** When each caster's open wells close. */
    private static final Map<UUID, List<Long>> LIVE = new HashMap<>();
    /** How near the heart the implosion reaches. */
    static final double CRUSH_RADIUS = 2.5;
    /** What a massive cast adds. */
    private static final double MASSIVE_RADIUS = 1.25;

    private static CrowdControl returns;
    private static long window = -1;

    private GravityWell() {
    }

    private static final class Well {
        Vec3 at;
        double radius, pull, crush;
        int left;
        /** Until when each player it caught is still pulled. */
        final Map<UUID, Long> players = new HashMap<>();
    }

    static void reset() {
        LIVE.clear();
        returns = null;
        window = -1;
    }

    static void tick(long now) {
        LIVE.values().removeIf(l -> {
            l.removeIf(end -> end <= now);
            return l.isEmpty();
        });
        if (returns != null) returns.prune(now);
    }

    private static CrowdControl returns() {
        long w = Config.ROOT_WINDOW_SECONDS.get() * 20L;
        if (returns == null || w != window) {
            returns = new CrowdControl(w);
            window = w;
        }
        return returns;
    }

    /** Opens the well of an effect that has just landed; nothing without the rune, or for an echo. */
    static void open(Cast c, Spell.Effect e, Reach reach, Vec3 dir, double strength, boolean echo) {
        double radius = e.stat("well_radius", 0);
        // an Escapement's well opens on its first beat only
        if (echo || c.beat > 1 || radius <= 0 || c.wells.size() >= MAX_WELLS) return;
        Vec3 at = heart(c, e, reach, dir);
        // one well per place: the copies of a Split that meet on one target share it
        for (Vec3 w : c.wells) if (w.distanceTo(at) < radius / 2) return;
        List<Long> live = LIVE.computeIfAbsent(c.caster.getUUID(), k -> new ArrayList<>());
        if (live.size() >= MAX_LIVE) return;
        c.wells.add(at);
        Well w = new Well();
        w.at = at;
        w.radius = c.massive ? radius * MASSIVE_RADIUS : radius;
        w.pull = e.stat("well_pull", 0.4);
        w.crush = e.stat("crush", 0) * strength;
        w.left = (int) Math.max(5, Math.round(e.stat("well_seconds", 1) * 20));
        live.add(c.level.getGameTime() + w.left);
        boolean element = !e.elements().isEmpty();
        CastFxServer.broadcast(c.level, at, c.massive, new FxWell(c.caster.getId(), at, (float) w.radius, w.left, w.crush > 0,
                element ? e.elements().get(0).elementId() : "", element && e.elements().get(0).polarity() == Direction.CW,
                c.massive ? CastFx.MASSIVE : CastFxServer.currentScale(), CastFxServer.currentForce()), true);
        step(c, w);
    }

    /** Among the enemies it hit, or where it landed; a block above the ground, where bodies are. */
    private static Vec3 heart(Cast c, Spell.Effect e, Reach reach, Vec3 dir) {
        String shape = Deliveries.shape(e);
        Vec3 at = reach.end();
        List<Vec3> hit = reach.hits().stream().map(SpellCaster.Hit::target).filter(t -> !SpellCaster.ally(c, t))
                .map(SpellCaster::center).toList();
        if (!hit.isEmpty() && !shape.equals("sphere") && !shape.equals("trap") && !shape.equals("pillar")) {
            Vec3 sum = Vec3.ZERO;
            for (Vec3 h : hit) sum = sum.add(h);
            at = sum.scale(1.0 / hit.size());
            if (!SpellCaster.clear(c, hit.get(0), at)) at = hit.get(0);
        } else if (dir.lengthSqr() > 1e-6) {
            // off the block it stopped on
            at = at.subtract(dir.normalize().scale(0.3));
        }
        HitResult floor = c.level.clip(new ClipContext(at.add(0, 0.1, 0), at.add(0, -1, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, c.caster));
        if (floor.getType() == HitResult.Type.MISS) return at;
        Vec3 up = floor.getLocation().add(0, 1, 0);
        return SpellCaster.clear(c, floor.getLocation().add(0, 0.05, 0), up) ? up : at;
    }

    private static void step(Cast c, Well w) {
        boolean end = w.left-- <= 0;
        double reach = end ? Math.min(w.radius, CRUSH_RADIUS) : w.radius;
        long now = c.level.getGameTime();
        List<LivingEntity> near = new ArrayList<>(c.level.getEntitiesOfClass(LivingEntity.class, new AABB(w.at, w.at).inflate(reach + 1),
                x -> SpellCaster.valid(c, x) && !SpellCaster.ally(c, x) && SpellCaster.harmAllowed(c, x)
                        && SpellCaster.center(x).distanceTo(w.at) <= reach));
        near.sort(Comparator.comparingDouble(x -> SpellCaster.center(x).distanceToSqr(w.at)));
        int looks = 0, dragged = 0;
        for (LivingEntity t : near) {
            if (!end && (looks++ >= MAX_LOOKS || dragged >= MAX_DRAGGED)) break;
            Vec3 d = w.at.subtract(SpellCaster.center(t));
            if (!SpellCaster.clear(c, w.at, SpellCaster.center(t))) continue;
            if (end) {
                SpellCaster.addDamage(c, t, w.crush, ID);
                CastFxServer.affected(t);
                continue;
            }
            if (t.getType().is(SpellCaster.BOSSES)) continue;
            if (t instanceof Player p) {
                if (!w.players.containsKey(t.getUUID())) CinematicServer.tag(c.caster, p);
                long until = w.players.computeIfAbsent(t.getUUID(), k -> now + returns().root(k,
                        (int) Math.round(c.limits.pvpDuration(w.left, true)), now));
                if (now >= until) continue;
            }
            drag(c, t, d, w);
            dragged++;
        }
        if (!end) SpellCaster.later(c, 1, () -> step(c, w));
    }

    /** Steers a body toward the heart: faster the nearer it is, settling there instead of shooting through. */
    private static void drag(Cast c, LivingEntity t, Vec3 d, Well w) {
        double dist = d.length();
        double speed = Math.min(dist * 0.5, w.pull * (0.45 + 0.55 * (1 - dist / w.radius)));
        Vec3 want = dist < 1e-3 ? Vec3.ZERO : d.scale(speed / dist), m = t.getDeltaMovement();
        // something launching it (Uplift) or slamming it keeps its vertical say
        double y = Math.abs(m.y) > 0.45 || t.onGround() && d.y < 0.6 ? m.y : Mth.clamp(want.y, -0.3, 0.35) + 0.08;
        // the server option that limits launches: a player is gathered, not lifted
        if (t instanceof Player && Config.UPLIFT_PLAYER_HEIGHT_CAP.get()) y = Math.min(y, m.y);
        t.setDeltaMovement(Mth.lerp(0.6, m.x, want.x), y, Mth.lerp(0.6, m.z, want.z));
        if (y > 0) t.fallDistance = 0;
        if (y > 0 && !t.onGround()) Uplift.mark(c, t);
        t.hurtMarked = true;
    }
}
