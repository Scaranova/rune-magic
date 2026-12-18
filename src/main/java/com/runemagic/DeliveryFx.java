package com.runemagic;

import com.runemagic.engine.Spell;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Visual hooks of the delivering wands, called on the server. The VFX layer (CastFx and its impact packets) installs a
 * {@link Listener}; without one nothing is sent. Cosmetic only: a listener must not change the game.
 */
public final class DeliveryFx {

    public enum Kind {
        /** A shell left the wand; {@code at} is its aim point. */
        SHELL_LAUNCH,
        /** A shell came down at {@code at} and its effect resolves there. */
        SHELL_IMPACT,
        /** A shell came down inside min_range. */
        SHELL_FIZZLE,
        /** An Artillery Strike barrage was called on {@code at}; its shells land later, each a SHELL_IMPACT. */
        BARRAGE_FLARE,
        BARRIER_UP,
        /** A barrier acted on a creature at {@code at}. */
        BARRIER_TOUCH,
        /** A barrier stopped a projectile at {@code at}. */
        BARRIER_BLOCK,
        BARRIER_DOWN,
        /** A charge was laid on the caster; {@code source} is the caster. */
        BLADE_CHARGE,
        /** A charge went off at {@code at}. */
        BLADE_DISCHARGE,
        DRONE_UP,
        /** The drone ({@code source}) fired at {@code at}. */
        DRONE_SHOT,
        DRONE_DOWN
    }

    @FunctionalInterface
    public interface Listener {
        /** @param effect the core effect concerned, or null when the event is about a whole cast */
        void on(Kind kind, Entity source, Vec3 at, Spell.Effect effect);
    }

    private static Listener listener = (kind, source, at, effect) -> {
    };

    private DeliveryFx() {
    }

    public static void listen(Listener l) {
        listener = l;
    }

    static void fire(Kind kind, Entity source, Vec3 at, Spell.Effect effect) {
        listener.on(kind, source, at, effect);
    }
}
