package com.runemagic.client.vfx;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Static, ground-bound strokes for decals. Probe the surface once, never during a frame. */
final class GroundTrace {
    enum Kind { CHIP, FRACTURE, FURROW }

    record Point(double x, double z) {
        Point add(double dx, double dz) { return new Point(x + dx, z + dz); }
    }

    /** One horizontal quad. The two half widths and arrival times continue across a block edge. */
    record Strip(Point a, Point b, double y, Point side, double startWidth, double endWidth, double start, double end, double heat) {
        double length() { return Math.hypot(b.x - a.x, b.z - a.z); }
    }

    final Kind kind;
    final List<Strip> strips = new ArrayList<>();
    private final int limit;
    private final TileMath.Height ground;
    /** Strips that may be added now: the limit, except while a long cut is being measured. */
    private int room;
    private int probes;

    GroundTrace(Kind kind, int limit, TileMath.Height ground) {
        this.kind = kind;
        this.limit = limit;
        this.room = limit;
        this.ground = ground;
    }

    /** Two crossing beams can have the same midpoint. Only a retraced cut shares its start. */
    boolean samePattern(GroundTrace other) {
        if (kind != other.kind) return false;
        if (kind != Kind.FURROW) return true;
        return !strips.isEmpty() && !other.strips.isEmpty()
                && strips.getFirst().a().equals(other.strips.getFirst().a());
    }

    /** A cut may cross several blocks. Split at steps, coalesce level neighbours, skip unsupported cells. */
    void cut(Point a, Point b, double w0, double w1, double start, double end, double heat) {
        double dx = b.x - a.x, dz = b.z - a.z, len = Math.hypot(dx, dz);
        if (len < 1e-5 || strips.size() >= room) return;
        Point side = new Point(-dz / len, dx / len);
        double tx = boundary(a.x, dx), tz = boundary(a.z, dz);
        double begin = 0, y = Double.NaN;
        for (double t = 0; t < 1 && strips.size() < room; ) {
            if (++probes > 6 * limit + 8) return;
            double next = Math.min(1, Math.min(tx, tz));
            double mid = (t + next) * 0.5;
            double h = ground.at(a.x + dx * mid, a.z + dz * mid);
            if (t > 0 && Double.compare(y, h) != 0) {
                span(a, dx, dz, side, begin, t, y, w0, w1, start, end, heat);
                begin = t;
            }
            y = h;
            if (next == 1) span(a, dx, dz, side, begin, next, y, w0, w1, start, end, heat);
            if (tx <= next) tx += 1 / Math.abs(dx);
            if (tz <= next) tz += 1 / Math.abs(dz);
            t = next;
        }
    }

    private static double boundary(double x, double step) {
        if (Math.abs(step) < 1e-9) return Double.POSITIVE_INFINITY;
        return ((step > 0 ? Math.floor(x) + 1 : Math.ceil(x) - 1) - x) / step;
    }

    private void span(Point a, double dx, double dz, Point side, double u, double v, double y,
                      double w0, double w1, double start, double end, double heat) {
        if (!Double.isFinite(y) || v - u < 1e-6 || strips.size() >= room) return;
        Point p = new Point(a.x + dx * u, a.z + dz * u);
        Point q = new Point(a.x + dx * v, a.z + dz * v);
        strips.add(new Strip(p, q, y, side, w0 + u * (w1 - w0), w0 + v * (w1 - w0),
                start + u * (end - start), start + v * (end - start), heat));
    }

    private record Cut(int step, Point a, Point b, double w0, double w1, double start, double end, double heat) {}

    /**
     * Unequal stress lines. A side branch grows from a real joint, after the main split passes it. All arms are cut one
     * step at a time, side branches last: on rough ground a short budget makes a smaller star, never a lopsided one.
     */
    void fracture(int seed, Point at, double radius) {
        Random random = new Random(seed ^ 0xC4AC ^ (31L * Math.round(at.x * 8) + Math.round(at.z * 8)));
        boolean large = kind == Kind.FRACTURE;
        int n = large ? 6 : Math.clamp(limit / 3, 2, 5);
        int steps = large ? limit < 60 ? 5 : 7 : Math.clamp(limit / n, 2, 4);
        double turn = random.nextDouble() * Math.PI * 2;
        List<Cut> cuts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double angle = turn + (i + random.nextDouble() * 0.55) * Math.PI * 2 / n;
            double len = radius * (0.46 + 0.48 * random.nextDouble()) / steps;
            double root = (large ? 0.26 : Math.min(0.15, radius * 0.07)) * (0.75 + 0.5 * random.nextDouble());
            Point p = at;
            double width = root;
            for (int j = 0; j < steps; j++) {
                double a = angle + (random.nextDouble() - 0.5) * 0.97;
                Point q = p.add(Math.cos(a) * len, Math.sin(a) * len);
                double t = (j + 1.0) / steps;
                double next = root * (1 - 0.9 * t) * (0.75 + random.nextDouble() * 0.5);
                cuts.add(new Cut(j, p, q, width, next, j / (double) steps, t, 0.75 + 0.25 * random.nextDouble()));
                if (large && (j == 1 || j == 3)) {
                    double branch = a + (random.nextBoolean() ? 1 : -1) * (0.6 + random.nextDouble() * 0.65);
                    Point elbow = q.add(Math.cos(branch) * len * 0.62, Math.sin(branch) * len * 0.62);
                    Point tip = elbow.add(Math.cos(branch * 0.5 + angle * 0.5) * len, Math.sin(branch * 0.5 + angle * 0.5) * len);
                    // a late branch still ends with the rest
                    double bend = Math.min(0.94, t + 0.12);
                    cuts.add(new Cut(steps + j, q, elbow, next * 0.7, next * 0.4, t, bend, 0.7));
                    cuts.add(new Cut(steps + j, elbow, tip, next * 0.4, 0.001, bend, Math.min(1, t + 0.29), 0.5));
                }
                width = next;
                p = q;
            }
        }
        cuts.sort(Comparator.comparingInt(Cut::step));
        for (Cut c : cuts) cut(c.a, c.b, c.w0, c.w1, c.start, c.end, c.heat);
    }

    /**
     * Follow the shot to its very end, then let short fractures escape on alternating banks with what is left. Over a
     * hill every step of the ground costs a strip: the shortest ones go first.
     */
    void furrow(int seed, Point from, Point to, float width) {
        Point d = new Point(to.x - from.x, to.z - from.z);
        double length = Math.hypot(d.x, d.z);
        if (length < 0.1) return;
        Random random = new Random(seed ^ 0xF077);
        Point across = new Point(-d.z / length, d.x / length);
        int n = Math.clamp((int) Math.ceil(length * 1.15), 3, Math.clamp(limit * 2 / 3 - 1, 3, 24));
        List<Cut> spurs = new ArrayList<>();
        Point p = from;
        double w = 0.015;
        room = Integer.MAX_VALUE;
        for (int i = 1; i <= n; i++) {
            double t = i / (double) n;
            double offset = i == n ? 0 : width * (random.nextDouble() - 0.5) * 0.25;
            Point q = from.add(d.x * t + across.x * offset, d.z * t + across.z * offset);
            double next = width * Math.sin(Math.PI * t) * (0.07 + 0.14 * random.nextDouble()) + 0.012;
            cut(p, q, w, next, (i - 1.0) / n, t, 0.45 + 0.55 * random.nextDouble());
            if (i % 3 == 1 && i < n) {
                double step = width * (i % 2 == 0 ? -0.5 : 0.5);
                Point spur = q.add(across.x * step + d.x * 0.65 / n, across.z * step + d.z * 0.65 / n);
                spurs.add(new Cut(i, q, spur, next * 0.38, 0.002, t, Math.min(1, t + 0.12), 0.8));
            }
            p = q;
            w = next;
        }
        room = limit;
        thin();
        for (Cut c : spurs) cut(c.a, c.b, c.w0, c.w1, c.start, c.end, c.heat);
    }

    /** Drops the shortest strips until the budget holds, but never the two ends. */
    private void thin() {
        while (strips.size() > limit) {
            int least = 1;
            for (int i = 2; i < strips.size() - 1; i++) if (strips.get(i).length() < strips.get(least).length()) least = i;
            strips.remove(least);
        }
    }
}
