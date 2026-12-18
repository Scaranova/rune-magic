package com.runemagic.vfx;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One resolved effect as the client needs it (docs/VFX.md section 2): the shape with its compiled stats and the
 * elements riding on it. Ids keep their namespace.
 *
 * @param rpm the shape rune's speed (trail length, beam teeth, pitch)
 */
public record FxEffect(String shape, float rpm, Map<String, Double> stats, List<Element> elements) {

    static final int MAX_ELEMENTS = 16, MAX_STATS = 32;
    /** Added to the stats of an effect with an AfterDelay trigger: its delay in ticks, for the countdown ring. */
    public static final String DELAY_STAT = "fx_delay_ticks";
    /** Added to the stats of an effect that starts an Escapement where it lands: how many beats, and ticks between two. */
    public static final String CLOCK_STAT = "fx_clock", CLOCK_TICKS_STAT = "fx_clock_ticks";
    /** The "shape" of the event that starts a clock wheel. */
    public static final String CLOCK_SHAPE = "runemagic:clock";
    /** On every impact of a beat: which one it is, from 1, and of how many. */
    public static final String BEAT_STAT = "fx_beat", BEATS_STAT = "fx_beats";
    /** What the cast's Power runes give ({@link BlastForce#ofRunes}), on every impact of it; absent for none. Looks only. */
    public static final String FORCE_STAT = "fx_force";

    /** An element on an effect: id, polarity (true = clockwise), stacked runes and the element's own stats. */
    public record Element(String id, boolean cw, int count, float rpm, Map<String, Double> stats) {
        public double stat(String key, double fallback) {
            return stats.getOrDefault(key, fallback);
        }
    }

    public double stat(String key, double fallback) {
        return stats.getOrDefault(key, fallback);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(shape, 128);
        buf.writeFloat(rpm);
        writeStats(buf, stats);
        // clamped like every list here: read() rejects more, and a datapack can add elements
        int m = Math.min(elements.size(), MAX_ELEMENTS);
        buf.writeVarInt(m);
        for (Element el : elements.subList(0, m)) {
            buf.writeUtf(el.id(), 128);
            buf.writeBoolean(el.cw());
            buf.writeVarInt(el.count());
            buf.writeFloat(el.rpm());
            writeStats(buf, el.stats());
        }
    }

    public static FxEffect read(FriendlyByteBuf buf) {
        String shape = buf.readUtf(128);
        float rpm = buf.readFloat();
        Map<String, Double> stats = readStats(buf);
        int m = bounded(buf.readVarInt(), MAX_ELEMENTS);
        List<Element> elements = new ArrayList<>(m);
        for (int j = 0; j < m; j++) {
            elements.add(new Element(buf.readUtf(128), buf.readBoolean(), buf.readVarInt(), buf.readFloat(), readStats(buf)));
        }
        return new FxEffect(shape, rpm, stats, elements);
    }

    static void writeStats(FriendlyByteBuf buf, Map<String, Double> stats) {
        buf.writeVarInt(Math.min(stats.size(), MAX_STATS));
        int n = 0;
        for (var e : stats.entrySet()) {
            if (n++ >= MAX_STATS) break;
            buf.writeUtf(e.getKey(), 64);
            buf.writeFloat(e.getValue().floatValue());
        }
    }

    static Map<String, Double> readStats(FriendlyByteBuf buf) {
        int s = bounded(buf.readVarInt(), MAX_STATS);
        Map<String, Double> stats = new LinkedHashMap<>();
        for (int j = 0; j < s; j++) stats.put(buf.readUtf(64), (double) buf.readFloat());
        return stats;
    }

    static int bounded(int n, int max) {
        if (n < 0 || n > max) throw new IllegalArgumentException("runemagic fx: " + n + " > " + max);
        return n;
    }
}
