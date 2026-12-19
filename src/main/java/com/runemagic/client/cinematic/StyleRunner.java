package com.runemagic.client.cinematic;

import com.runemagic.client.cinematic.CameraStyle.Ease;
import com.runemagic.client.cinematic.CameraStyle.Ending;
import com.runemagic.client.cinematic.CameraStyle.Mark;
import com.runemagic.client.cinematic.CameraStyle.Move;
import com.runemagic.client.cinematic.CameraStyle.On;
import com.runemagic.client.cinematic.CameraStyle.Shot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Plays a {@link CameraStyle}: when each cut falls, and where the camera stands. No Minecraft types, so it is
 * unit-tested. Time is in ticks from the release of the spell; vectors are {x, y, z}; yaw is Minecraft's (forward is
 * (-sin, 0, cos)).
 *
 * <p>A style's length is fixed and every one of its shots is shown. A shot cut to a beat starts {@link #LEAD} ticks
 * before it, as far as the shots around it leave room; without a known beat it starts at its written time. The camera's
 * attention glides to the latest beat of the spell.
 */
public final class StyleRunner {

    /** The camera is on its mark this long before the beat. */
    static final int LEAD = 4;
    /** Every shot shows at least this long, however the beats fall. */
    static final int FLOOR = 7;
    /** Blend out of the player's eyes into the first shot. */
    static final int BLEND_IN = 6;
    /** How long a whip into a shot takes. */
    static final int WHIP = 4;
    public static final double FOV_MIN = 0.6, FOV_MAX = 1.3;
    private static final int SLOW_TICKS = 7, FREEZE_TICKS = 3;

    /**
     * One frame of the camera.
     *
     * @param anchor the point the camera must see, for wall clipping
     * @param weight how much of the cinematic applies: 0 is the player's own view
     * @param fade   how black the screen is, 0 to 1
     */
    public record Frame(double[] pos, double[] look, double fov, double roll, double weight, double[] anchor, double fade) {
    }

    /** What the world around the camera should do now: SLOW (for n ticks), FREEZE, or CUT to a new shot. */
    public record Cue(Kind kind, int ticks, double[] at) {
        public enum Kind { SLOW, FREEZE, CUT }
    }

    /** The caster now; {@code track}: the shell or drone a chase follows, or null. */
    public record Scene(double[] eye, double[] track) {
    }

    /** What makes two casts in one style differ: which side, from what angle, how high, how far, how fast. */
    public record Take(double mirror, double angle, double height, double distance, double speed) {
        public static final Take PLAIN = new Take(1, 0, 1, 1, 1);

        public static Take random(Random r) {
            return new Take(r.nextBoolean() ? 1 : -1, -0.6 + 1.2 * r.nextDouble(), 0.8 + 0.45 * r.nextDouble(),
                    0.85 + 0.35 * r.nextDouble(), 0.8 + 0.45 * r.nextDouble());
        }
    }

    /** The moments of a spell; any other name given to {@link #beat} is a place (a wall, an ally), never the subject. */
    private static final java.util.regex.Pattern MOMENT =
            java.util.regex.Pattern.compile("imp|burst|echo|shell\\d+|tell|lock|quiet|land|fire|last");

    private record Beat(double time, double[] at, double size) {
    }

    private final CameraStyle style;
    private final Take take;
    private final double yaw;
    private final double[] casterAtRelease;
    private final Map<String, Beat> beats = new HashMap<>();
    private double[] aim;
    private double aimSize;

    private int current;
    private double start;
    private boolean marked;
    private double slowFrom = -1;
    private double[] target;
    private double size;
    private int variant;

    public StyleRunner(CameraStyle style, Take take, double[] eye, double yaw, double[] aim, double size) {
        this.style = style;
        this.take = take;
        this.yaw = yaw;
        this.casterAtRelease = eye;
        this.aim = aim;
        this.aimSize = size;
        this.target = aim;
        this.size = size;
    }

    public CameraStyle style() {
        return style;
    }

    /** The spell reaches {@code kind} at {@code time} (now or ahead), at {@code at}. The first time given for a kind stands. */
    public void beat(String kind, double time, double[] at, double size) {
        Beat old = beats.get(kind);
        beats.put(kind, new Beat(old != null ? old.time : time, at, size));
    }

    /** Whether a moment or place of this name was given. */
    public boolean knows(String kind) {
        return beats.containsKey(kind);
    }

    /** Where the spell is going, when a better answer than the caster's aim is known (a barrage's centre, a column). */
    public void retarget(double[] at, double size) {
        aim = at;
        aimSize = size;
    }

    private int endStart() {
        return style.ticks() - style.ending().ticks;
    }

    public boolean done(double time) {
        return time >= style.ticks();
    }

    /** Whether the camera is on its way back to the player. */
    public boolean ending(double time) {
        return time >= endStart();
    }

    /** Position of the shot on screen in the style. */
    public int index() {
        return current;
    }

    public Shot shot() {
        return style.shots().get(current);
    }

    /** What the camera is looking at. */
    public double[] subject() {
        return target;
    }

    /** Progress 0 to 1 of the shot on screen against its written length. */
    public double progress(double time) {
        return Math.max(0, Math.min(1, (time - start) / shot().ticks()));
    }

    /** Which of the candidate positions the shot on screen uses: 0 as planned, 1 mirrored, 2 three blocks higher. */
    public void variant(int v) {
        variant = v;
    }

    /** The moments known, in the order the spell reaches them. */
    private List<Beat> moments() {
        List<Beat> out = new ArrayList<>();
        beats.forEach((name, b) -> {
            if (MOMENT.matcher(name).matches()) out.add(b);
        });
        out.sort(java.util.Comparator.comparingDouble(Beat::time));
        return out;
    }

    private Beat beatFor(On on) {
        List<Beat> all = moments();
        if (all.isEmpty()) return null;
        return switch (on) {
            case NONE -> null;
            case FIRST -> all.get(0);
            // the next moment clearly after the first one: two hits of one blow are one beat
            case SECOND -> all.stream().filter(b -> b.time >= all.get(0).time + FLOOR).findFirst().orElse(null);
            case LAST -> all.get(all.size() - 1);
        };
    }

    /** When shot {@code i} should begin, given the one before began at {@code previous}. */
    private double plannedStart(int i, double previous) {
        double written = 0;
        for (int k = 0; k < i; k++) written += style.shots().get(k).ticks();
        Beat b = beatFor(style.shots().get(i).on());
        double wanted = b != null ? b.time - LEAD : written;
        double latest = endStart() - (double) (style.shots().size() - i) * FLOOR;
        return Math.min(latest, Math.max(previous + FLOOR, wanted));
    }

    /** Advances to {@code time} (once a tick) and returns what just happened. */
    public List<Cue> tick(double time) {
        List<Cue> cues = new ArrayList<>();
        if (ending(time)) return cues;
        boolean cut = false;
        if (current + 1 < style.shots().size() && time >= plannedStart(current + 1, start)) {
            current++;
            start = time;
            marked = false;
            variant = 0;
            cut = true;
        }
        glide(time, cut);
        if (cut) cues.add(new Cue(Cue.Kind.CUT, 0, target));
        Shot s = shot();
        if (s.mark() != Mark.NONE && !marked) {
            // on the beat itself, not on the camera's arrival; without a beat, early in the shot
            Beat b = beatFor(s.on() == On.NONE ? On.FIRST : s.on());
            double moment = b != null ? Math.max(start, b.time) : start + 2;
            if (time >= moment) {
                marked = true;
                if (s.mark() == Mark.FREEZE) cues.add(new Cue(Cue.Kind.FREEZE, FREEZE_TICKS, target));
                else {
                    slowFrom = time;
                    cues.add(new Cue(Cue.Kind.SLOW, SLOW_TICKS, target));
                }
            }
        }
        return cues;
    }

    /** The attention moves to the latest beat reached: at once on a cut, smoothly within a shot. */
    private void glide(double time, boolean cut) {
        Beat best = null;
        for (Beat b : moments()) if (b.time <= time + LEAD) best = b;
        double[] to = best != null ? best.at : aim;
        double wide = best != null && best.size > 0 ? best.size : aimSize;
        double k = cut || time <= 0 ? 1 : 0.18;
        // never faster than a block and a half a tick, so the view turns gently
        double[] d = sub(to, target);
        double far = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (!cut && time > 0 && far * k > 1.2) k = 1.2 / far;
        target = lerp(target, to, k);
        size = lerp(size, wide, k);
    }

    // ---- where the camera stands ----

    /** The camera at {@code time}. Pure: asking does not move anything. */
    public Frame frame(double time, Scene scene) {
        if (ending(time)) return ending(time - endStart(), scene);
        Frame f = at(current, Math.max(0, time - start), scene);
        double weight = current == 0 ? CameraPath.ease((time - start) / BLEND_IN) : 1;
        if (shot().whip() && current > 0 && time - start < WHIP) {
            Frame from = at(current - 1, style.shots().get(current - 1).ticks(), scene);
            double u = CameraPath.ease((time - start) / WHIP);
            f = new Frame(lerp(from.pos, f.pos, u), lerp(from.look, f.look, u), lerp(from.fov, f.fov, u) + 0.14 * Math.sin(Math.PI * u),
                    lerp(from.roll, f.roll, u), 1, f.anchor, 0);
        }
        double fov = f.fov;
        if (slowFrom >= 0) {
            double k = Math.max(0, 1 - Math.abs((time - slowFrom) / SLOW_TICKS - 0.5) * 2);
            fov *= 1 - 0.1 * CameraPath.ease(Math.min(1, k * 2));
        }
        return new Frame(f.pos, f.look, Math.max(FOV_MIN, Math.min(FOV_MAX, fov)), f.roll, weight, f.anchor, 0);
    }

    /** The way back to the player, {@code t} ticks into it. */
    private Frame ending(double t, Scene scene) {
        Ending e = style.ending();
        Frame f = at(current, Math.max(0, endStart() - start), scene);
        double u = Math.max(0, Math.min(1, t / e.ticks));
        return switch (e) {
            case HARD_CUT -> f;
            // the camera flies into the caster's eyes
            case FLY_IN -> new Frame(f.pos, f.look, f.fov, f.roll * (1 - u), 1 - CameraPath.ease(u), f.anchor, 0);
            // a whip pan home, the lens wide open in the middle of it
            case WHIP_BACK -> new Frame(f.pos, f.look, Math.min(FOV_MAX, f.fov + 0.3 * Math.sin(Math.PI * u)), 0,
                    1 - u * u * (3 - 2 * u), f.anchor, 0);
            // to black, cut unseen, and back from black
            case FADE -> u < 0.5 ? new Frame(f.pos, f.look, f.fov, f.roll, 1, f.anchor, u * 2)
                    : new Frame(f.pos, f.look, 1, 0, 0, f.anchor, 2 - u * 2);
            // far out, then a snap back
            case PULL_SNAP -> {
                double out = 1 + 1.2 * u * u;
                yield new Frame(add(f.look, sub(f.pos, f.look), out), f.look, Math.min(FOV_MAX, f.fov + 0.1 * u), 0, 1,
                        f.anchor, 0);
            }
            // onto the wand, then the same wand from the caster's own eyes
            case MATCH_WAND -> {
                double[] fwd = forward(), side = {-fwd[2], 0, fwd[0]}, eye = scene.eye();
                double[] up = {0, 1, 0};
                double[] tip = add(add(eye, fwd, 0.7, side, 0.28), up, -0.3);
                double[] close = add(add(eye, fwd, 1.9, side, 0.9 * take.mirror()), up, 0.1);
                double k = CameraPath.ease(Math.min(1, u * 1.5));
                yield new Frame(lerp(f.pos, close, k), lerp(f.look, tip, k), lerp(f.fov, 0.75, k), f.roll * (1 - k), 1,
                        lerp(f.anchor, eye, k), 0);
            }
        };
    }

    private double[] forward() {
        return new double[]{-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw))};
    }

    private static double eased(Ease ease, double u) {
        u = Math.max(0, Math.min(1, u));
        return switch (ease) {
            case LINEAR -> even(u);
            case SMOOTH -> CameraPath.ease(u);
            case EASE_IN -> u * u * u;
            // past the mark and back
            case OVERSHOOT -> {
                double v = Math.min(1, u * 1.6) - 1;
                yield 1 + 2.4 * v * v * v + 1.4 * v * v;
            }
            // fast, then dead still
            case HARD_STOP -> 1 - Math.pow(1 - Math.min(1, u * 2), 3);
        };
    }

    private Frame at(int index, double t, Scene scene) {
        Shot s = style.shots().get(index);
        double u = Math.min(1, t / s.ticks()), e = eased(s.ease(), u);
        double[] eye = scene.eye();
        double[] fwd = forward();
        double[] up = {0, 1, 0};
        double[] c = target;
        double[] dir = Math.hypot(c[0] - eye[0], c[2] - eye[2]) < 3 ? fwd : horizontal(sub(c, eye), fwd);
        double mirror = (variant == 1 ? -1 : 1) * take.mirror(), lift = variant == 2 ? 3 : 0;
        double[] side = {-dir[2] * mirror, 0, dir[0] * mirror};
        double r = Math.max(3, Math.min(20, size));
        double far = take.distance(), tall = take.height(), turn = take.speed(), from = take.angle();
        double[] mid = add(c, up, 1);
        double[] pos, look = mid, anchor = mid;
        double fov = 1, roll = 0;
        switch (s.move()) {
            case JOURNEY -> {
                // behind the shoulder, then round the subject while climbing
                double k = CameraPath.ease(u / 0.35);
                double a = from * 0.5 + Math.toRadians(150 * turn) * even(u);
                double radius = Math.max(12, 1.6 * r) * far;
                double[] round = add(add(c, around(dir, side, a), radius), up, (1.5 + 0.5 * radius * u) * tall);
                double[] shoulder = add(eye, dir, -5 * far, side, 1.6, up, 2 * tall);
                pos = lerp(shoulder, round, k);
                anchor = lerp(add(eye, up, 0.2), mid, k);
                look = lerp(lerp(eye, c, 0.7), mid, k);
                fov = 1 + 0.08 * Math.sin(Math.PI * u);
            }
            case CRANE -> {
                pos = add(eye, fwd, -(5 + 8 * e) * far, side, (1.2 + 2 * e) * far, up, (2 + 9 * e) * tall);
                look = lerp(eye, c, 0.35 + 0.45 * e);
                anchor = eye;
                fov = 1 + 0.08 * e;
            }
            case ORBIT -> {
                double radius = Math.max(12, Math.min(30, 1.7 * r)) * far;
                double a = from + Math.toRadians(30 + 130 * turn * e);
                pos = add(add(c, around(dir, side, a), radius), up, 0.3 * radius * tall + 0.6);
                roll = 5 * mirror * Math.sin(Math.PI * u);
            }
            case SPIRAL -> {
                double radius = Math.max(10, 1.5 * r) * far * (1 - 0.35 * e);
                double a = from + Math.toRadians(20 + 170 * turn * e);
                pos = add(add(c, around(dir, side, a), radius), up, (3 + 1.3 * r * (1 - e)) * tall);
                roll = 9 * mirror * Math.sin(Math.PI * u);
            }
            case LOCKED_WIDE -> {
                double radius = Math.max(18, Math.min(34, 14 + 1.6 * r)) * far;
                pos = add(add(c, around(dir, side, from + Math.toRadians(62)), radius), up, 0.45 * radius * tall);
                pos = add(pos, dir, 1.5 * (e - 0.5));
                fov = 1.05;
            }
            case LOW_UP -> {
                double d = (Math.max(8, 1.6 * r + 2) - 2 * e) * far;
                pos = add(add(c, around(dir, side, from + Math.toRadians(40)), d), up, 0.4);
                // Keep the foot of the spell above the letterbox when pushing in under a tall sky effect.
                double rise = (1.5 + 0.7 * r) * tall + 2 * e;
                look = add(c, up, Math.min(rise, 0.4 + d * 0.38));
                fov = 1.1;
            }
            case TOP_DOWN -> {
                double h = (6 + 1.5 * r) * tall;
                // just off the vertical, so the view has a defined "up" that turns slowly
                double a = from + Math.toRadians(30 * turn * e);
                pos = add(add(c, around(dir, side, a), 0.14 * h), up, h * (1 - 0.12 * e));
                look = c;
            }
            case CHASE -> {
                boolean shell = scene.track() == null;
                // nothing to follow: down the spell's way from high behind the caster
                double[] fall = add(c, dir, -14 * far, up, 20 * tall);
                double[] head = shell ? lerp(fall, c, 0.1 + 0.6 * e) : scene.track();
                double[] v = sub(c, shell ? fall : head);
                double l = Math.max(1e-3, Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
                double[] way = {v[0] / l, v[1] / l, v[2] / l};
                pos = add(head, way, -4.5 * far, up, 1.2 * tall, side, 0.9);
                look = add(head, way, Math.min(6, l));
                anchor = head;
                fov = 1.05 + 0.15 * e;
                roll = 2.5 * Math.sin(t * 1.1) * mirror;
            }
            case LOOK_BACK -> {
                double d = Math.max(7, 1.2 * r) * far;
                pos = add(c, dir, d * (1.25 - 0.25 * e), side, 0.35 * d * mirror, up, (1.2 + 0.1 * d) * tall);
                look = lerp(mid, eye, 0.35);
                fov = 0.95;
            }
            case CRASH_ZOOM -> {
                double d = Math.max(14, 2.2 * r) * far;
                pos = add(add(c, around(dir, side, from * 0.5 + Math.toRadians(25)), d), up, 0.25 * d * tall);
                fov = 1.15 - 0.5 * e;
            }
            case DOLLY_ZOOM -> {
                double d0 = Math.max(10, 1.4 * r) * far, d = d0 * (1 + 4.0 / 3 * e);
                pos = add(c, dir, -0.8 * d, side, 0.6 * d, up, 1 + 0.18 * d * tall);
                // the subject keeps its size on screen: tan(fov / 2) x distance is constant (70 degrees is 1)
                fov = 2 * Math.toDegrees(Math.atan(Math.tan(Math.toRadians(43)) * d0 / d)) / 70;
            }
            case TRACK -> {
                double d = Math.max(9, Math.min(24, 6 + 1.1 * r)) * far;
                double along = lerp(-0.8 * r, 0.6 * r, e) * turn;
                pos = add(c, side, d, dir, along - 0.25 * d, up, (2 + 1.5 * u) * tall);
                look = add(mid, dir, along);
                fov = 0.86;
                roll = 4 * mirror * Math.sin(Math.PI * u);
            }
            default -> throw new IllegalStateException();
        }
        pos = add(pos, up, lift);
        return new Frame(pos, look, Math.max(FOV_MIN, Math.min(FOV_MAX, fov)), roll, 1, anchor, 0);
    }

    /** Unit direction {@code a} radians round the subject: 0 is on the caster's side of it. */
    private static double[] around(double[] dir, double[] side, double a) {
        return new double[]{-dir[0] * Math.cos(a) + side[0] * Math.sin(a), 0, -dir[2] * Math.cos(a) + side[2] * Math.sin(a)};
    }

    /** A near-linear ease: soft ends, and a peak speed only a sixth above the average. */
    private static double even(double u) {
        double ramp = 0.15;
        double peak = 1 / (1 - ramp);
        if (u < ramp) return peak * u * u / (2 * ramp);
        if (u > 1 - ramp) return 1 - peak * (1 - u) * (1 - u) / (2 * ramp);
        return peak * (u - ramp / 2);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double[] lerp(double[] a, double[] b, double t) {
        return new double[]{lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    /** Unit horizontal direction of {@code v}, or {@code fallback} when it is (nearly) vertical. */
    private static double[] horizontal(double[] v, double[] fallback) {
        double l = Math.hypot(v[0], v[2]);
        return l < 1e-3 ? fallback : new double[]{v[0] / l, 0, v[2] / l};
    }

    private static double[] add(double[] o, double[] a, double ka) {
        return new double[]{o[0] + a[0] * ka, o[1] + a[1] * ka, o[2] + a[2] * ka};
    }

    private static double[] add(double[] o, double[] a, double ka, double[] b, double kb) {
        return add(add(o, a, ka), b, kb);
    }

    private static double[] add(double[] o, double[] a, double ka, double[] b, double kb, double[] c, double kc) {
        return add(add(add(o, a, ka), b, kb), c, kc);
    }
}
