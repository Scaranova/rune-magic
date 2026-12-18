package com.runemagic;

import com.runemagic.SpellCaster.Cast;
import com.runemagic.engine.CrowdControl;
import com.runemagic.engine.Spell;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Uplift modifier: a clockwise Uplift gives its effect an {@code uplift} stat (vertical velocity, blocks
 * per tick) that launches everything the effect hits; counter-clockwise it gives {@code slam}, which drives airborne
 * targets down. It works on every shape and delivery because it is applied where an effect's hits are applied. With no
 * Uplift, nothing is launched. Entities only; bosses and allies are never moved. Players face the whole consequence:
 * <ul>
 *   <li>they are launched like mobs; the old cap ({@link #MAX_FALL} blocks) is behind the server option
 *       {@code upliftPlayerHeightCap}, off by default;</li>
 *   <li>diminishing returns (as roots) always apply: the second launch within the window is half, the third cancelled;</li>
 *   <li>the fall is ordinary vanilla fall damage. With {@code displacementFallUnderCaps} on, the landing goes through
 *       the cast's damage ledger instead (wand cap, PvP multiplier, 12 HP PvP cap).</li>
 * </ul>
 * Clockwise, Uplift also deals its {@code impact} damage to what it launches, through the cast's ledger (all
 * the caps); in full when it is the effect's main rune (see {@code SpellCompiler.UPLIFT_MAIN}). A massive cast launches
 * higher ({@code massive_lift}) and hits harder ({@code massive_impact}).
 */
public final class Uplift {

    /** Most blocks a launched player rises (and so falls). */
    public static final double MAX_FALL = 4;
    /** Highest vertical velocity a launch may give a player: it peaks at {@link #MAX_FALL} blocks. */
    public static final double PLAYER_MAX_SPEED = speedForHeight(MAX_FALL);
    /** How long a launched creature's landing is still the cast's (ticks). */
    static final int MARK_TICKS = 200;

    private record Mark(Cast cast, long until, boolean player) {
    }

    private static final Map<UUID, Mark> MARKS = new HashMap<>();
    /** Between two launches of a creature by the beats of one Escapement. */
    private static final int RELAUNCH_TICKS = 30;
    private static CrowdControl returns;
    private static long window = -1;

    private Uplift() {
    }

    /** Height a body launched upwards at {@code v} reaches, with the game's gravity (0.08) and drag (0.98). */
    public static double heightOf(double v) {
        double y = 0;
        for (double vel = v; vel > 0; vel = (vel - 0.08) * 0.98) y += vel;
        return y;
    }

    private static double speedForHeight(double blocks) {
        double lo = 0, hi = 3;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            if (heightOf(mid) > blocks) hi = mid;
            else lo = mid;
        }
        return lo;
    }

    /** Fall damage a fall of {@code blocks} deals in vanilla (before armour and effects). */
    static double fallDamage(double blocks, double multiplier) {
        return Math.max(0, Math.ceil(blocks - 3.0) * multiplier);
    }

    public static void reset() {
        MARKS.clear();
        returns = null;
        window = -1;
    }

    static void tick(long now) {
        if (!MARKS.isEmpty()) MARKS.values().removeIf(m -> m.until <= now);
        if (returns != null) returns.prune(now);
    }

    private static void ensure() {
        long w = Config.ROOT_WINDOW_SECONDS.get() * 20L;
        if (returns == null || w != window) {
            returns = new CrowdControl(w);
            window = w;
        }
    }

    /** Launches (or slams) one target of an effect that carries Uplift; does nothing without it. */
    static void apply(Cast c, Spell.Effect effect, LivingEntity target, double strength) {
        double up = effect.stat("uplift", 0), slam = effect.stat("slam", 0);
        if (up <= 0 && slam <= 0) return;
        if (target == c.caster || SpellCaster.ally(c, target) || !SpellCaster.harmAllowed(c, target)) return;
        // the uppercut's own damage, through the cast's ledger like any damage: wand cap, PvP multiplier and
        // cap. It is not crowd control: diminishing returns shorten the launch, not the hit, and a boss takes it too.
        double impact = effect.stat("impact", 0) * strength * (c.massive ? effect.stat("massive_impact", 1) : 1);
        if (impact > 0) SpellCaster.addDamage(c, target, impact, "runemagic:uplift");
        if (target.getType().is(SpellCaster.BOSSES)) return;
        if (up > 0) up = launch(c, effect);
        ensure();
        long now = c.level.getGameTime();
        if (up > 0) {
            // a hammering spell does not keep anyone in the air: it hits at every beat, but throws again only after a while
            Long last = c.launched.get(target.getUUID());
            if (c.beat > 0 && last != null && now - last < RELAUNCH_TICKS) return;
            c.launched.put(target.getUUID(), now);
        }
        boolean player = target instanceof Player;
        Vec3 m = target.getDeltaMovement();
        double y = m.y;
        if (up > 0) {
            double v = up;
            if (player) {
                // crowd control against players: the second launch within the window is half, the third is cancelled
                v = returns.root(target.getUUID(), (int) Math.round(v * 1000), now) / 1000.0;
                if (Config.UPLIFT_PLAYER_HEIGHT_CAP.get()) v = Math.min(v, PLAYER_MAX_SPEED);
            }
            if (v <= 0) return;
            // thrown again in the air it adds up; standing, the stronger of the two counts
            y = target.onGround() ? Math.max(m.y, v) : Math.max(0, m.y) + v;
            if (player && Config.UPLIFT_PLAYER_HEIGHT_CAP.get()) y = Math.min(y, PLAYER_MAX_SPEED);
        }
        if (slam > 0) {
            if (target.onGround()) return;
            double v = slam;
            if (player) {
                v = returns.root(target.getUUID(), (int) Math.round(v * 1000), now) / 1000.0;
                if (v <= 0) return;
            }
            y = Math.min(y, -v);
        }
        target.setDeltaMovement(m.x, y, m.z);
        target.hurtMarked = true;
        target.fallDistance = 0;
        if (Config.DISPLACEMENT_FALL_UNDER_CAPS.get()) MARKS.put(target.getUUID(), new Mark(c, now + MARK_TICKS, player));
        else MARKS.remove(target.getUUID());
    }

    /** The fall after another displacement of a cast (a Gravity Well's lift) is the cast's too, under the same option. */
    static void mark(Cast c, LivingEntity target) {
        if (Config.DISPLACEMENT_FALL_UNDER_CAPS.get())
            MARKS.put(target.getUUID(), new Mark(c, c.level.getGameTime() + MARK_TICKS, target instanceof Player));
    }

    /** An effect's launch speed in this cast: a massive cast launches higher (the rune's massive_lift), within the limit. */
    static double launch(Cast c, Spell.Effect effect) {
        double up = effect.stat("uplift", 0);
        return c.massive ? limit("uplift", up * effect.stat("massive_lift", 1)) : up;
    }

    private static double limit(String stat, double v) {
        var reg = RuneData.server();
        if (reg != null) return reg.rules().limit(stat, v);
        Double l = com.runemagic.engine.SpellRules.DEFAULT_LIMITS.get(stat);
        return l == null ? v : Math.min(l, v);
    }

    /** Whether Uplift is the main rune of this effect (as many clockwise Uplift as element runes, or more). */
    public static boolean main(Spell.Effect effect) {
        return effect.stat(com.runemagic.engine.SpellCompiler.UPLIFT_MAIN, 0) > 0;
    }

    /** The landing of a launched creature: vanilla's fall damage is replaced by the same damage through the cast's ledger. */
    public static void onFall(LivingFallEvent event) {
        LivingEntity e = event.getEntity();
        Mark m = MARKS.get(e.getUUID());
        if (m == null) return;
        MARKS.remove(e.getUUID());
        if (m.until <= e.level().getGameTime()) return;
        double dmg = fallDamage(event.getDistance(), event.getDamageMultiplier());
        if (m.player && Config.UPLIFT_PLAYER_HEIGHT_CAP.get()) dmg = Math.min(dmg, fallDamage(MAX_FALL, 1));
        event.setCanceled(true);
        if (dmg > 0 && e.isAlive()) {
            SpellCaster.addDamage(m.cast, e, dmg, TrainingDummyEntity.FALL);
            SpellCaster.flush(m.cast);
        }
    }
}
