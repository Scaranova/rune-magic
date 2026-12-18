package com.runemagic.client.vfx;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The Vec3 side of the VFX maths (arcs, fan directions); kept apart so {@link FxMath} stays plain Java for unit tests. */
public final class FxGeom {

    private FxGeom() {}

    /**
     * A jagged arc from {@code a} to {@code b}: {@code segments} pieces (6 to 12), each inner point pushed sideways by
     * up to {@code jitter} of the length (8 % at high rpm, 15 % at low), never at the ends.
     */
    public static List<Vec3> arc(Vec3 a, Vec3 b, int segments, double jitter, Random rnd) {
        segments = Math.max(2, segments);
        Vec3 d = b.subtract(a);
        double len = d.length();
        List<Vec3> out = new ArrayList<>(segments + 1);
        out.add(a);
        if (len < 1e-6) {
            out.add(b);
            return out;
        }
        Vec3 n = d.scale(1 / len);
        Vec3 s1 = n.cross(Math.abs(n.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 s2 = n.cross(s1).normalize();
        double amp = jitter * len;
        for (int i = 1; i < segments; i++) {
            double t = i / (double) segments;
            // envelope: 0 at the ends, 1 in the middle, so the arc meets its targets
            double env = Math.sin(Math.PI * t);
            double ang = rnd.nextDouble() * Math.PI * 2;
            double r = amp * env * (0.4 + 0.6 * rnd.nextDouble());
            out.add(a.add(d.scale(t)).add(s1.scale(Math.cos(ang) * r)).add(s2.scale(Math.sin(ang) * r)));
        }
        out.add(b);
        return out;
    }

    /** Unit direction {@code theta} off {@code look}, turned {@code phi} around it ({@code right}, {@code up} span the plane). */
    public static Vec3 off(Vec3 look, Vec3 right, Vec3 up, double theta, double phi) {
        Vec3 side = right.scale(Math.cos(phi)).add(up.scale(Math.sin(phi)));
        return look.scale(Math.cos(theta)).add(side.scale(Math.sin(theta))).normalize();
    }

    static List<Vec3> fork(List<Vec3> trunk, int joint, Vec3 reach, double jitter, long seed) {
        Vec3 root = trunk.get(joint);
        return arc(root, root.add(reach), 4, jitter, new Random(seed));
    }

    /** The wires meet at both terminals, even on a short bounce or a vertical Zenith strike. */
    static List<Vec3> winding(Vec3 from, Vec3 to, double phase) {
        double length = from.distanceTo(to);
        ShapeFx.Frame f = ShapeFx.Frame.of(to.subtract(from));
        int steps = FxMath.windingSteps(length);
        double turns = Math.min(3, length / 6);
        List<Vec3> points = new ArrayList<>(steps + 1);
        points.add(from);
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            double a = phase + t * turns * Math.PI * 2;
            double r = FxMath.windingRadius(length, t);
            points.add(from.lerp(to, t).add(f.right().scale(Math.cos(a) * r)).add(f.up().scale(Math.sin(a) * r)));
        }
        points.add(to);
        return points;
    }
}
