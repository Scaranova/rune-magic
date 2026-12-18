package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

/**
 * A flat textured quad fixed in the world: glyph rings, ground glows, shockwave rings, crusts and trap glyphs.
 * Its size follows a named curve (pop, burst or collapse), it holds, then fades (docs/VFX.md sections 4 and 9).
 * A terrain decal is cut into 1-block tiles that lie on the ground ({@link #terrain}).
 */
public final class VfxDecal {

    public enum Curve {
        /** Ease-out-back from 0 to full in {@code popTicks} (glyphs, trap snap). */
        POP,
        /** Ease-out-cubic from {@code scaleFrom} to 1 over {@code popTicks} (CW rings, crust growth). */
        BURST,
        /** Ease-in-quad from 1 down to {@code scaleFrom} over {@code popTicks} (CCW rings). */
        COLLAPSE
    }

    public Vec3 centre;
    /** Unit axes of the quad's plane. */
    public Vec3 u, v;
    public final float halfSize;
    public final VfxSprite sprite;
    public int rgb;
    public float alpha = 1;
    /** Half height (along v) over half width (8x32 sprites use 4). */
    public float aspect = 1;
    public boolean additive;
    /** A gameplay tell (trap glyph, root crust, shock ring): never evicted, never slowed. */
    public boolean tell;
    /** Part of a massive spell's spectacle tier: its own capped pool. */
    public boolean spectacle;
    /** Degrees per tick, positive = clockwise as seen from the front (+u x +v side). Terrain decals do not turn. */
    public float spin;
    public float angle, pAngle;
    public int popTicks = 3, holdTicks = 10, fadeTicks = 6;
    public Curve curve = Curve.POP;
    public float scaleFrom;
    /** Alpha also follows the size curve's progress (a ring that thins as it grows). */
    public boolean fadeWithGrowth;
    /** Frame of a sheet; with {@link #frameTicks} above 0 it is the first one and the sheet loops. */
    public int frame, frameTicks;
    /** A terrain decal fades from its edge inward (frost melting) instead of all at once. */
    public boolean edgeFade;
    /** Tiles of a terrain decal as {x0, z0, x1, z1, y} in world space, or null for a single quad. */
    double[][] tiles;
    /** Projected fragments in place of a square crack stamp. */
    GroundTrace trace;
    int traceLimit = 12, traceAccent;
    public int age;

    public VfxDecal(Vec3 centre, Vec3 u, Vec3 v, float halfSize, VfxSprite sprite, int rgb) {
        this.centre = centre;
        this.u = u;
        this.v = v;
        this.halfSize = halfSize;
        this.sprite = sprite;
        this.rgb = rgb;
    }

    /** A horizontal decal lying on the ground (normal up). */
    public static VfxDecal flat(Vec3 centre, float halfSize, VfxSprite sprite, int rgb) {
        return new VfxDecal(centre, new Vec3(1, 0, 0), new Vec3(0, 0, -1), halfSize, sprite, rgb);
    }

    /**
     * A decal that follows the ground: one tile per block under it, each at that block's ground height (tiles over a
     * drop of more than 3 blocks are left out). Charge it with {@link #quads()}.
     */
    public static VfxDecal terrain(Vec3 centre, float halfSize, VfxSprite sprite, int rgb, int maxTiles) {
        VfxDecal d = flat(centre, halfSize, sprite, rgb);
        if (sprite == VfxTextures.CRACK_WEB) {
            d.traceLimit = maxTiles;
            return d;
        }
        d.tiles = TileMath.tiles(centre.x, centre.z, halfSize, (x, z) -> {
            Vec3 g = FxContext.ground(new Vec3(x, centre.y + 1, z), 4);
            return g == null ? Double.NaN : g.y;
        }, maxTiles);
        d.curve = Curve.BURST;
        d.scaleFrom = 1;
        return d;
    }

    /** Quads this decal draws. */
    public int quads() {
        if (trace != null) return trace.strips.size() * (trace.kind == GroundTrace.Kind.CHIP ? 1 : 2);
        return tiles == null ? 1 : tiles.length;
    }

    boolean tick() {
        pAngle = angle;
        angle += spin;
        return ++age < popTicks + holdTicks + fadeTicks;
    }

    int frameAt() {
        return frameTicks > 0 ? (frame + age / frameTicks) % sprite.frames() : Math.min(frame, sprite.frames() - 1);
    }

    float scaleAt(float time) {
        if (popTicks <= 0) return curve == Curve.COLLAPSE ? scaleFrom : 1;
        double t = Math.max(0, time / popTicks);
        return switch (curve) {
            case POP -> time >= popTicks ? 1 : (float) FxMath.pop(t);
            case BURST -> (float) (scaleFrom + (1 - scaleFrom) * FxMath.burst(t));
            case COLLAPSE -> (float) (1 - (1 - scaleFrom) * FxMath.collapse(t));
        };
    }

    float alphaAt(float time) {
        float a = alpha;
        if (fadeWithGrowth && popTicks > 0) a *= 1 - 0.7f * (float) FxMath.clamp01(time / popTicks);
        float fadeStart = popTicks + holdTicks;
        if (time <= fadeStart || edgeFade && tiles != null) return a;
        return a * (1 - (float) FxMath.smooth((time - fadeStart) / fadeTicks));
    }

    /** How far the fade has run, 0 to 1. */
    float fadeAt(float time) {
        return fadeTicks <= 0 ? 0 : (float) FxMath.clamp01((time - popTicks - holdTicks) / fadeTicks);
    }
}
