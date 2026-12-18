package com.runemagic.client.vfx;

/** One camera-facing sprite. Plain mutable fields: the renderer ticks thousands of these. */
public final class VfxParticle {

    public enum SizeCurve {
        /** Constant. */
        FLAT,
        /** VFX.md "grow": 0.6x to 1x by t = 0.2, then linear to {@code growTo}. */
        GROW,
        /** Flames: full size, shrinking to 40 % at death. */
        SHRINK
    }

    public enum AlphaCurve {
        /** VFX.md "fade": 1 until t = 0.3, then smoothstep to 0. */
        FADE,
        /** Vanilla-like: fully opaque, gone at death. */
        HARD
    }

    public double x, y, z, px, py, pz;
    public double vx, vy, vz;
    public double drag = 1, gravity;
    public int age, life;
    public float size, growTo = 2.5f;
    public float roll, rollSpeed, pRoll;
    public float alpha = 1;
    /** Height over width of the quad (8x32 sprites use 4). */
    public float aspect = 1;
    public VfxSprite sprite;
    /** Fixed frame, or -1 to play the sheet once over the particle's life. */
    public int frame = -1;
    /** Colour ramp from birth to death, 0xRRGGBB stops. */
    public int[] ramp = {0xFFFFFF};
    /** Step between ramp stops instead of blending (pixel styles). */
    public boolean stepped;
    public boolean additive;
    /** A gameplay tell (burning, root, silence, mark...): never capped, never evicted, never slowed. */
    public boolean tell;
    public boolean emissive = true;
    /** Only the broad pulse created by FxContext.flash. Never dim a mark or a gameplay tell. */
    boolean flash;
    public boolean flicker;
    public int seed;
    public SizeCurve sizeCurve = SizeCurve.FLAT;
    public AlphaCurve alphaCurve = AlphaCurve.FADE;
    /** Optional per-tick steering, called before the motion step. */
    public java.util.function.Consumer<VfxParticle> mover;
    /** Above 0, the quad is stretched along its velocity: length = size x (1 + stretch x speed in blocks a tick x 10). */
    public float stretch;
    /** Copies drawn behind along the velocity, fading. */
    public int ghosts;
    /** Curl-like swirl added to the velocity each tick (blocks per tick squared). */
    public double turbulence;
    /** Run once when the particle dies of age (sub-emitter). */
    public java.util.function.Consumer<VfxParticle> onDeath;
    /** Ground height the particle bounces on, and how much speed a bounce keeps. */
    private double floor = Double.NEGATIVE_INFINITY, restitution;

    public VfxParticle(double x, double y, double z, int life) {
        this.x = this.px = x;
        this.y = this.py = y;
        this.z = this.pz = z;
        this.life = Math.max(1, life);
    }

    public VfxParticle bounce(double floorY, double restitution) {
        this.floor = floorY;
        this.restitution = restitution;
        return this;
    }

    public VfxParticle afterImage(int n) {
        this.ghosts = n;
        return this;
    }

    /** Circles the vertical axis through {@code (cx, cz)}: {@code omega} radians a tick from angle {@code phase},
     * rising {@code rise} a tick from height {@code cy}. */
    public VfxParticle orbit(double cx, double cy, double cz, double radius, double omega, double phase, double rise) {
        drag = 1;
        gravity = 0;
        x = px = cx + Math.cos(phase) * radius;
        y = py = cy;
        z = pz = cz + Math.sin(phase) * radius;
        mover = p -> {
            double a = phase + omega * p.age;
            p.vx = cx + Math.cos(a) * radius - p.x;
            p.vy = cy + rise * p.age - p.y;
            p.vz = cz + Math.sin(a) * radius - p.z;
        };
        return this;
    }

    /** Spirals along the velocity it has now: {@code radius} around that line, {@code omega} radians a tick. */
    public VfxParticle helix(double radius, double omega, double phase) {
        double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (len < 1e-9) return this;
        double dx = vx / len, dy = vy / len, dz = vz / len;
        // two axes across the line
        double ax = Math.abs(dy) < 0.9 ? -dz : 0, ay = Math.abs(dy) < 0.9 ? 0 : dz, az = Math.abs(dy) < 0.9 ? dx : -dy;
        double al = Math.sqrt(ax * ax + ay * ay + az * az);
        double ux = ax / al, uy = ay / al, uz = az / al;
        double wx = dy * uz - dz * uy, wy = dz * ux - dx * uz, wz = dx * uy - dy * ux;
        double bx = vx, by = vy, bz = vz, ox = x, oy = y, oz = z;
        drag = 1;
        gravity = 0;
        mover = p -> {
            double a = phase + omega * p.age, c = Math.cos(a) * radius, s = Math.sin(a) * radius;
            p.vx = ox + bx * p.age + ux * c + wx * s - p.x;
            p.vy = oy + by * p.age + uy * c + wy * s - p.y;
            p.vz = oz + bz * p.age + uz * c + wz * s - p.z;
        };
        return this;
    }

    /** Steers toward a target read each tick ({x, y, z}), gaining {@code accel} a tick; keeps 85 % of its old speed. */
    public VfxParticle homing(java.util.function.Supplier<double[]> target, double accel) {
        mover = p -> {
            double[] t = target.get();
            if (t == null) return;
            double dx = t[0] - p.x, dy = t[1] - p.y, dz = t[2] - p.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-6) return;
            double k = Math.min(accel, d) / d;
            p.vx = p.vx * 0.85 + dx * k;
            p.vy = p.vy * 0.85 + dy * k;
            p.vz = p.vz * 0.85 + dz * k;
        };
        return this;
    }

    /** Advances one tick; false once dead. */
    boolean tick() {
        px = x;
        py = y;
        pz = z;
        pRoll = roll;
        if (++age >= life) return false;
        if (mover != null) mover.accept(this);
        if (turbulence != 0) {
            // an ABC flow: divergence free, so it swirls without bunching
            double t = age * 0.15, s = (seed & 255) * 0.0246;
            vx += turbulence * (Math.sin(z * 1.7 + t + s) + Math.cos(y * 1.3 + s));
            vy += turbulence * (Math.sin(x * 1.7 + t + s) + Math.cos(z * 1.3 + s)) * 0.5;
            vz += turbulence * (Math.sin(y * 1.7 + t + s) + Math.cos(x * 1.3 + s));
        }
        vx *= drag;
        vy = vy * drag + gravity;
        vz *= drag;
        x += vx;
        y += vy;
        z += vz;
        if (y < floor && vy < 0) {
            y = floor;
            vy = -vy * restitution;
            vx *= 0.7;
            vz *= 0.7;
            rollSpeed *= 0.7f;
        }
        roll += rollSpeed;
        return true;
    }

    float t(float partial) {
        return Math.min(1, (age + partial) / life);
    }

    float sizeAt(float t) {
        return switch (sizeCurve) {
            case FLAT -> size;
            case SHRINK -> size * (1 - 0.6f * t);
            case GROW -> t < 0.2f ? size * (0.6f + 2f * t) : size * (1 + (growTo - 1) * (t - 0.2f) / 0.8f);
        };
    }

    float alphaAt(float t, long gameTick) {
        float a = switch (alphaCurve) {
            case HARD -> 1;
            case FADE -> t < 0.3f ? 1 : 1 - smooth((t - 0.3f) / 0.7f);
        };
        if (flicker) a *= (float) FxMath.flicker(seed, gameTick);
        return a * alpha;
    }

    int colourAt(float t) {
        if (ramp.length == 1) return ramp[0];
        float f = t * (ramp.length - 1);
        int i = Math.min(ramp.length - 2, (int) f);
        if (stepped) return ramp[Math.min(ramp.length - 1, Math.round(f))];
        return lerpRgb(ramp[i], ramp[i + 1], f - i);
    }

    int frameAt(float t) {
        if (frame >= 0) return Math.min(frame, sprite.frames() - 1);
        return Math.min(sprite.frames() - 1, (int) (t * sprite.frames()));
    }

    static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    public static int lerpRgb(int a, int b, float f) {
        int r = (int) (((a >> 16) & 255) + ((((b >> 16) & 255) - ((a >> 16) & 255)) * f));
        int g = (int) (((a >> 8) & 255) + ((((b >> 8) & 255) - ((a >> 8) & 255)) * f));
        int bl = (int) ((a & 255) + (((b & 255) - (a & 255)) * f));
        return (r << 16) | (g << 8) | bl;
    }
}
