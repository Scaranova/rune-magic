package com.runemagic.client.vfx;

/**
 * What one cast may still draw as decoration, besides particles (docs/VFX-PASS2.md section 11). Tiers: 0 small,
 * 1 medium, 2 massive, 3 set piece. Free of Minecraft types.
 */
public final class FxPools {

    private static final int[] RIBBON_SEGMENTS = {48, 160, 400, 1200};
    private static final int[] DECAL_QUADS = {12, 40, 120, 400};
    private static final int[] MESH_QUADS = {0, 96, 300, 1500};

    private int ribbons, decals, meshes;

    public FxPools(int tier) {
        int t = Math.max(0, Math.min(3, tier));
        ribbons = RIBBON_SEGMENTS[t];
        decals = DECAL_QUADS[t];
        meshes = MESH_QUADS[t];
    }

    public boolean takeRibbon(int segments) {
        if (segments > ribbons) return false;
        ribbons -= segments;
        return true;
    }

    public boolean takeDecal(int quads) {
        if (quads > decals) return false;
        decals -= quads;
        return true;
    }

    public boolean takeMesh(int quads) {
        if (quads > meshes) return false;
        meshes -= quads;
        return true;
    }
}
