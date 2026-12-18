package com.runemagic.engine;

import java.util.List;

/**
 * How long a cast charges before it is ready, from its stress: the {@code cast_time} object of the spell rules. Two
 * piecewise-linear curves of {@code [stress, seconds]} points, one for ordinary casts and one for massive ones; before
 * the first point and after the last the end value holds. A wand's multiplier scales the result, within limits: a
 * massive cast stays between the first and last value of its curve, an ordinary one never exceeds the massive floor.
 */
public record CastTimeCurve(List<Point> points, List<Point> massive) {

    public record Point(double stress, double seconds) {
    }

    public static final CastTimeCurve DEFAULT = new CastTimeCurve(
            List.of(new Point(64, 0.4), new Point(128, 1.0), new Point(200, 1.8), new Point(400, 2.2)),
            List.of(new Point(200, 2.5), new Point(640, 4.0)));

    public CastTimeCurve {
        points = check("points", points);
        massive = check("massive_points", massive);
        if (points.get(points.size() - 1).seconds() > massive.get(0).seconds())
            throw new IllegalArgumentException("cast_time: an ordinary cast may not take longer than the quickest massive one");
    }

    private static List<Point> check(String name, List<Point> list) {
        if (list == null || list.isEmpty()) throw new IllegalArgumentException("cast_time: no " + name);
        Point last = new Point(-1, 0);
        for (Point p : list) {
            if (!(p.stress() > last.stress()) || !(p.seconds() >= last.seconds()))
                throw new IllegalArgumentException("cast_time: " + name + " must rise in stress and never fall in seconds");
            last = p;
        }
        return List.copyOf(list);
    }

    /** Seconds to charge a spell of this stress; 0 for no spell. */
    public double seconds(int stress, boolean isMassive, double wandMultiplier) {
        if (stress <= 0) return 0;
        if (!isMassive) return Math.min(at(points, stress) * wandMultiplier, massive.get(0).seconds());
        double s = at(massive, stress) * wandMultiplier;
        return Math.max(massive.get(0).seconds(), Math.min(s, massive.get(massive.size() - 1).seconds()));
    }

    /** 0 to 1: how big a charge looks, the curve's own time (no wand multiplier) over the longest one. */
    public double power(int stress, boolean isMassive) {
        return seconds(stress, isMassive, 1) / massive.get(massive.size() - 1).seconds();
    }

    private static double at(List<Point> list, double stress) {
        Point a = list.get(0);
        for (Point b : list) {
            if (stress <= b.stress()) {
                return b == a ? a.seconds() : a.seconds() + (b.seconds() - a.seconds()) * (stress - a.stress()) / (b.stress() - a.stress());
            }
            a = b;
        }
        return a.seconds();
    }
}
