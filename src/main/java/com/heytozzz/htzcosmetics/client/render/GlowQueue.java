package com.heytozzz.htzcosmetics.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Glows in the world are drawn last, after water, stained glass and other see-through blocks.
 *
 * <p>A glow never writes depth (it must not hide what is behind it), so a see-through block drawn after it would be
 * painted over it and wash it out. Instead, while the player is drawn the glow's corners are worked out (already
 * moved into place) and kept here; once the see-through blocks are done ({@link #flush}) they are drawn on top.
 * Render thread only.
 */
public final class GlowQueue {
    /** Where glow corners go: a buffer right away (menus) or this queue (world). */
    @FunctionalInterface
    public interface Out {
        void vertex(PoseStack.Pose pose, float x, float y, float z, float u, float v, int color, float nx, float ny, float nz);

        static Out of(VertexConsumer vertices) {
            return (pose, x, y, z, u, v, color, nx, ny, nz) -> vertices.addVertex(pose, x, y, z)
                .setColor(color)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, ny, nz);
        }
    }

    /** Corners of one frame are never more than this (a safety net if {@link #flush} is not called). */
    private static final int MAX_FLOATS = 1 << 20;
    private static final int STRIDE = 9; // x, y, z, u, v, color, nx, ny, nz
    private static final Map<ResourceLocation, float[]> DATA = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Integer> SIZE = new LinkedHashMap<>();
    private static final Vector3f POS = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();
    private static final List<ResourceLocation> ORDER = new ArrayList<>();

    /** Something to draw on top of the glows (already in camera space). */
    private record After(PoseStack pose, RenderType type, BiConsumer<PoseStack, VertexConsumer> body) {
    }

    private static final int MAX_AFTER = 4096; // the same safety net
    private static final List<After> AFTER = new ArrayList<>();

    /** Keeps {@code body} to be drawn right after this frame's glows; {@code pose} must not change later. */
    static void after(PoseStack pose, RenderType type, BiConsumer<PoseStack, VertexConsumer> body) {
        if (AFTER.size() < MAX_AFTER) AFTER.add(new After(pose, type, body));
    }

    private GlowQueue() {
    }

    /** An {@link Out} that keeps corners (already in camera space) for {@code texture} until {@link #flush}. */
    static Out capture(ResourceLocation texture) {
        return (pose, x, y, z, u, v, color, nx, ny, nz) -> {
            pose.pose().transformPosition(x, y, z, POS);
            pose.normal().transform(nx, ny, nz, NORMAL);
            int size = SIZE.getOrDefault(texture, 0);
            if (size + STRIDE > MAX_FLOATS) return;
            float[] data = DATA.get(texture);
            if (data == null || data.length < size + STRIDE) {
                float[] grown = new float[Math.max(1024, (size + STRIDE) * 2)];
                if (data != null) System.arraycopy(data, 0, grown, 0, size);
                else ORDER.add(texture);
                data = grown;
                DATA.put(texture, data);
            }
            data[size] = POS.x;
            data[size + 1] = POS.y;
            data[size + 2] = POS.z;
            data[size + 3] = u;
            data[size + 4] = v;
            data[size + 5] = Float.intBitsToFloat(color);
            data[size + 6] = NORMAL.x;
            data[size + 7] = NORMAL.y;
            data[size + 8] = NORMAL.z;
            SIZE.put(texture, size + STRIDE);
        };
    }

    /**
     * Draws everything kept this frame (after the see-through blocks) through {@code sink}, then forgets it. The
     * corners are already in camera space, so they are drawn at an identity pose.
     */
    public static void flush(Function<ResourceLocation, RenderType> types, CosmeticRenderUtil.GeometrySink sink) {
        for (ResourceLocation texture : ORDER) {
            int size = SIZE.getOrDefault(texture, 0);
            if (size == 0) continue;
            float[] d = java.util.Arrays.copyOf(DATA.get(texture), size); // the sink may draw later
            SIZE.put(texture, 0);
            sink.draw(new PoseStack(), types.apply(texture), (p, vertices) -> {
                PoseStack.Pose identity = new PoseStack().last();
                for (int i = 0; i < d.length; i += STRIDE) {
                    vertices.addVertex(identity, d[i], d[i + 1], d[i + 2])
                        .setColor(Float.floatToRawIntBits(d[i + 5]))
                        .setUv(d[i + 3], d[i + 4])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(identity, d[i + 6], d[i + 7], d[i + 8]);
                }
            });
        }
        for (After a : AFTER) sink.draw(a.pose(), a.type(), a.body());
        AFTER.clear();
    }
}
