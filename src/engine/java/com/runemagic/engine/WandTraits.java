package com.runemagic.engine;

import java.util.Map;

/**
 * How a wand delivers its spells (docs/WANDS.md). Missing keys mean the plain wand.
 *
 * @param material        glyph material, {@code andesite} or {@code brass}
 * @param delivery        {@code direct}, {@code shell}, {@code barrier}, {@code imbue}, {@code attend}, {@code drone}
 * @param coreStageOnly   {@code applies_to: core_stage}: only the core's effects get the shape readings
 * @param friendlyFire    false: harm skips allies, help skips everyone else
 * @param includeCaster   a Shape that covers the caster also affects the caster
 * @param shareShield     Earth CCW shields every ally it reaches
 * @param deliveryStats   stats added to every Shape, at that Shape's RPM
 * @param deliveryScales  delivery stat -> modifier stat whose multiplier it shares (Range lengthens throw_range)
 * @param elementMultiply factor on element stats, in every stage
 * @param shapeMultiply   shape id -> factors on its own stats
 * @param shapeStats      shape id -> stats added (or replacing a delivery stat)
 * @param shapeText       shape id -> tooltip line
 * @param castTimeMult    factor on the charge time ({@code cast_time_mult}): below 1 is quicker
 */
public record WandTraits(String material, String delivery, boolean coreStageOnly, boolean friendlyFire,
                         boolean includeCaster, boolean shareShield, Map<String, StatCurve> deliveryStats,
                         Map<String, String> deliveryScales, Map<String, Double> elementMultiply,
                         Map<String, Map<String, Double>> shapeMultiply, Map<String, Map<String, StatCurve>> shapeStats,
                         Map<String, String> shapeText, String summary, double castTimeMult) {

    public static final WandTraits PLAIN = new WandTraits("andesite", "direct", false, true, false, false, Map.of(),
            Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), "", 1);

    public WandTraits {
        deliveryStats = Map.copyOf(deliveryStats);
        deliveryScales = Map.copyOf(deliveryScales);
        elementMultiply = Map.copyOf(elementMultiply);
        shapeMultiply = Map.copyOf(shapeMultiply);
        shapeStats = Map.copyOf(shapeStats);
        shapeText = Map.copyOf(shapeText);
        summary = summary == null ? "" : summary;
        if (!(castTimeMult > 0)) throw new IllegalArgumentException("cast_time_mult must be positive");
    }

    /** Whether compiling needs a derived registry at all. */
    public boolean changesStats() {
        return !deliveryStats.isEmpty() || !elementMultiply.isEmpty() || !shapeMultiply.isEmpty() || !shapeStats.isEmpty();
    }
}
