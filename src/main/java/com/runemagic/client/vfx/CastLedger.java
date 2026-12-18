package com.runemagic.client.vfx;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-cast state kept for impacts that land later (a barrage's shells, a trap, a delayed stage), by cast seed. Each
 * entry expires on its own, {@link #MAX_AGE} ticks after its cast; past {@link #MAX_ENTRIES} the oldest goes, never
 * the newest. No Minecraft types, so it is unit-tested.
 */
final class CastLedger<T> {

    /** A spectacle trap may fire long after its cast: one minute. */
    static final long MAX_AGE = 1200;
    static final int MAX_ENTRIES = 32;

    private static final class Entry<T> {
        final T value;
        final long born;
        int shown;

        Entry(T value, long born) {
            this.value = value;
            this.born = born;
        }
    }

    private final Map<Integer, Entry<T>> entries = new LinkedHashMap<>();

    /** A new cast at {@code now}; the oldest entries go if there are too many. */
    void put(int seed, T value, long now) {
        entries.remove(seed);
        entries.put(seed, new Entry<>(value, now));
        Iterator<Entry<T>> it = entries.values().iterator();
        while (entries.size() > MAX_ENTRIES && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    /** The cast's state, or null when unknown or expired. */
    T get(int seed) {
        Entry<T> e = entries.get(seed);
        return e == null ? null : e.value;
    }

    /** Counts one more impact shown for the cast and returns the count (1 for the first); 0 when unknown. */
    int shown(int seed) {
        Entry<T> e = entries.get(seed);
        return e == null ? 0 : ++e.shown;
    }

    /** Drops the entries older than {@link #MAX_AGE}. */
    void expire(long now) {
        entries.values().removeIf(e -> now - e.born > MAX_AGE);
    }

    int size() {
        return entries.size();
    }

    void clear() {
        entries.clear();
    }
}
