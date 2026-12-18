package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

/**
 * A textured surface: dome, cylinder sheet, cone sheet, disc or torus, with scrolling texture and rim light (brighter
 * where seen at a grazing angle). Its radius grows from {@code scaleFrom} to 1 over {@code growTicks}.
 */
public final class VfxMesh {

    public enum Shape {
        DOME, CYLINDER, CONE, DISC, TORUS
    }

    public Vec3 centre;
    /** Where the mesh's +y points. */
    public Vec3 axis = new Vec3(0, 1, 0);
    public float radius, height = 1;
    public final VfxSprite sprite;
    public int rgb = 0xFFFFFF;
    public float alpha = 0.6f;
    public boolean additive = true;
    /** A gameplay tell: never slowed or evicted. */
    public boolean tell;
    /** 0 = flat alpha, 1 = only the grazing edge shows. */
    public float rim = 0.7f;
    /** Texture repeats around and along, and scroll in repeats per tick. */
    public float uRepeat = 1, vRepeat = 1, uScroll, vScroll;
    /** Degrees per tick about the axis. */
    public float spin;
    public int life, age, growTicks, fadeTicks = 6;
    public float scaleFrom;
    final float[] geom;

    /** @param ratio see {@code MeshGeom.build}: cone top radius, torus tube or disc hole, relative to the radius */
    public VfxMesh(Shape shape, Vec3 centre, float radius, VfxSprite sprite, int life, int around, int along, double ratio) {
        this.centre = centre;
        this.radius = radius;
        this.sprite = sprite;
        this.life = Math.max(1, life);
        this.geom = MeshGeom.build(shape, around, along, ratio);
        if (shape == Shape.DOME || shape == Shape.DISC || shape == Shape.TORUS) height = radius;
    }

    public int quads() {
        return geom.length / MeshGeom.QUAD;
    }

    boolean tick() {
        return ++age < life;
    }

    float scaleAt(float time) {
        return growTicks <= 0 ? 1 : (float) (scaleFrom + (1 - scaleFrom) * FxMath.burst(time / growTicks));
    }

    float alphaAt(float time) {
        float fadeStart = life - fadeTicks;
        if (time <= fadeStart || fadeTicks <= 0) return alpha;
        return alpha * (1 - (float) FxMath.smooth((time - fadeStart) / fadeTicks));
    }
}
