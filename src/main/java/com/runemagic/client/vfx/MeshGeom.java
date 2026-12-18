package com.runemagic.client.vfx;

/**
 * Unit meshes for {@link VfxMesh}, as quads of 4 vertices of {x, y, z, u, v, nx, ny, nz}. The axis is +y, the radius 1
 * and the height 1; u runs around, v along. Free of Minecraft types.
 */
final class MeshGeom {

    static final int STRIDE = 8, QUAD = 4 * STRIDE;

    private MeshGeom() {
    }

    /**
     * @param ratio CONE: the radius at the top over the radius at the bottom; TORUS: the tube radius; DISC: the inner
     *              radius; unused for DOME and CYLINDER
     */
    static float[] build(VfxMesh.Shape shape, int around, int along, double ratio) {
        around = Math.max(3, around);
        along = shape == VfxMesh.Shape.CYLINDER || shape == VfxMesh.Shape.CONE || shape == VfxMesh.Shape.DISC
                ? 1 : Math.max(2, along);
        float[] out = new float[around * along * QUAD];
        int[][] corners = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        int at = 0;
        for (int j = 0; j < along; j++) {
            for (int i = 0; i < around; i++) {
                for (int[] c : corners) {
                    double u = (i + c[0]) / (double) around, v = (j + c[1]) / (double) along;
                    vertex(out, at, shape, u, v, ratio);
                    at += STRIDE;
                }
            }
        }
        return out;
    }

    private static void vertex(float[] out, int at, VfxMesh.Shape shape, double u, double v, double ratio) {
        double a = u * Math.PI * 2, c = Math.cos(a), s = Math.sin(a);
        double x, y, z, nx, ny, nz;
        switch (shape) {
            case DOME -> {
                double e = v * Math.PI / 2, ce = Math.cos(e);
                x = nx = c * ce;
                y = ny = Math.sin(e);
                z = nz = s * ce;
            }
            case CYLINDER, CONE -> {
                double r = shape == VfxMesh.Shape.CONE ? 1 + (ratio - 1) * v : 1;
                x = c * r;
                y = v;
                z = s * r;
                nx = c;
                ny = 0;
                nz = s;
            }
            case DISC -> {
                double r = ratio + (1 - ratio) * v;
                x = c * r;
                y = 0;
                z = s * r;
                nx = 0;
                ny = 1;
                nz = 0;
            }
            default -> { // TORUS
                double b = v * Math.PI * 2, cb = Math.cos(b), sb = Math.sin(b);
                x = c * (1 + ratio * cb);
                y = ratio * sb;
                z = s * (1 + ratio * cb);
                nx = c * cb;
                ny = sb;
                nz = s * cb;
            }
        }
        float[] p = {(float) x, (float) y, (float) z, (float) u, (float) v, (float) nx, (float) ny, (float) nz};
        System.arraycopy(p, 0, out, at, STRIDE);
    }
}
