package com.runemagic.client.vfx;

/**
 * How each element looks, per polarity (docs/VFX.md section 5): colour ramps, the core and secondary sprites, the
 * after-layer, the ground glow and the polarity's motion. Shapes ask the look for layers; they never hard-code an
 * element.
 *
 * @param core       the main sprite of the shape body (flame tongues, shards, sparks...)
 * @param coreRamp   its ramp, birth to death
 * @param coreAdd    whether the core layer is additive (light) or translucent
 * @param spark      the secondary sprite (embers, motes, pebbles...)
 * @param sparkRamp  its ramp
 * @param sparkGravity per tick (embers fall, motes drift, pebbles drop)
 * @param after      the after-layer sprite (smoke, steam, dust), or null
 * @param afterRamp  its ramp
 * @param glow       ground glow colour, or -1 for none (Earth, Void)
 * @param glowAlpha  ground glow alpha
 * @param halo       additive halo colour on core sprites, or -1 for none
 * @param dark       drawn dark with a glowing rim only (Void)
 * @param inward     CCW reading: layers converge instead of leaving the source
 */
public record FxLook(VfxSprite core, int[] coreRamp, boolean coreAdd, VfxSprite spark, int[] sparkRamp,
                     double sparkGravity, VfxSprite after, int[] afterRamp, int glow, float glowAlpha, int halo,
                     boolean dark, boolean inward) {

    // Ramps, hot core to cool edge (section 5)
    static final int[] FIRE = {0xFFF6CF, 0xFFC247, 0xF2661B, 0x8C2A12};
    static final int[] FIRE_ASH = {0xFFB070, 0xC2603E, 0x6B6A72, 0x3A3A40};
    static final int[] EMBER = {0xFFF6CF, 0xFFC247, 0xF2661B};
    static final int[] SMOKE = {0x3B2A26, 0x55504C, 0x6E6C6A};
    static final int[] FROST = {0xFFFFFF, 0xD8F6FF, 0x8FD3F4, 0x4C86C6, 0x2B4A7A};
    static final int[] STEAM = {0xFFFFFF, 0xE6EEF2, 0xB8C2C8};
    static final int[] STORM = {0xFFFFFF, 0xEAF2FF, 0x9CC0FF, 0x6B5BE0, 0x2E2570};
    static final int[] EARTH = {0xF1D9A0, 0xC9A266, 0x8E6B43, 0x5A4630, 0x2F2820};
    static final int[] DUST = {0xC9A266, 0x8E7A5E, 0x6E6252};
    static final int[] HEAL = {0xFFFFFF, 0xF3FFC8, 0x9BE36A, 0x3FA34D};
    static final int[] HONEY = {0xFFE9A3, 0xF5B83D};
    static final int[] DRAIN = {0x8E1B3A, 0xB8435A, 0x7BC86A};
    static final int[] VOID = {0xFFFFFF, 0xD4B5FF, 0x7B3FD1, 0x2A0F4F, 0x0B0614};
    static final int[] VOID_BODY = {0x2A0F4F, 0x1A0830, 0x0B0614};
    static final int[] VOID_RIM = {0xD4B5FF, 0x7B3FD1};
    static final int[] NEUTRAL = {0xFFFFFF, 0xE7B957, 0xB3802F};

    private static final FxLook FIRE_CW = new FxLook(VfxTextures.FLAME_LICK, FIRE, true, VfxTextures.EMBER, EMBER,
            -0.02, VfxTextures.SMOKE_PUFF, SMOKE, 0xFF9A3C, 0.6f, 0xFFC247, false, false);
    private static final FxLook FIRE_CCW = new FxLook(VfxTextures.EMBER, FIRE_ASH, true, VfxTextures.SMOKE_PUFF,
            new int[]{0x8A8A90, 0x5A5A60}, -0.004, VfxTextures.SMOKE_PUFF, SMOKE, 0xFF9A3C, 0.25f, 0xC2603E, false, true);
    private static final FxLook FROST_CW = new FxLook(VfxTextures.ICE_SHARD, FROST, false, VfxTextures.FROST_MOTE,
            FROST, -0.004, VfxTextures.STEAM_PUFF, STEAM, 0x9FE2FF, 0.4f, 0xD8F6FF, false, false);
    private static final FxLook FROST_CCW = new FxLook(VfxTextures.FROST_MOTE, FROST, true, VfxTextures.ICE_SHARD,
            FROST, -0.01, VfxTextures.STEAM_PUFF, STEAM, 0x9FE2FF, 0.4f, 0xD8F6FF, false, true);
    private static final FxLook STORM_CW = new FxLook(VfxTextures.SPARK_STREAK, STORM, true, VfxTextures.FROST_MOTE,
            STORM, 0, null, null, 0xBFD4FF, 0.35f, 0x9CC0FF, false, false);
    private static final FxLook STORM_CCW = new FxLook(VfxTextures.SPARK_STREAK, STORM, true, VfxTextures.FROST_MOTE,
            STORM, 0, null, null, 0xBFD4FF, 0.35f, 0x9CC0FF, false, true);
    private static final FxLook EARTH_CW = new FxLook(VfxTextures.PEBBLE, EARTH, false, VfxTextures.PEBBLE, EARTH,
            -0.04, VfxTextures.SMOKE_PUFF, DUST, -1, 0, -1, false, false);
    private static final FxLook EARTH_CCW = new FxLook(VfxTextures.STONE_PLATE, new int[]{0xFFFFFF, 0xD8D0C0}, false,
            VfxTextures.PEBBLE, EARTH, -0.04, VfxTextures.SMOKE_PUFF, DUST, -1, 0, -1, false, true);
    private static final FxLook LIFE_CW = new FxLook(VfxTextures.LIFE_MOTE, HEAL, true, VfxTextures.LEAF, HEAL,
            -0.003, null, null, 0x9BE36A, 0.35f, 0xF5B83D, false, false);
    private static final FxLook LIFE_CCW = new FxLook(VfxTextures.LIFE_MOTE, DRAIN, true, VfxTextures.LIFE_MOTE, DRAIN,
            0, null, null, -1, 0, 0xB8435A, false, true);
    private static final FxLook VOID_CW = new FxLook(VfxTextures.VOID_SWIRL, VOID_BODY, false, VfxTextures.RIFT,
            VOID_RIM, 0, null, null, 0x0B0614, 0.35f, 0x7B3FD1, true, false);
    private static final FxLook VOID_CCW = new FxLook(VfxTextures.VOID_SWIRL, VOID_BODY, false, VfxTextures.RIFT,
            VOID_RIM, 0, null, null, 0x0B0614, 0.35f, 0x7B3FD1, true, true);
    /** Unknown (datapack) elements: brass sparks, so the shape still reads. */
    private static final FxLook OTHER = new FxLook(VfxTextures.EMBER, NEUTRAL, true, VfxTextures.EMBER, NEUTRAL,
            -0.01, null, null, -1, 0, 0xE7B957, false, false);

    /** An id without its namespace. */
    static String path(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    /** The look of an element id (any namespace) and polarity. */
    public static FxLook of(String elementId, boolean cw) {
        String path = elementId.substring(elementId.indexOf(':') + 1);
        return switch (path) {
            case "fire" -> cw ? FIRE_CW : FIRE_CCW;
            case "frost" -> cw ? FROST_CW : FROST_CCW;
            case "storm" -> cw ? STORM_CW : STORM_CCW;
            case "earth" -> cw ? EARTH_CW : EARTH_CCW;
            case "life" -> cw ? LIFE_CW : LIFE_CCW;
            case "void" -> cw ? VOID_CW : VOID_CCW;
            default -> OTHER;
        };
    }

    /** The colour most typical of the element, for tints (glyph ripple, mark pips, chain links). */
    public int tint() {
        if (dark) return VOID_RIM[0];
        return coreRamp.length > 1 ? coreRamp[1] : coreRamp[0];
    }
}
