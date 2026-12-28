package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.Emotes;
import com.heytozzz.htzcosmetics.client.render.BakedCosmetic;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.client.render.PlayerPose;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Where the player's body is during an emote, to show it in the middle of its picture: some emotes are done curled up,
 * lying down or in the air.
 *
 * @param down how far below the middle of a standing player the body is, in model pixels
 * @param zoom how much bigger (or smaller) to draw it than a standing player
 */
record EmoteFraming(float down, float zoom) {
    private static final EmoteFraming STANDING = new EmoteFraming(0, 1);
    private static final float MIDDLE = 8; // a standing player goes from -8 (top of the head) to 24 (feet)
    private static final float HEIGHT = 32;
    private static final int SAMPLES = 16;
    private static final Map<BakedCosmetic, EmoteFraming> KNOWN = new WeakHashMap<>();

    /** Render thread. {@code emote} null: standing. */
    static EmoteFraming of(BakedCosmetic emote, PlayerModel model) {
        AnimationClip clip = Emotes.clip(emote);
        if (clip == null) return STANDING;
        return KNOWN.computeIfAbsent(emote, e -> measure(e, clip, model));
    }

    private static EmoteFraming measure(BakedCosmetic emote, AnimationClip clip, PlayerModel model) {
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < SAMPLES; i++) {
            PlayerPose body = PlayerPose.menu(List.of(
                CosmeticRenderUtil.Worn.preview(emote, null, clip.length() * i / SAMPLES)));
            PoseStack pose = new PoseStack();
            body.applyRootAtOrigin(pose);
            model.resetPose();
            body.applyTo(model);
            add(box, pose, model.head, -4, -8, -4, 4, 0, 4);
            add(box, pose, model.body, -4, 0, -2, 4, 12, 2);
            add(box, pose, model.rightArm, -3, -2, -2, 1, 10, 2);
            add(box, pose, model.leftArm, -1, -2, -2, 3, 10, 2);
            add(box, pose, model.rightLeg, -2, 0, -2, 2, 12, 2);
            add(box, pose, model.leftLeg, -2, 0, -2, 2, 12, 2);
        }
        model.resetPose();
        float size = Math.max(box[4] - box[1], Math.max(box[3] - box[0], box[5] - box[2]));
        return new EmoteFraming((box[1] + box[4]) / 2 - MIDDLE, Math.max(0.8F, Math.min(1.35F, HEIGHT / size)));
    }

    /** Grows {@code box} (min x, y, z, max x, y, z) with a part's own box, given in model pixels. */
    private static void add(float[] box, PoseStack pose, ModelPart part, float x0, float y0, float z0, float x1, float y1,
                            float z1) {
        pose.pushPose();
        part.translateAndRotate(pose);
        Vector3f v = new Vector3f();
        for (int corner = 0; corner < 8; corner++) {
            v.set((corner & 1) == 0 ? x0 : x1, (corner & 2) == 0 ? y0 : y1, (corner & 4) == 0 ? z0 : z1).div(16);
            pose.last().pose().transformPosition(v).mul(16);
            for (int a = 0; a < 3; a++) {
                box[a] = Math.min(box[a], v.get(a));
                box[a + 3] = Math.max(box[a + 3], v.get(a));
            }
        }
        pose.popPose();
    }
}
