package com.runemagic.client.vfx;

import java.util.Arrays;

/**
 * The solid geometry of a {@link VfxSculpt}: quads of 4 vertices of {x, y, z, nx, ny, nz, red, green, blue, glow}, with
 * smooth normals within each surface. +x is the side, +y up, +z forward. Free of Minecraft types.
 */
public final class SculptGeom {

    static final int STRIDE = 10;

    /** The colour of a surface at u (round it) and v (along it), 0 to 1 each. */
    public interface Paint {
        int rgb(double u, double v);
    }

    private float[] data = new float[4096];
    private int size;

    /** The vertices, once built. */
    public float[] vertices() {
        return Arrays.copyOf(data, size);
    }

    /**
     * A surface through a grid of points.
     *
     * @param rows  rows[along][around] = {x, y, z}
     * @param round whether the last column joins the first
     * @param glow  0: lit like a solid, 1: shines by itself
     */
    public SculptGeom surface(double[][][] rows, boolean round, double glow, Paint paint) {
        int n = rows.length, m = rows[0].length;
        double[][][] normal = new double[n][m][3];
        for (int j = 0; j + 1 < n; j++) {
            for (int i = 0; i < (round ? m : m - 1); i++) {
                int k = (i + 1) % m;
                double[] a = rows[j][i], b = rows[j][k], c = rows[j + 1][k], d = rows[j + 1][i];
                double[] f = cross(sub(c, a), sub(d, b));
                for (double[] at : new double[][]{normal[j][i], normal[j][k], normal[j + 1][k], normal[j + 1][i]}) {
                    for (int q = 0; q < 3; q++) at[q] += f[q];
                }
            }
        }
        // the corners of a pole are one point: they share one normal
        for (int j : new int[]{0, n - 1}) {
            if (dist(rows[j][0], rows[j][m / 2]) > 1e-6) continue;
            double[] sum = new double[3];
            for (double[] v : normal[j]) for (int q = 0; q < 3; q++) sum[q] += v[q];
            Arrays.fill(normal[j], sum);
        }
        for (int j = 0; j + 1 < n; j++) {
            for (int i = 0; i < (round ? m : m - 1); i++) {
                int k = (i + 1) % m;
                double u0 = i / (double) (round ? m : m - 1), u1 = (i + 1) / (double) (round ? m : m - 1);
                double v0 = j / (n - 1.0), v1 = (j + 1) / (n - 1.0);
                put(rows[j][i], normal[j][i], paint.rgb(u0, v0), glow);
                put(rows[j][k], normal[j][k], paint.rgb(u1, v0), glow);
                put(rows[j + 1][k], normal[j + 1][k], paint.rgb(u1, v1), glow);
                put(rows[j + 1][i], normal[j + 1][i], paint.rgb(u0, v1), glow);
            }
        }
        return this;
    }

    /** A round rod along a smooth curve through {@code path}; {@code radii} are spread over its length. */
    public SculptGeom tube(double[][] path, double[] radii, int sides, int steps, double glow, Paint paint) {
        double[][][] rows = new double[steps + 1][sides][];
        double[] side = null;
        for (int j = 0; j <= steps; j++) {
            double t = j / (double) steps;
            double[] p = curve(path, t);
            double[] along = unit(sub(curve(path, Math.min(1, t + 0.01)), curve(path, Math.max(0, t - 0.01))));
            // carried along the curve, so the rod does not twist
            double[] ref = side != null ? side : Math.abs(along[1]) > 0.9 ? new double[]{1, 0, 0} : cross(along, new double[]{0, 1, 0});
            double dot = ref[0] * along[0] + ref[1] * along[1] + ref[2] * along[2];
            side = unit(new double[]{ref[0] - along[0] * dot, ref[1] - along[1] * dot, ref[2] - along[2] * dot});
            double[] up = cross(side, along);
            double r = at(radii, t);
            for (int i = 0; i < sides; i++) {
                double a = i / (double) sides * Math.PI * 2, c = Math.cos(a) * r, s = Math.sin(a) * r;
                rows[j][i] = new double[]{p[0] + side[0] * c + up[0] * s, p[1] + side[1] * c + up[1] * s, p[2] + side[2] * c + up[2] * s};
            }
        }
        return surface(rows, true, glow, paint);
    }

    /** An egg of half sizes {@code rx}, {@code ry}, {@code rz}. */
    public SculptGeom egg(double x, double y, double z, double rx, double ry, double rz, double glow, Paint paint) {
        double[][][] rows = new double[13][22][];
        for (int j = 0; j < 13; j++) {
            double e = (j / 12.0 - 0.5) * Math.PI;
            for (int i = 0; i < 22; i++) {
                double a = i / 22.0 * Math.PI * 2;
                rows[j][i] = new double[]{x + rx * Math.cos(a) * Math.cos(e), y + ry * Math.sin(e), z + rz * Math.sin(a) * Math.cos(e)};
            }
        }
        return surface(rows, true, glow, paint);
    }

    private void put(double[] p, double[] normal, int rgb, double glow) {
        if (size + STRIDE > data.length) data = Arrays.copyOf(data, data.length * 2);
        double[] n = unit(normal);
        for (double v : new double[]{p[0], p[1], p[2], n[0], n[1], n[2],
                (rgb >> 16 & 255) / 255.0, (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0, glow}) {
            data[size++] = (float) v;
        }
    }

    // ---- shared arithmetic ----

    /** The point at {@code t} (0 to 1) of the smooth curve through {@code p} (Catmull-Rom). */
    public static double[] curve(double[][] p, double t) {
        double x = Math.max(0, Math.min(1, t)) * (p.length - 1);
        int i = Math.min(p.length - 2, (int) x);
        double f = x - i;
        double[] a = p[Math.max(0, i - 1)], b = p[i], c = p[i + 1], d = p[Math.min(p.length - 1, i + 2)];
        double[] out = new double[b.length];
        for (int q = 0; q < out.length; q++) {
            out[q] = 0.5 * (2 * b[q] + (c[q] - a[q]) * f + (2 * a[q] - 5 * b[q] + 4 * c[q] - d[q]) * f * f
                    + (3 * b[q] - a[q] - 3 * c[q] + d[q]) * f * f * f);
        }
        return out;
    }

    private static double at(double[] v, double t) {
        double x = t * (v.length - 1);
        int i = Math.min(v.length - 2, (int) x);
        return v[i] + (v[i + 1] - v[i]) * (x - i);
    }

    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) {
            int x = a >> s & 255, y = b >> s & 255;
            out |= (int) Math.round(x + (y - x) * t) << s;
        }
        return out;
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double dist(double[] a, double[] b) {
        double[] d = sub(a, b);
        return Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
    }

    private static double[] unit(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return l < 1e-12 ? new double[]{0, 1, 0} : new double[]{v[0] / l, v[1] / l, v[2] / l};
    }
}
