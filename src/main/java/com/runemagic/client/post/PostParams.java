package com.runemagic.client.post;

/**
 * One frame's strengths for the screen filters (the uniforms of {@code post_composite}); everything 0 is the scene
 * unchanged. Positions are screen fractions with y up, radii are in screen heights, colours are 0 to 1.
 */
public final class PostParams {

    /** Slot B's one mode at a time. */
    public enum GlowMode { NONE, BLOOM, STREAK, RAYS }

    /** Two ripples at most: centre x, y, radius, strength. */
    public final float[][] ripples = new float[2][4];
    /** Centre x, y, radius, twist. */
    public final float[] swirl = new float[4];
    public float swirlDark, swirlNegative;
    public float shimmer, shimmerTime;
    /** Focus x, y, radial blur, aberration. */
    public final float[] lens = {0.5f, 0.5f, 0, 0};
    /** The pressure wave: centre, radius, strength; its colour; how far it still draws in. */
    public final float[] front = new float[4], frontTint = new float[4];
    public float frontPull;
    /** The burning light: centre, radius, turn of its rays; colour and strength. */
    public final float[] flare = new float[4], flareTint = new float[4];
    /** Broken glass: centre, seed, strength. */
    public final float[] shatter = new float[4];
    /** Printed dots and charred edges: colour and strength. */
    public final float[] dots = new float[4], scorch = new float[4];
    public float glitch, glitchSeed;
    /** r, g, b, strength. */
    public final float[] pop = new float[4], grade = new float[4], frame = new float[4], glow = new float[4];
    public float ink, frameInvert, whiteOut, vignette, grain, grainSeed, feedback;
    public GlowMode glowMode = GlowMode.NONE;
    /** Where the light of RAYS comes from. */
    public float lightX = 0.5f, lightY = 0.5f;

    /** Nothing to draw: no pass runs. */
    public boolean idle() {
        return ripples[0][3] <= 0 && ripples[1][3] <= 0 && swirl[3] == 0 && swirlDark <= 0 && swirlNegative <= 0 && shimmer <= 0
                && lens[2] <= 0 && lens[3] <= 0 && pop[3] <= 0 && grade[3] <= 0 && ink <= 0 && frame[3] <= 0 && whiteOut <= 0
                && vignette <= 0 && grain <= 0 && feedback <= 0 && front[3] <= 0 && flareTint[3] <= 0
                && shatter[3] <= 0 && dots[3] <= 0 && scorch[3] <= 0 && glitch <= 0 && !glows();
    }

    public boolean glows() {
        return glowMode != GlowMode.NONE && glow[3] > 0;
    }
}
