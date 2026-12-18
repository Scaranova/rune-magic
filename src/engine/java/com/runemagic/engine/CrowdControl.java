package com.runemagic.engine;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Diminishing crowd control, per target: within the window (10 s) after an application, the second lasts half as long
 * and the third is cancelled. Cancelled ones are not recorded, so the target recovers once the window passes. Use one
 * instance per kind (roots, slows against players).
 */
public final class CrowdControl {

    private final long windowTicks;
    private final Map<UUID, Deque<Long>> roots = new HashMap<>();

    public CrowdControl(long windowTicks) {
        this.windowTicks = windowTicks;
    }

    /** Root duration in ticks actually applied at game time {@code now}, and recorded; 0 if cancelled. */
    public int root(UUID target, int ticks, long now) {
        Deque<Long> times = roots.computeIfAbsent(target, k -> new ArrayDeque<>());
        times.removeIf(t -> t > now); // recorded in a later game time (another world): forget it
        while (!times.isEmpty() && now - times.peekFirst() >= windowTicks) times.pollFirst();
        int applied = switch (times.size()) {
            case 0 -> ticks;
            case 1 -> ticks / 2;
            default -> 0;
        };
        if (applied > 0) times.addLast(now);
        if (times.isEmpty()) roots.remove(target);
        return applied;
    }

    /** Drops expired entries; call now and then to keep the map small. */
    public void prune(long now) {
        roots.values().forEach(t -> {
            t.removeIf(x -> x > now);
            while (!t.isEmpty() && now - t.peekFirst() >= windowTicks) t.pollFirst();
        });
        roots.values().removeIf(Deque::isEmpty);
    }
}
