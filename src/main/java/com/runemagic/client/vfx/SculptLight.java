package com.runemagic.client.vfx;

/** How a {@link VfxSculpt} is lit: a soft key from above, firelight from below and a bright outline. No Minecraft types. */
final class SculptLight {

    /** Towards the key light. */
    private static final float KX = 0.35f, KY = 0.85f, KZ = 0.39f;

    private SculptLight() {
    }

    /**
     * @param q  the vertices, the one to shade starting at {@code i}
     * @param nx its normal in the world
     * @param px its place from the camera
     */
    static void shade(float[] q, int i, float nx, float ny, float nz, float px, float py, float pz,
                      int underRgb, float under, int rimRgb, float rim, int hotRgb, float heat, float[] out) {
        float d = (float) Math.sqrt(px * px + py * py + pz * pz);
        float facing = d < 1e-4f ? 1 : -(nx * px + ny * py + nz * pz) / d;
        // the side seen is the outside, whichever way the surface was wound
        if (facing < 0) {
            facing = -facing;
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }
        float key = Math.max(0, nx * KX + ny * KY + nz * KZ), low = Math.max(0, 0.25f - ny) * under;
        float edge = (1 - facing) * (1 - facing) * (1 - facing) * rim, lit = 0.4f + 0.75f * key + 0.28f * facing;
        float glow = q[i + 9];
        for (int c = 0; c < 3; c++) {
            int s = 16 - 8 * c;
            float base = q[i + 6 + c];
            float v = base * lit + (underRgb >> s & 255) / 255f * low + (rimRgb >> s & 255) / 255f * edge;
            v += (base - v) * glow;
            v += ((hotRgb >> s & 255) / 255f - v) * heat;
            out[c] = Math.max(0, Math.min(1, v));
        }
    }
}
