package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleUnaryOperator;

/**
 * A strip along a polyline: arcs, beams, tethers and chain links (docs/VFX.md section 12: ribbons are quads in the one
 * renderer, not particles). Its points may change every tick (re-struck arcs, tethers that follow their entities).
 * Along the strip, 0 is the first point (the tail) and 1 the last (the head).
 */
public final class VfxRibbon {

    public enum Facing {
        /** Turned to the camera. */
        CAMERA,
        /** Lying flat, the width across the ground. */
        GROUND,
        /** Standing: the width goes up and down (walls, curtains). */
        VERTICAL
    }

    public List<Vec3> points;
    /** Width in blocks. */
    public float width;
    public VfxSprite sprite = VfxTextures.WHITE;
    /** Colour from birth to death. */
    public int[] ramp = {0xFFFFFF};
    public float alpha = 1;
    public boolean additive = true;
    public boolean flicker;
    /** A gameplay tell: never slowed, never counted or evicted for decoration. */
    public boolean tell;
    /** Part of a massive spell's spectacle tier: its own capped pool. */
    public boolean spectacle;
    public int seed;
    /** Segments charged to the cast's pool when the points grow later (trails). */
    public int maxSegments;
    public int age, life;
    /** Ticks to grow in (2 for beams) and to fade out at the end of life. */
    public int growTicks, fadeTicks = 3;
    /** Texture repeats per block along the ribbon, and scroll in repeats per tick (beam teeth at the rune's rpm). */
    public float vPerBlock, vScroll;
    /** Width factor by position along the strip (0..1), or null for constant. */
    public DoubleUnaryOperator widthAt;
    /** Alpha factors at the two ends. */
    public float tailAlpha = 1, headAlpha = 1;
    /** Each inner point shakes by up to this many blocks, anew every tick. */
    public float jitter;
    public Facing facing = Facing.CAMERA;
    /** Called once per tick before ageing, to move the points. */
    public Consumer<VfxRibbon> onTick;

    public VfxRibbon(List<Vec3> points, float width, int life) {
        this.points = points;
        this.width = width;
        this.life = Math.max(1, life);
    }

    /** Tiles {@code s} (tileable along V) along the strip. */
    public VfxRibbon tiled(VfxSprite s, float repeatsPerBlock, float scrollPerTick) {
        sprite = s;
        vPerBlock = repeatsPerBlock;
        vScroll = scrollPerTick;
        return this;
    }

    /** Width factors at the tail and the head, linear between. */
    public VfxRibbon taper(float tail, float head) {
        widthAt = u -> tail + (head - tail) * u;
        return this;
    }

    /**
     * A trail behind a particle: its last {@code length} positions, fading and thinning to the tail; it drains away
     * once the particle is dead.
     */
    public static VfxRibbon trailOf(VfxParticle p, int length, float width) {
        List<Vec3> trail = new ArrayList<>();
        trail.add(new Vec3(p.x, p.y, p.z));
        VfxRibbon r = new VfxRibbon(trail, width, p.life + length);
        r.maxSegments = length - 1;
        r.taper(0.1f, 1);
        r.tailAlpha = 0;
        r.additive = p.additive;
        r.ramp = p.ramp;
        r.onTick = self -> {
            if (p.age < p.life) {
                Vec3 at = new Vec3(p.x, p.y, p.z);
                if (!at.equals(self.points.get(self.points.size() - 1))) self.points.add(at);
                while (self.points.size() > length) self.points.remove(0);
            } else if (!self.points.isEmpty()) {
                self.points.remove(0);
            }
        };
        return r;
    }

    boolean tick() {
        if (onTick != null) onTick.accept(this);
        return ++age < life;
    }

    float alphaAt(float time, long gameTick) {
        float a = alpha;
        if (growTicks > 0 && time < growTicks) a *= (float) FxMath.smooth(time / growTicks);
        float fadeStart = life - fadeTicks;
        if (time > fadeStart && fadeTicks > 0) a *= 1 - (float) FxMath.smooth((time - fadeStart) / fadeTicks);
        if (flicker) a *= (float) FxMath.flicker(seed, gameTick);
        return a;
    }

    int colourAt(float time) {
        float t = Math.min(1, time / life);
        if (ramp.length == 1) return ramp[0];
        float f = t * (ramp.length - 1);
        int i = Math.min(ramp.length - 2, (int) f);
        return VfxParticle.lerpRgb(ramp[i], ramp[i + 1], f - i);
    }
}
