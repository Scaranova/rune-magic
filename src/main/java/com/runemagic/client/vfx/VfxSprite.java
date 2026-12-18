package com.runemagic.client.vfx;

import net.minecraft.resources.ResourceLocation;

/**
 * A texture with {@code frames} frames stacked vertically, as in the sheets (16x128 = 8 frames of 16x16).
 *
 * @param blur linear filtering (smooth) instead of nearest (pixel art)
 */
public record VfxSprite(ResourceLocation texture, int frames, boolean blur) {

    public float v0(int frame) {
        return (float) frame / frames;
    }

    public float v1(int frame) {
        return (float) (frame + 1) / frames;
    }
}
