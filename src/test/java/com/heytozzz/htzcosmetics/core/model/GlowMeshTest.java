package com.heytozzz.htzcosmetics.core.model;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The glow follows the visible pixels: never over them, always next to them, never out of reach. */
class GlowMeshTest {
    private static final int F = GlowMesh.QUAD_FLOATS;

    private static boolean[] pixels(String... rows) {
        StringBuilder all = new StringBuilder();
        for (String row : rows) all.append(row);
        boolean[] out = new boolean[all.length()];
        for (int i = 0; i < out.length; i++) out[i] = all.charAt(i) == '#';
        return out;
    }

    private static boolean covers(float[] mesh, float a, float b) {
        int n = 0;
        for (int i = 0; i < mesh.length; i += F) {
            if (a > mesh[i] && a < mesh[i + 2] && b > mesh[i + 1] && b < mesh[i + 3]) n++;
        }
        assertTrue(n < 2, "quads overlap");
        return n == 1;
    }

    @Test
    void solidRectangleIsAFrame() {
        float[] mesh = GlowMesh.build(pixels("###", "###"), 3, 2, 3, 2, 1);
        assertEquals(8 * F, mesh.length);
        assertFalse(covers(mesh, 1.5F, 0.9F));
        assertTrue(covers(mesh, -0.5F, 1.1F));
        assertTrue(covers(mesh, 3.5F, 2.5F));
    }

    @Test
    void invisiblePixelsAreNotPartOfTheShape() {
        // A lone pixel in the corner of a big see-through face: nothing glows at the far side.
        float[] mesh = GlowMesh.build(pixels("#.......", "........", "........", "........"), 8, 4, 8, 4, 1);
        assertTrue(covers(mesh, 1.5F, 0.5F));
        assertFalse(covers(mesh, 0.5F, 0.5F));
        assertFalse(covers(mesh, 8.4F, 0.5F));
        assertFalse(covers(mesh, 4.5F, 4.4F));
        assertEquals(0, GlowMesh.build(new boolean[32], 8, 4, 8, 4, 1).length);
    }

    @Test
    void anyShape() {
        Random random = new Random(5);
        for (int round = 0; round < 60; round++) {
            int nx = 1 + random.nextInt(9);
            int ny = 1 + random.nextInt(9);
            boolean[] visible = new boolean[nx * ny];
            for (int i = 0; i < visible.length; i++) visible[i] = random.nextInt(3) == 0;
            float width = 0.4F + random.nextFloat() * 2;
            float[] mesh = GlowMesh.build(visible, nx, ny, nx, ny, width);
            for (int i = 0; i < 300; i++) {
                float a = random.nextFloat() * (nx + 6) - 3;
                float b = random.nextFloat() * (ny + 6) - 3;
                double near = Double.MAX_VALUE;
                for (int p = 0; p < visible.length; p++) {
                    if (!visible[p]) continue;
                    double da = Math.max(0, Math.max(p % nx - a, a - p % nx - 1));
                    double db = Math.max(0, Math.max(p / nx - b, b - p / nx - 1));
                    near = Math.min(near, Math.hypot(da, db));
                }
                boolean covered = covers(mesh, a, b);
                if (near == 0) assertFalse(covered, "over a visible pixel");
                else if (near < width * 0.6) assertTrue(covered, "gap next to a visible pixel");
                else if (near > width * 1.5 + 1) assertFalse(covered, "too far");
            }
            for (int i = 0; i < mesh.length; i++) {
                if (i % F >= 4) assertTrue(mesh[i] >= 0.5F && mesh[i] <= 1, "texture coordinate");
            }
        }
    }
}
