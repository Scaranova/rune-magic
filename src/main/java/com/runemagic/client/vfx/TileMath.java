package com.runemagic.client.vfx;

import java.util.ArrayList;
import java.util.List;

/** Cuts a square ground decal into one tile per block, each on its own ground. Free of Minecraft types. */
final class TileMath {

    /** Ground height at a point, or NaN where there is none. */
    interface Height {
        double at(double x, double z);
    }

    private TileMath() {
    }

    /** Tiles {x0, z0, x1, z1, y} covering the square of half side {@code half} at (cx, cz), nearest first. */
    static double[][] tiles(double cx, double cz, double half, Height height, int max) {
        List<double[]> out = new ArrayList<>();
        for (int bx = (int) Math.floor(cx - half); bx < cx + half; bx++) {
            for (int bz = (int) Math.floor(cz - half); bz < cz + half; bz++) {
                double x0 = Math.max(bx, cx - half), x1 = Math.min(bx + 1, cx + half);
                double z0 = Math.max(bz, cz - half), z1 = Math.min(bz + 1, cz + half);
                if (x1 - x0 < 0.02 || z1 - z0 < 0.02) continue;
                out.add(new double[]{x0, z0, x1, z1, 0});
            }
        }
        out.sort(java.util.Comparator.comparingDouble(t -> Math.hypot((t[0] + t[2]) / 2 - cx, (t[1] + t[3]) / 2 - cz)));
        List<double[]> kept = new ArrayList<>();
        for (double[] t : out) {
            if (kept.size() >= max) break;
            t[4] = height.at((t[0] + t[2]) / 2, (t[1] + t[3]) / 2);
            if (!Double.isNaN(t[4])) kept.add(t);
        }
        return kept.toArray(new double[0][]);
    }
}
