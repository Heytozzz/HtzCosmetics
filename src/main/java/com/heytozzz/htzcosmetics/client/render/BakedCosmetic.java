package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.heytozzz.htzcosmetics.core.model.TintMask;
import com.heytozzz.htzcosmetics.core.png.DecodedImage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

import java.util.List;

/**
 * A cosmetic ready to draw: its model baked into vanilla model parts and its texture uploaded to the GPU.
 * A model-less aura has no {@code main} tree and no texture.
 *
 * @param main       the model, split by the body part each piece follows; null for a model-less aura
 * @param animations declarative clips; empty for static cosmetics
 * @param center     model bounding-box center in model pixels (for thumbnails)
 * @param size       largest bounding-box side in model pixels (for thumbnails)
 * @param aura       boxes drawn around the body for AURA cosmetics, else null
 * @param tintSource the validated texture pixels, kept only for cosmetics whose colour players can change
 * @param tintMask   the pixels that take the colour (null = the grey ones)
 */
public record BakedCosmetic(CosmeticDefinition definition, CosmeticBaker.Tree main, List<AnimationClip> animations, ResourceLocation texture, boolean translucent,
                            float[] center, float size, AuraModel.Geometry aura, DecodedImage tintSource,
                            TintMask tintMask) {

    private static final ModelPart[] NO_BONES = new ModelPart[0];

    /** Each bone's part, for animation (empty for a model-less aura). */
    public ModelPart[] bones() {
        return main != null ? main.bones() : NO_BONES;
    }

    private static final int FRAME_SAMPLES = 24;

    /**
     * The same cosmetic framed for thumbnails as an aura is drawn there: around a whole body, and with its pieces where
     * the idle clip takes them (the particles of an aura all rest at one point). Render thread only.
     */
    public BakedCosmetic framedWithBody() {
        // The body: arms included, from the top of the head to the feet.
        float[] body = CosmeticBaker.restOffset(Anchor.BODY, definition.anchor());
        float[] min = {body[0] - 8, body[1] - 8, body[2] - 4};
        float[] max = {body[0] + 8, body[1] + 24, body[2] + 4};
        AnimationClip clip = CosmeticAnimator.choose(this, AnimationClip.Trigger.IDLE);
        int samples = clip == null ? 1 : FRAME_SAMPLES;
        Vector3f v = new Vector3f();
        for (int s = 0; s < samples; s++) {
            CosmeticAnimator.pose(this, clip, clip == null ? -1 : clip.length() * s / samples);
            for (CosmeticBaker.Piece piece : main.pieces()) {
                float[] at = CosmeticBaker.restOffset(piece.anchor(), definition.anchor());
                for (CosmeticBaker.CubeGlow cube : piece.glows()) {
                    PoseStack pose = new PoseStack();
                    pose.translate(at[0] / 16.0F, at[1] / 16.0F, at[2] / 16.0F);
                    for (int b : cube.chain()) main.bones()[b].translateAndRotate(pose);
                    // A particle shrunk to nothing (waiting to be born, or gone) is not seen.
                    float shown = pose.last().pose().getScale(v).get(v.maxComponent());
                    if (shown * Math.max(cube.half()[0], Math.max(cube.half()[1], cube.half()[2])) < 0.2F) continue;
                    for (int i = 0; i < 8; i++) {
                        for (int a = 0; a < 3; a++) {
                            v.setComponent(a, (cube.center()[a] + ((i >> a & 1) == 0 ? -cube.half()[a] : cube.half()[a])) / 16.0F);
                        }
                        pose.last().pose().transformPosition(v);
                        for (int a = 0; a < 3; a++) {
                            min[a] = Math.min(min[a], v.get(a) * 16.0F);
                            max[a] = Math.max(max[a], v.get(a) * 16.0F);
                        }
                    }
                }
            }
        }
        float[] middle = {(min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2};
        float side = Math.max(max[0] - min[0], Math.max(max[1] - min[1], max[2] - min[2]));
        // Round shapes seen from the front: they may fill more of the card than a model whose corners stick out.
        return new BakedCosmetic(definition, main, animations, texture, translucent, middle, side * 0.85F, aura, tintSource, tintMask);
    }
}
