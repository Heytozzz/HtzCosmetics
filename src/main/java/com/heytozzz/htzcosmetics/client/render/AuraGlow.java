package com.heytozzz.htzcosmetics.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Smooth glow around one body part, in the style of the vanilla "glowing" effect but depth tested (it never shows
 * through walls) and configurable.
 *
 * <p>How: a flat panel facing the camera is placed BEHIND the whole player. The panel is the part's outline as seen
 * from the camera, grown by the glow's width, drawn as a 3x3 grid (nine-slice) with a soft radial texture, so the
 * fade has the same width on every side and has round corners. Because it is behind the player, the player (and what
 * it wears) hides the panel's middle: only the glow around the silhouette shows, like an outline, and panels of
 * neighbouring parts blend into one smooth glow without gaps. In the world the panel is moved back along the line of
 * sight and grown to match, so it still lines up with the part on screen.
 */
final class AuraGlow {
    // Render thread only: scratch objects.
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Vector3f TO_CAMERA = new Vector3f();
    private static final Vector3f RIGHT = new Vector3f();
    private static final Vector3f UP = new Vector3f();
    private static final Vector3f TMP = new Vector3f();
    private static final float[] EDGES_A = new float[4];
    private static final float[] EDGES_B = new float[4];
    private static final float[] UVS = {0.0F, 0.5F, 0.5F, 1.0F};
    /** How far behind the part the panel goes in menus (model units), enough to be behind the whole player. */
    static final float BEHIND_PLAYER = 0.55F;
    /** In the world: how far behind the player's middle the panel goes (about the player's half thickness). */
    private static final float PLAYER_RADIUS = 0.32F;
    /**
     * The middle of the player being drawn, in camera space, or null (menus). With it, panels go just behind the
     * player instead of a fixed distance behind each part, so a wall or water right behind the player hides less.
     */
    static Vector3f playerCenter;
    private static final Vector3f CENTER = new Vector3f();

    private AuraGlow() {
    }

    /**
     * Computes the panel for a box centred on the current pose origin and writes its nine quads.
     *
     * @param half  half size of the box in model units (pixels / 16)
     * @param width how far the glow reaches beyond the silhouette, in model units
     * @param gui   true in menus (orthographic view), false in the world (camera at the origin of
     *              the camera-relative pose space)
     */
    static void write(PoseStack.Pose pose, GlowQueue.Out vertices, float[] half, float width, boolean gui, int color) {
        INVERSE.set(pose.pose()).invert();
        float distance = 0; // from the camera to the part's centre (world only)
        if (gui) {
            INVERSE.transformDirection(TO_CAMERA.set(0, 0, 1));
        } else {
            INVERSE.transformPosition(TO_CAMERA.set(0, 0, 0)); // the camera, seen from the part's centre
            distance = TO_CAMERA.length();
        }
        if (TO_CAMERA.lengthSquared() < 1e-8F) return;
        TO_CAMERA.normalize();

        // Panel axes: "up" follows the body part's length (so a swinging arm keeps a matching glow).
        UP.set(0, 1, 0);
        TO_CAMERA.cross(UP, RIGHT);
        if (RIGHT.lengthSquared() < 1e-6F) { // looking straight along the part
            UP.set(0, 0, 1);
            TO_CAMERA.cross(UP, RIGHT);
        }
        RIGHT.normalize();
        RIGHT.cross(TO_CAMERA, UP).normalize();

        // Outline of the box as seen from the camera, and its farthest point.
        float minR = Float.MAX_VALUE, maxR = -Float.MAX_VALUE, minU = Float.MAX_VALUE, maxU = -Float.MAX_VALUE;
        float back = Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            TMP.set((i & 1) == 0 ? -half[0] : half[0], (i & 2) == 0 ? -half[1] : half[1], (i & 4) == 0 ? -half[2] : half[2]);
            float r = TMP.dot(RIGHT);
            float u = TMP.dot(UP);
            minR = Math.min(minR, r);
            maxR = Math.max(maxR, r);
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            back = Math.min(back, TMP.dot(TO_CAMERA));
        }
        // Behind the whole player, which hides the panel's middle.
        float depth;
        if (!gui && playerCenter != null) {
            INVERSE.transformPosition(playerCenter, CENTER);
            depth = Math.min(back - 0.02F, CENTER.dot(TO_CAMERA) - PLAYER_RADIUS);
        } else {
            depth = Math.min(back, 0) - BEHIND_PLAYER;
        }
        // Perspective: a panel farther away must be bigger to cover the same part of the screen.
        float grow = distance > 1e-4F ? (distance - depth) / distance : 1;

        EDGES_A[0] = (minR - width) * grow;
        EDGES_A[1] = minR * grow;
        EDGES_A[2] = maxR * grow;
        EDGES_A[3] = (maxR + width) * grow;
        EDGES_B[0] = (minU - width) * grow;
        EDGES_B[1] = minU * grow;
        EDGES_B[2] = maxU * grow;
        EDGES_B[3] = (maxU + width) * grow;
        for (int col = 0; col < 3; col++) {
            for (int row = 0; row < 3; row++) {
                // Both windings: the render type culls back faces, and menus mirror the view.
                for (int side = 0; side < 2; side++) {
                    int c0 = side == 0 ? col : col + 1;
                    int c1 = side == 0 ? col + 1 : col;
                    vertex(pose, vertices, EDGES_A[c0], EDGES_B[row], depth, UVS[c0], UVS[row], color);
                    vertex(pose, vertices, EDGES_A[c0], EDGES_B[row + 1], depth, UVS[c0], UVS[row + 1], color);
                    vertex(pose, vertices, EDGES_A[c1], EDGES_B[row + 1], depth, UVS[c1], UVS[row + 1], color);
                    vertex(pose, vertices, EDGES_A[c1], EDGES_B[row], depth, UVS[c1], UVS[row], color);
                }
            }
        }
    }

    private static void vertex(PoseStack.Pose pose, GlowQueue.Out vertices, float r, float u, float d,
                               float tu, float tv, int color) {
        float x = RIGHT.x * r + UP.x * u + TO_CAMERA.x * d;
        float y = RIGHT.y * r + UP.y * u + TO_CAMERA.y * d;
        float z = RIGHT.z * r + UP.z * u + TO_CAMERA.z * d;
        vertices.vertex(pose, x, y, z, tu, tv, color, TO_CAMERA.x, TO_CAMERA.y, TO_CAMERA.z);
    }
}
