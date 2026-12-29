package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.model.GlowMesh;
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
    private static final Vector3f CAMERA = new Vector3f();
    private static final float[] QUAD = new float[12];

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

    /**
     * The same glow for a cube with see-through pixels: each face looking at the camera casts the glow of its visible
     * pixels backwards along the line of sight, onto the same panel behind the player. So it lines up with the pixels
     * on screen. The pose is the cube's bone.
     */
    static void write(PoseStack.Pose pose, GlowQueue.Out vertices, CosmeticBaker.CubeGlow cube, float width, boolean gui,
                      int color) {
        INVERSE.set(pose.pose()).invert();
        float cx = cube.center()[0] / 16.0F;
        float cy = cube.center()[1] / 16.0F;
        float cz = cube.center()[2] / 16.0F;
        float distance = 0; // from the camera to the cube's centre (world only)
        if (gui) {
            INVERSE.transformDirection(TO_CAMERA.set(0, 0, 1));
        } else {
            INVERSE.transformPosition(CAMERA.set(0, 0, 0));
            CAMERA.sub(cx, cy, cz, TO_CAMERA);
            distance = TO_CAMERA.length();
        }
        if (TO_CAMERA.lengthSquared() < 1e-8F) return;
        TO_CAMERA.normalize();

        float back = -(Math.abs(TO_CAMERA.x) * cube.half()[0] + Math.abs(TO_CAMERA.y) * cube.half()[1]
            + Math.abs(TO_CAMERA.z) * cube.half()[2]) / 16.0F;
        float depth;
        if (!gui && playerCenter != null) {
            INVERSE.transformPosition(playerCenter, CENTER).sub(cx, cy, cz);
            depth = Math.min(back - 0.02F, CENTER.dot(TO_CAMERA) - PLAYER_RADIUS);
        } else {
            depth = back - BEHIND_PLAYER;
        }

        for (FaceGlow face : cube.faces()) {
            if (!faces(face, gui) && hasOpposite(cube, face, gui)) continue;
            // A face seen almost from its side would leave a thin bright line sticking out: it fades instead.
            int faded = fade(color, 1.6F * facing(face, gui));
            if (faded >>> 24 == 0) continue;
            float[] m = face.mesh(width);
            for (int q = 0; q < m.length; q += GlowMesh.QUAD_FLOATS) {
                for (int k = 0; k < 4; k++) {
                    float a = FaceGlow.a(m, q, k);
                    float b = FaceGlow.b(m, q, k);
                    TMP.set(face.at(0, a, b), face.at(1, a, b), face.at(2, a, b));
                    float d = (TMP.x - cx) * TO_CAMERA.x + (TMP.y - cy) * TO_CAMERA.y + (TMP.z - cz) * TO_CAMERA.z;
                    if (gui) {
                        TMP.fma(depth - d, TO_CAMERA);
                    } else {
                        if (distance - d < 1e-3F) return; // the camera is inside the cube
                        TMP.sub(CAMERA).mul((distance - depth) / (distance - d)).add(CAMERA);
                    }
                    QUAD[k * 3] = TMP.x;
                    QUAD[k * 3 + 1] = TMP.y;
                    QUAD[k * 3 + 2] = TMP.z;
                }
                // Both windings: the render type culls back faces, and menus mirror the view.
                for (int side = 0; side < 2; side++) {
                    for (int k = 0; k < 4; k++) {
                        int c = side == 0 ? k : 3 - k;
                        vertices.vertex(pose, QUAD[c * 3], QUAD[c * 3 + 1], QUAD[c * 3 + 2], m[q + 4 + c * 2],
                            m[q + 5 + c * 2], faded, TO_CAMERA.x, TO_CAMERA.y, TO_CAMERA.z);
                    }
                }
            }
        }
    }

    /** How much the face looks at the camera: 1 straight at it, 0 seen from its side, negative from behind. */
    private static float facing(FaceGlow face, boolean gui) {
        float[] n = face.normal;
        if (gui) return n[0] * TO_CAMERA.x + n[1] * TO_CAMERA.y + n[2] * TO_CAMERA.z;
        CAMERA.sub(face.middle(0), face.middle(1), face.middle(2), TMP).normalize();
        return n[0] * TMP.x + n[1] * TMP.y + n[2] * TMP.z;
    }

    private static int fade(int color, float amount) {
        return Math.round((color >>> 24) * Math.min(1, Math.abs(amount))) << 24 | color & 0xFFFFFF;
    }

    /** True if the camera sees the outside of this face. */
    private static boolean faces(FaceGlow face, boolean gui) {
        return facing(face, gui) > 0;
    }

    /** True if the face on the other side of the cube has something to see and looks at the camera instead. */
    private static boolean hasOpposite(CosmeticBaker.CubeGlow cube, FaceGlow face, boolean gui) {
        for (FaceGlow other : cube.faces()) {
            float dot = other.normal[0] * face.normal[0] + other.normal[1] * face.normal[1] + other.normal[2] * face.normal[2];
            if (dot < -0.5F && faces(other, gui)) return true;
        }
        return false;
    }

    private static void vertex(PoseStack.Pose pose, GlowQueue.Out vertices, float r, float u, float d,
                               float tu, float tv, int color) {
        float x = RIGHT.x * r + UP.x * u + TO_CAMERA.x * d;
        float y = RIGHT.y * r + UP.y * u + TO_CAMERA.y * d;
        float z = RIGHT.z * r + UP.z * u + TO_CAMERA.z * d;
        vertices.vertex(pose, x, y, z, tu, tv, color, TO_CAMERA.x, TO_CAMERA.y, TO_CAMERA.z);
    }
}
