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
    private boolean cracked;

    public FxPools(int tier) {
        int t = Math.max(0, Math.min(3, tier));
        ribbons = RIBBON_SEGMENTS[t];
        decals = DECAL_QUADS[t];
        meshes = MESH_QUADS[t];
    }

    public int ribbonRoom() {
        return ribbons;
    }

    /**
     * Strips a small ground crack may use, at most {@code limit}; 0 = leave it out. A later crack on the same spot replaces the
     * one before, so with little room left the first one stays rather than shrink to a stub.
     */
    int chipStrips(int limit) {
        int room = Math.min(limit, decals);
        if (cracked && room < Math.min(limit, 6)) return 0;
        cracked = true;
        return room;
    }

    /** The cut replaces both ribbons and scorch tiles. Leave space for the two airborne coils. */
    int furrowStrips() {
        return (decals + Math.max(0, ribbons - 32)) / 2;
    }

    boolean takeFurrow(int quads) {
        if (quads > 2 * furrowStrips()) return false;
        int fromRibbons = Math.min(quads, Math.max(0, ribbons - 32));
        ribbons -= fromRibbons;
        decals -= quads - fromRibbons;
        return true;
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
