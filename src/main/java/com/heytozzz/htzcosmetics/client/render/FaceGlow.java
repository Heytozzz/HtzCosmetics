package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.model.GlowMesh;
import com.mojang.blaze3d.vertex.PoseStack;

import java.util.HashMap;
import java.util.Map;

/**
 * The glow of one face of a cube that has see-through pixels: it follows the pixels that show (see {@link GlowMesh}).
 * Positions are in the space of the cube's bone, in model units (pixels / 16). Render thread only.
 */
final class FaceGlow {
    private static final int MAX_WIDTHS = 8; // glow widths kept per face: a cosmetic's own and those of the auras

    /** One corner of the face, and the directions (length 1) of its two sides. */
    final float[] origin;
    final float[] alongA;
    final float[] alongB;
    final float[] normal;
    private final float lenA;
    private final float lenB;
    private final boolean[] visible;
    private final int nx;
    private final int ny;
    private final Map<Float, float[]> meshes = new HashMap<>();

    FaceGlow(float[] origin, float[] alongA, float[] alongB, float[] normal, float lenA, float lenB,
             boolean[] visible, int nx, int ny) {
        this.origin = origin;
        this.alongA = alongA;
        this.alongB = alongB;
        this.normal = normal;
        this.lenA = lenA;
        this.lenB = lenB;
        this.visible = visible;
        this.nx = nx;
        this.ny = ny;
    }

    /** Middle of the face along {@code axis} (0 = x, 1 = y, 2 = z). */
    float middle(int axis) {
        return origin[axis] + alongA[axis] * lenA / 2 + alongB[axis] * lenB / 2;
    }

    /** The quads for a glow {@code width} wide, worked out once. */
    float[] mesh(float width) {
        float[] mesh = meshes.get(width);
        if (mesh == null) {
            if (meshes.size() >= MAX_WIDTHS) meshes.clear();
            mesh = GlowMesh.build(visible, nx, ny, lenA, lenB, width);
            meshes.put(width, mesh);
        }
        return mesh;
    }

    /** Writes the glow in the face's own plane. */
    void write(PoseStack.Pose pose, GlowQueue.Out vertices, float width, int color) {
        float[] m = mesh(width);
        for (int q = 0; q < m.length; q += GlowMesh.QUAD_FLOATS) {
            // Both windings: the render type culls back faces.
            for (int side = 0; side < 2; side++) {
                for (int k = 0; k < 4; k++) {
                    int corner = side == 0 ? k : 3 - k;
                    float a = a(m, q, corner);
                    float b = b(m, q, corner);
                    vertices.vertex(pose, at(0, a, b), at(1, a, b), at(2, a, b), m[q + 4 + corner * 2],
                        m[q + 5 + corner * 2], color, normal[0], normal[1], normal[2]);
                }
            }
        }
    }

    float at(int axis, float a, float b) {
        return origin[axis] + alongA[axis] * a + alongB[axis] * b;
    }

    /** Position of a quad's corner, in the order of its texture coordinates. */
    static float a(float[] mesh, int quad, int corner) {
        return mesh[quad + (corner < 2 ? 0 : 2)];
    }

    static float b(float[] mesh, int quad, int corner) {
        return mesh[quad + (corner == 1 || corner == 2 ? 3 : 1)];
    }
}
