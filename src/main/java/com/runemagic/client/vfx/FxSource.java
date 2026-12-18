package com.runemagic.client.vfx;

/**
 * Whose cast a screen filter or a camera shake comes from, so the filters can apply strength and fairness itself.
 *
 * @param caster entity id of the caster
 * @param tier   0 small, 1 medium, 2 massive, 3 set piece
 * @param safe   the server's shake flag, or true when the viewer is the caster: false for players the caster could
 *               harm, whose screen filters are kept short
 * @param force  what the cast's Power runes give ({@link com.runemagic.vfx.BlastForce}), 0 to 1: it lifts the filters toward the next sizes
 */
public record FxSource(int caster, int tier, boolean safe, float force) {

    public FxSource(int caster, int tier, boolean safe) {
        this(caster, tier, safe, 0);
    }

    public FxSource withForce(float f) {
        return new FxSource(caster, tier, safe, f);
    }
}
