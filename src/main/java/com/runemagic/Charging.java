package com.runemagic;

import com.runemagic.engine.CompileResult;
import com.runemagic.engine.Direction;
import com.runemagic.engine.Grid;
import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.Spell;
import com.runemagic.engine.WandSpec;
import com.runemagic.vfx.CastFxServer;
import com.runemagic.vfx.ChargeFx;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;

/**
 * Casts that are charging. The server counts its own ticks, says when a charge is ready, and tells the
 * players near by. A player then launches by letting go, whenever they like; a Deployer fires as soon as it is ready.
 */
public final class Charging {

    private static final class Charge {
        long start;
        int ticks;
        ChargeFx fx;
        BooleanSupplier held;
        BooleanSupplier atReady;
        boolean ready;
    }

    /** How often a ready charge is told again, for players who have come near since. */
    private static final int REMIND_TICKS = 30;

    private static final Map<ServerPlayer, Charge> ACTIVE = new LinkedHashMap<>();

    private Charging() {
    }

    /**
     * Starts a charge.
     *
     * @param held    whether the caster still holds it; once false the charge ends
     * @param atReady for a Deployer: the cast, run when ready (false if nothing was cast); null for a player
     */
    static void start(ServerPlayer caster, RuneRegistry reg, WandSpec wand, Grid grid, CompileResult result, int ticks,
                      BooleanSupplier held, BooleanSupplier atReady) {
        Charge c = new Charge();
        c.start = caster.serverLevel().getGameTime();
        c.ticks = ticks;
        c.fx = describe(caster, reg, wand, grid, result, ticks);
        c.held = held;
        c.atReady = atReady;
        ACTIVE.put(caster, c);
        send(caster, c, ChargeFx.START);
    }

    static boolean charging(ServerPlayer caster) {
        return ACTIVE.containsKey(caster);
    }

    /**
     * The caster lets go: {@code cast} runs, with the ticks the charge was for, only if it is ready. The players near
     * by are told when nothing was cast.
     */
    static boolean release(ServerPlayer caster, IntPredicate cast) {
        Charge c = ACTIVE.remove(caster);
        if (c == null) return false;
        boolean done = caster.serverLevel().getGameTime() - c.start >= c.ticks && cast.test(c.ticks);
        if (!done) send(caster, c, ChargeFx.CANCEL);
        return done;
    }

    static void cancel(ServerPlayer caster) {
        Charge c = ACTIVE.remove(caster);
        if (c != null) send(caster, c, ChargeFx.CANCEL);
    }

    static void tick() {
        if (ACTIVE.isEmpty()) return;
        for (Map.Entry<ServerPlayer, Charge> e : new ArrayList<>(ACTIVE.entrySet())) {
            ServerPlayer caster = e.getKey();
            Charge c = e.getValue();
            if (ACTIVE.get(caster) != c) continue;
            if (!c.held.getAsBoolean()) {
                cancel(caster);
            } else if (!c.ready && caster.serverLevel().getGameTime() - c.start >= c.ticks) {
                c.ready = true;
                announce(caster, c);
                if (c.atReady != null) {
                    ACTIVE.remove(caster);
                    if (!c.atReady.getAsBoolean()) send(caster, c, ChargeFx.CANCEL);
                }
            } else if (c.ready && (caster.serverLevel().getGameTime() - c.start - c.ticks) % REMIND_TICKS == 0) {
                send(caster, c, ChargeFx.READY);
            }
        }
    }

    static void reset() {
        ACTIVE.clear();
    }

    /** Ready: the packet for the effects (the wand's circle bursts into rays) and a chime everyone near hears. */
    private static void announce(ServerPlayer caster, Charge c) {
        send(caster, c, ChargeFx.READY);
        Vec3 eye = caster.getEyePosition();
        caster.serverLevel().playSound(null, eye.x, eye.y, eye.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                1.4f, 0.8f + c.fx.power() * 0.6f);
    }

    private static void send(ServerPlayer caster, Charge c, int phase) {
        ChargeFx fx = c.fx.at(phase, caster.getEyePosition(), caster.getLookAngle());
        // a cancel always goes: a charge must never stay drawn
        CastFxServer.broadcast(caster.serverLevel(), fx.origin(), (fx.flags() & ChargeFx.MASSIVE) != 0, fx, phase != ChargeFx.CANCEL);
    }

    private static ChargeFx describe(ServerPlayer caster, RuneRegistry reg, WandSpec wand, Grid grid,
                                     CompileResult result, int ticks) {
        String template = RuneData.massiveTemplate(RuneData.extras(), wand.id(), grid);
        boolean massive = template != null || reg.rules().isMassive(result.stress(), result.capacity());
        int flags = massive ? ChargeFx.MASSIVE : 0;
        if (reg.rules().isOvercharged(result.stress(), result.capacity())) flags |= ChargeFx.OVERCHARGE;
        Spell.Effect main = null;
        Spell.ElementEffect element = null;
        // stage by stage from the core: the main element is the strongest one of the first stage that has any
        List<Spell.Stage> stages = List.of(result.spell());
        while (!stages.isEmpty()) {
            List<Spell.Stage> next = new ArrayList<>();
            boolean found = element != null;
            for (Spell.Stage stage : stages) {
                for (Spell.Effect effect : stage.effects()) {
                    if (effect.stat("uplift", 0) > 0 || effect.stat("slam", 0) > 0) flags |= ChargeFx.UPLIFT;
                    if (effect.stat("zenith_height", 0) > 0) flags |= ChargeFx.ZENITH;
                    if (effect.stat(com.runemagic.engine.Escapement.BEATS, 0) > 0) flags |= ChargeFx.TRIGGER;
                    if (effect.stat("well_radius", 0) > 0) flags |= ChargeFx.WELL;
                    for (Spell.ElementEffect x : effect.elements()) {
                        if (!found && (element == null || x.strength() > element.strength())) {
                            element = x;
                            main = effect;
                        }
                    }
                    for (Spell.Trigger t : effect.triggers()) {
                        flags |= ChargeFx.TRIGGER;
                        if (t.stage() != null) next.add(t.stage());
                    }
                }
            }
            stages = next;
        }
        if (main == null && !result.spell().effects().isEmpty()) main = result.spell().effects().get(0);
        return new ChargeFx(caster.getId(), ChargeFx.START, ticks,
                (float) reg.rules().castTime().power(result.stress(), massive),
                element == null ? "" : element.elementId(), main == null ? "" : main.shapeId(), wand.traits().delivery(),
                caster.getEyePosition(), caster.getLookAngle(),
                element != null && element.polarity() == Direction.CW, flags, template == null ? "" : template);
    }
}
