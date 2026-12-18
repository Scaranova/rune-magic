package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

/** A solid, lit shape in the world ({@link SculptGeom}): it hides what is behind it, unlike every other effect. */
public final class VfxSculpt {

    /** Where the shape stands: its origin, where its +y and +z point (at right angles), and its size. */
    public record Pose(Vec3 at, Vec3 up, Vec3 forward, double scale) {
    }

    /** The pose at an age in ticks, asked for every frame. */
    public interface Motion {
        Pose at(double time);
    }

    final float[] vertices;
    public final Motion motion;
    public int life, age, growTicks = 5, fadeTicks = 10;
    /** Light from below and along the outline. */
    public int underRgb = 0xFF7A20, rimRgb = 0xFFB060;
    public float under = 0.35f, rim = 0.5f;
    /** The colour it glows with while it forms and when it goes. */
    public int hotRgb = 0xFFC060;

    public VfxSculpt(float[] vertices, int life, Motion motion) {
        this.vertices = vertices;
        this.life = Math.max(1, life);
        this.motion = motion;
    }

    boolean tick() {
        return ++age < life;
    }

    float alphaAt(double time) {
        double in = growTicks <= 0 ? 1 : time / growTicks, out = fadeTicks <= 0 ? 1 : (life - time) / fadeTicks;
        return (float) FxMath.smooth(Math.max(0, Math.min(1, Math.min(in, out))));
    }

    /** 1 while white-hot, 0 once it has cooled. */
    float heatAt(double time) {
        double in = growTicks <= 0 ? 0 : 1 - time / (growTicks * 2.5), out = fadeTicks <= 0 ? 0 : 1 - (life - time) / (fadeTicks * 1.6);
        return (float) Math.max(0, Math.min(1, Math.max(in, out)));
    }
}
