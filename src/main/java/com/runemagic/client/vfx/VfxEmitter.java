package com.runemagic.client.vfx;

import java.util.function.IntPredicate;

/**
 * Spawns particles over time. Ticked by {@link VfxRenderer} before the particles. Runs in real time, so server-timed
 * schedules stay true; a purely decorative one sets {@link #decor} and follows {@link VfxClock}.
 */
public abstract class VfxEmitter {

    int age;
    /** Decoration only: follows the slow-beat clock. */
    public boolean decor;

    /** Called once per tick with the emitter's age (0 on the first tick); false once finished. */
    protected abstract boolean step(int age);

    /** A real-time emitter from a lambda: {@code step(age)} returns false once finished. */
    public static VfxEmitter of(IntPredicate step) {
        return new VfxEmitter() {
            @Override
            protected boolean step(int age) {
                return step.test(age);
            }
        };
    }

    /** As {@link #of}, on the decoration clock. */
    public static VfxEmitter decor(IntPredicate step) {
        VfxEmitter e = of(step);
        e.decor = true;
        return e;
    }

    /** Runs {@code r} once, {@code ticks} real ticks from now (0 = on the next renderer tick). */
    public static void later(int ticks, Runnable r) {
        VfxRenderer.add(of(once(ticks, r)));
    }

    /** Runs {@code r} once, after {@code ticks} ticks of the decoration clock. */
    public static void laterDecor(int ticks, Runnable r) {
        VfxRenderer.add(decor(once(ticks, r)));
    }

    private static IntPredicate once(int ticks, Runnable r) {
        return age -> {
            if (age < ticks) return true;
            r.run();
            return false;
        };
    }
}
