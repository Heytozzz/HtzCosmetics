package com.heytozzz.htzcosmetics.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * Soft glow around one cube of a cosmetic: every face of the cube gets a frame in its own plane that fades outwards
 * (nine-slice of a round soft texture, the middle left empty). Seen from any side, the frames together outline the
 * cube's real shape, so long or turned cubes glow along their length instead of inside a screen rectangle, and
 * neighbouring cubes blend into one smooth glow.
 */
final class BoxGlow {
    private static final float[] UVS = {0.0F, 0.5F, 0.5F, 1.0F};
    // Render thread only: scratch.
    private static final float[] EDGES_U = new float[4];
    private static final float[] EDGES_V = new float[4];
    private static final float[] P = new float[3];

    private BoxGlow() {
    }

    /**
     * Writes the frames of a box centred on the pose origin.
     *
     * @param half  half size in model units (pixels / 16)
     * @param width how far the glow reaches beyond the cube, in model units
     */
    static void write(PoseStack.Pose pose, GlowQueue.Out vertices, float[] half, float width, int color) {
        for (int axis = 0; axis < 3; axis++) {
            int ua = (axis + 1) % 3;
            int va = (axis + 2) % 3;
            if (half[ua] <= 0 && half[va] <= 0) continue;
            EDGES_U[0] = -half[ua] - width;
            EDGES_U[1] = -half[ua];
            EDGES_U[2] = half[ua];
            EDGES_U[3] = half[ua] + width;
            EDGES_V[0] = -half[va] - width;
            EDGES_V[1] = -half[va];
            EDGES_V[2] = half[va];
            EDGES_V[3] = half[va] + width;
            for (int sign = -1; sign <= 1; sign += 2) {
                float plane = sign * half[axis];
                for (int col = 0; col < 3; col++) {
                    for (int row = 0; row < 3; row++) {
                        if (col == 1 && row == 1) continue; // the cube itself shows there
                        // Both windings: the render type culls back faces.
                        for (int side = 0; side < 2; side++) {
                            int c0 = side == 0 ? col : col + 1;
                            int c1 = side == 0 ? col + 1 : col;
                            vertex(pose, vertices, axis, ua, va, plane, c0, row, color);
                            vertex(pose, vertices, axis, ua, va, plane, c0, row + 1, color);
                            vertex(pose, vertices, axis, ua, va, plane, c1, row + 1, color);
                            vertex(pose, vertices, axis, ua, va, plane, c1, row, color);
                        }
                    }
                }
            }
        }
    }

    private static void vertex(PoseStack.Pose pose, GlowQueue.Out vertices, int axis, int ua, int va, float plane,
                               int u, int v, int color) {
        P[axis] = plane;
        P[ua] = EDGES_U[u];
        P[va] = EDGES_V[v];
        float nx = axis == 0 ? 1 : 0;
        float ny = axis == 1 ? 1 : 0;
        float nz = axis == 2 ? 1 : 0;
        vertices.vertex(pose, P[0], P[1], P[2], UVS[u], UVS[v], color, nx, ny, nz);
    }
}
