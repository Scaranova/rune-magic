package com.runemagic.client.vfx.setpiece;

import com.runemagic.client.vfx.SculptGeom;

/** The modelled shapes of the set pieces, built once. Free of Minecraft types. */
public final class Sculpts {

    /** Length of the axe's haft: its head is struck this far from the grip. */
    static final double AXE_REACH = 6.3;

    private static volatile float[] axe, dragon, jaw, ribs;

    private Sculpts() {
    }

    /** Builds the shapes off the render thread, so the first cast does not stutter. */
    public static void prepare() {
        Thread t = new Thread(() -> {
            axe();
            dragon();
            jaw();
            ribs();
        }, "runemagic-sculpts");
        t.setDaemon(true);
        t.start();
    }

    /** A mirrored pair of ice ribs. One unit either side of the spine, hooked back toward the caster. */
    static float[] ribs() {
        if (ribs != null) return ribs;
        SculptGeom g = new SculptGeom();
        for (int side : new int[]{-1, 1}) {
            double[][] curve = {
                    {side, -0.035, 0}, {side * 0.97, 0.42, 0.04}, {side * 0.78, 0.88, 0.02},
                    {side * 0.42, 1.17, -0.10}, {side * 0.07, 1.27, -0.34}
            };
            // Six flat colour bands make the cold face and the cutting edge read from either side.
            g.tube(curve, new double[]{0.105, 0.12, 0.087, 0.05, 0.004}, 6, 9, 0.08,
                    (u, v) -> SculptGeom.mix(u < 0.34 ? 0x4C86C6 : 0x8FD3F4, 0xD8F6FF, v * v));
        }
        return ribs = g.vertices();
    }

    // ---- the executioner's axe ----

    /** Grip at the origin, haft along +y, cutting edge towards +z. */
    public static float[] axe() {
        if (axe != null) return axe;
        SculptGeom g = new SculptGeom();
        double head = AXE_REACH;
        // the haft: dark wood, bound in leather at the grip, brass bands
        g.tube(new double[][]{{0, -0.9, 0.12}, {0, 1.2, -0.05}, {0, 4, 0.06}, {0, head + 1.2, 0}}, new double[]{0.2, 0.17, 0.17, 0.2}, 10, 60, 0,
                (u, v) -> v < 0.3 ? ((int) Math.floor(v * 60 + u * 2) % 2 == 0 ? 0x5A2A20 : 0x3A1812)
                        : Math.abs(v - 0.32) < 0.02 || Math.abs(v - 0.62) < 0.015 ? 0xE0A440 : SculptGeom.mix(0x4A2E1C, 0x2E1A10, Math.abs(Math.sin(u * 9 + v * 40))));
        g.egg(0, -1.05, 0.14, 0.34, 0.36, 0.34, 0, (u, v) -> 0xD89A38);
        // the socket and its cap
        g.tube(new double[][]{{0, head - 1.15, 0}, {0, head, 0}, {0, head + 1.15, 0}}, new double[]{0.3, 0.42, 0.46, 0.42, 0.3}, 12, 12, 0,
                (u, v) -> v < 0.12 || v > 0.88 ? 0xE8AC48 : 0x4A4E5A);
        g.egg(0, head + 1.2, 0, 0.26, 0.22, 0.26, 0, (u, v) -> 0xD89A38);
        // a short hammer poll behind
        g.tube(new double[][]{{0, head, -0.2}, {0, head, -0.6}, {0, head, -1.0}}, new double[]{0.36, 0.3, 0.42}, 8, 8, 0,
                (u, v) -> v > 0.8 ? 0xE8AC48 : 0x5A606E);
        g.egg(0, head, -1.0, 0.42, 0.42, 0.12, 0, (u, v) -> 0x8A92A2);
        // the blade: thick dark cheek, bright bevel, white-hot edge
        g.surface(blade(0, 0.7, 14), true, 0, (u, v) -> SculptGeom.mix(0x4A5060, 0x868EA0, v));
        g.surface(blade(0.7, 0.74, 2), true, 0, (u, v) -> 0x20222A);
        g.surface(blade(0.74, 0.955, 6), true, 0, (u, v) -> SculptGeom.mix(0xB4BCCA, 0xF2F6FF, v));
        g.surface(blade(0.955, 1.0, 3), true, 1, (u, v) -> SculptGeom.mix(0xFF8A20, 0xFFF4D0, v));
        // a brass cog set in either cheek
        for (int s = -1; s <= 1; s += 2) {
            double[][] ring = new double[33][];
            for (int i = 0; i <= 32; i++) {
                double a = i / 32.0 * Math.PI * 2, r = 0.5 + (i / 2 % 2 == 0 ? 0.13 : 0);
                ring[i] = new double[]{s * 0.2, head + Math.cos(a) * r, 1.3 + Math.sin(a) * r};
            }
            g.tube(ring, new double[]{0.07, 0.07}, 6, 64, 0, (u, v) -> 0xF0B048);
            g.egg(s * 0.2, head, 1.3, 0.1, 0.2, 0.2, 1, (u, v) -> 0xFFA030);
        }
        return axe = g.vertices();
    }

    /** The part of the blade from {@code from} (0: the socket) to {@code to} (1: the edge), as loops round its section. */
    private static double[][][] blade(double from, double to, int steps) {
        int half = 15;
        double[][][] rows = new double[steps + 1][half * 2][];
        for (int j = 0; j <= steps; j++) {
            double u = from + (to - from) * j / steps;
            double thick = u < 0.74 ? 0.2 - 0.08 * u : 0.14 * (1 - u) / 0.26;
            for (int i = 0; i < half * 2; i++) {
                int s = i < half ? 1 : -1;
                double v = (i < half ? i : half * 2 - 1 - i) / (half - 1.0) * 2 - 1;
                // the beard hangs lower than the toe rises
                double tall = 0.8 + (v < 0 ? 2.9 : 2.1) * Math.pow(u, 2);
                double z = 0.25 + u * (3.3 - 1.25 * v * v * u);
                rows[j][i] = new double[]{s * thick, AXE_REACH + v * tall, z};
            }
        }
        return rows;
    }

    // ---- the forge dragon ----

    private static final int HIDE = 0x64180E, SEAM = 0x1C0604, PLATE = 0x8E3416, BELLY = 0x8A5634, BONE = 0xF2DFB4, HORN = 0x2E2420;

    /** z, half width, top, bottom of the head from nape to snout. */
    private static final double[][] SKULL = {{-3.6, 1.25, 1.5, -1.2}, {-2.7, 1.65, 2.15, -0.95}, {-1.7, 2.0, 2.5, -0.55}, {-0.7, 1.85, 2.4, -0.15},
            {0.3, 1.4, 1.8, 0.0}, {1.4, 1.12, 1.42, 0.05}, {2.5, 1.0, 1.22, 0.0}, {3.5, 1.06, 1.3, -0.1}, {4.2, 0.8, 1.05, -0.15}, {4.65, 0.3, 0.6, 0.05}};
    /** The same of the lower jaw, from its hinge (the origin) forward. */
    private static final double[][] JAW = {{-0.9, 1.1, 0.1, -0.7}, {0.2, 1.5, 0.05, -1.05}, {1.4, 1.25, 0, -0.85}, {2.8, 0.95, -0.02, -0.62},
            {4.2, 0.85, 0.02, -0.6}, {5.2, 0.62, 0.1, -0.5}, {5.7, 0.2, 0.05, -0.2}};
    /** Where the jaw hangs, in the head's own frame. */
    static final double HINGE_Y = -0.35, HINGE_Z = -1.6;

    /** Mouth at the origin, snout towards +z: the head with its horns, eyes and upper teeth, on its neck. */
    public static float[] dragon() {
        if (dragon != null) return dragon;
        SculptGeom g = new SculptGeom();
        g.surface(loft(SKULL, 44, 64, true), true, 0, (u, v) -> hide(u, v, 22, 30, v > 0.97 ? 0.2 : 0));
        // the neck rears up behind out of the ground, with a crest
        double[][] neck = {{0, 0.5, -2.2}, {0, 0.7, -4.2}, {0, -0.4, -6.4}, {0, -2.9, -7.0}, {0, -6.5, -5.6}};
        g.tube(neck, new double[]{1.35, 1.5, 1.6, 1.9, 2.3}, 32, 60, 0, (u, v) -> {
            boolean belly = Math.sin(u * Math.PI * 2) < -0.5;
            return belly ? ((int) (v * 26) % 2 == 0 ? BELLY : 0x5A3420) : hide(u, v, 18, 34, 0);
        });
        for (int k = 0; k < 8; k++) {
            double t = 0.06 + k * 0.1;
            double[] p = SculptGeom.curve(neck, t), q = SculptGeom.curve(neck, t + 0.03);
            double dy = q[1] - p[1], dz = q[2] - p[2], l = Math.hypot(dy, dz), uy = -dz / l, uz = dy / l, r = 1.25 + t * 0.7, h = 1.35 - k * 0.07;
            horn(g, new double[][]{{0, p[1] + uy * r, p[2] + uz * r}, {0, p[1] + uy * (r + h * 0.7) + dy / l * 0.2, p[2] + uz * (r + h * 0.7) + dz / l * 0.2},
                    {0, p[1] + uy * (r + h) + dy / l * 0.9, p[2] + uz * (r + h) + dz / l * 0.9}}, 0.36);
        }
        // the crest down the snout
        for (int k = 0; k < 4; k++) {
            double z = 3.3 - k * 0.85, y = 1.15 + k * 0.17;
            horn(g, new double[][]{{0, y, z}, {0, y + 0.4, z - 0.2}, {0, y + 0.62, z - 0.65}}, 0.22);
        }
        for (int s = -1; s <= 1; s += 2) {
            // great horns sweeping back and up, a lower pair, and the cheek's frill
            horn(g, new double[][]{{s * 1.05, 1.95, -2.1}, {s * 1.8, 3.0, -3.6}, {s * 2.5, 3.5, -5.4}, {s * 2.5, 4.7, -7.1}}, 0.58);
            horn(g, new double[][]{{s * 1.7, 1.1, -2.2}, {s * 2.6, 1.3, -3.4}, {s * 3.1, 1.9, -4.8}}, 0.38);
            horn(g, new double[][]{{s * 1.7, 0.3, -2.0}, {s * 2.5, 0.0, -2.9}, {s * 2.9, 0.1, -4.0}}, 0.3);
            horn(g, new double[][]{{s * 1.4, -0.4, -2.2}, {s * 2.0, -0.9, -2.9}, {s * 2.2, -1.1, -3.8}}, 0.24);
            // a heavy brow over a slit eye
            g.tube(new double[][]{{s * 0.75, 1.62, 1.15}, {s * 1.32, 2.0, 0.2}, {s * 1.75, 2.35, -0.9}, {s * 2.2, 3.0, -2.2}}, new double[]{0.1, 0.36, 0.4, 0.03}, 10, 20, 0,
                    (u, v) -> SculptGeom.mix(PLATE, SEAM, v * 0.7));
            g.egg(s * 1.5, 1.5, -0.1, 0.3, 0.34, 0.62, 0, (u, v) -> 0x140402);
            g.egg(s * 1.57, 1.5, -0.04, 0.3, 0.25, 0.48, 1, (u, v) -> SculptGeom.mix(0xFFF0A0, 0xFF9010, Math.abs(v - 0.5) * 2));
            g.egg(s * 1.82, 1.5, 0.02, 0.07, 0.24, 0.08, 1, (u, v) -> 0x200400);
            // nostrils, lit from within
            g.egg(s * 0.62, 1.12, 3.75, 0.3, 0.26, 0.4, 0, (u, v) -> PLATE);
            g.egg(s * 0.78, 1.16, 3.95, 0.16, 0.13, 0.2, 1, (u, v) -> 0xFF7A18);
            // the cheek, stretched over the hinge of the jaw
            g.egg(s * 1.35, -0.35, -1.75, 0.5, 0.95, 1.15, 0, (u, v) -> SculptGeom.mix(0x4A120A, 0x7A2A14, v));
            // upper teeth: small ones, then two fangs
            for (int k = 0; k < 9; k++) {
                double z = 0.2 + k * 0.45, f = k == 7 ? 1.25 : k == 4 ? 0.95 : 0.5 + (k % 2) * 0.14;
                double x = s * (width(SKULL, z) - 0.2);
                tooth(g, new double[][]{{x, 0.2, z}, {x * 1.03, 0.1 - f * 0.6, z + 0.06}, {x * 0.97, 0.05 - f, z - 0.06}}, 0.12 + f * 0.09);
            }
        }
        // the fire in the throat
        g.egg(0, -0.1, -1.7, 0.95, 0.6, 1.2, 1, (u, v) -> SculptGeom.mix(0xFFE890, 0xFF6A10, Math.abs(v - 0.5) * 2.2));
        return dragon = g.vertices();
    }

    /** The lower jaw, its hinge at the origin, shut along +z. */
    public static float[] jaw() {
        if (jaw != null) return jaw;
        SculptGeom g = new SculptGeom();
        g.surface(loft(JAW, 36, 44, false), true, 0, (u, v) -> Math.sin(u * Math.PI * 2) > 0.5 ? 0x4A0E08
                : Math.sin(u * Math.PI * 2) < -0.72 ? ((int) (v * 20) % 2 == 0 ? BELLY : 0x5A3420) : hide(u, v, 18, 22, 0));
        g.tube(new double[][]{{0, 0.1, 0}, {0, 0.3, 1.6}, {0, 0.22, 3.2}, {0, 0.55, 4.5}}, new double[]{0.5, 0.48, 0.36, 0.05}, 10, 16, 0.6,
                (u, v) -> SculptGeom.mix(0xFF8030, 0xB02010, v));
        for (int s = -1; s <= 1; s += 2) {
            for (int k = 0; k < 8; k++) {
                double z = 1.7 + k * 0.47, f = k == 6 ? 1.05 : 0.45 + (k % 2) * 0.16, x = s * (width(JAW, z) - 0.16);
                tooth(g, new double[][]{{x, -0.1, z}, {x * 1.04, f * 0.6, z + 0.05}, {x, f, z - 0.05}}, 0.12 + f * 0.08);
            }
            horn(g, new double[][]{{s * 0.5, -0.5, 4.4}, {s * 0.6, -1.0, 4.2}, {s * 0.65, -1.3, 3.6}}, 0.2);
            horn(g, new double[][]{{s * 1.2, -0.6, 0.6}, {s * 1.7, -1.1, 0.1}, {s * 1.9, -1.3, -0.8}}, 0.26);
        }
        return jaw = g.vertices();
    }

    private static void horn(SculptGeom g, double[][] path, double r) {
        g.tube(path, new double[]{r, r * 0.8, r * 0.5, 0.01}, 10, 22, 0,
                (u, v) -> SculptGeom.mix((int) (v * 22) % 2 == 0 ? HORN : 0x4A3A30, 0xC89A60, (v - 0.35) * 1.3));
    }

    private static void tooth(SculptGeom g, double[][] path, double r) {
        g.tube(path, new double[]{r, r * 0.7, 0.01}, 7, 5, 0, (u, v) -> SculptGeom.mix(0xB08A58, BONE, v * 2));
    }

    /** Overlapping scales, {@code round} round the body and {@code along} down it, the odd seam still molten. */
    private static int hide(double u, double v, int round, int along, double plain) {
        double row = v * along;
        double column = u * round + ((int) row % 2) * 0.5;
        double a = Math.abs(column - Math.floor(column) - 0.5) * 2, b = row - Math.floor(row);
        double edge = Math.max(a * a, b * b * b);
        boolean back = Math.sin(u * Math.PI * 2) > 0.35;
        return SculptGeom.mix(back ? PLATE : HIDE, SEAM, edge * (0.9 - plain));
    }

    private static double width(double[][] profile, double z) {
        for (int i = 1; i < profile.length; i++) {
            if (z <= profile[i][0]) {
                double t = (z - profile[i - 1][0]) / (profile[i][0] - profile[i - 1][0]);
                return profile[i - 1][1] + (profile[i][1] - profile[i - 1][1]) * t;
            }
        }
        return 0.3;
    }

    /** A body from a profile of z, half width, top and bottom: domed above ({@code dome}) or below, flat on the other side. */
    private static double[][][] loft(double[][] profile, int around, int along, boolean dome) {
        double[][][] rows = new double[along + 1][around][];
        for (int j = 0; j <= along; j++) {
            double[] p = SculptGeom.curve(profile, j / (double) along);
            double mid = dome ? p[3] + (p[2] - p[3]) * 0.3 : p[2] - (p[2] - p[3]) * 0.3;
            for (int i = 0; i < around; i++) {
                double a = i / (double) around * Math.PI * 2, c = Math.cos(a), s = Math.sin(a);
                double wide = Math.signum(c) * Math.pow(Math.abs(c), 0.75);
                double tall = Math.signum(s) * Math.pow(Math.abs(s), 0.85);
                double y = mid + (s > 0 ? p[2] - mid : mid - p[3]) * tall;
                // the ends close to a point
                double shut = j == 0 || j == along ? 0 : 1;
                rows[j][i] = new double[]{wide * p[1] * shut, mid + (y - mid) * shut, p[0]};
            }
        }
        return rows;
    }
}
