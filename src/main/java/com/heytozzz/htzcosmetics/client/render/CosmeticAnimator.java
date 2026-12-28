package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import net.minecraft.client.model.geom.ModelPart;

import java.util.List;

/**
 * Poses a cosmetic's bones for the current frame from its keyframe clips. Pure arithmetic, no allocation.
 *
 * <p>Clip choice: the clip for what the player is doing, else its fallback (sprint uses walk), else IDLE, else the
 * rest pose. Each clip's time comes from {@link AnimationTracker} (in the world) or the menu clock (menus, where every
 * clip loops so it can be seen).
 *
 * <p>Baked parts are shared by every player wearing the cosmetic, so the pose is set right before each draw
 * (render thread only, one draw at a time).
 */
final class CosmeticAnimator {
    private static final float[] VALUE = new float[3];

    private CosmeticAnimator() {
    }

    /** The clip to play for {@code wanted}, following the fallbacks; null when there is none (rest pose). */
    static AnimationClip choose(BakedCosmetic cosmetic, AnimationClip.Trigger wanted) {
        List<AnimationClip> clips = cosmetic.animations();
        if (clips.isEmpty()) return null;
        for (AnimationClip.Trigger t = wanted; t != null; t = t.fallback()) {
            for (AnimationClip c : clips) {
                if (c.trigger() == t) return c;
            }
        }
        return null;
    }

    /**
     * Poses the cosmetic with {@code clip} at {@code time} seconds into it; a null clip or a negative time (a "once"
     * clip that has ended) leaves the rest pose.
     */
    static void pose(BakedCosmetic cosmetic, AnimationClip clip, float time) {
        if (cosmetic.animations().isEmpty()) return;
        ModelPart[] bones = cosmetic.bones();
        for (ModelPart bone : bones) bone.resetPose();
        if (clip == null || time < 0) return;

        for (AnimationClip.BoneTrack track : clip.tracks()) {
            ModelPart part = bones[track.boneIndex()];
            if (track.rotation() != null) {
                track.rotation().sample(time, VALUE);
                part.xRot += (float) Math.toRadians(VALUE[0]);
                part.yRot += (float) Math.toRadians(VALUE[1]);
                part.zRot += (float) Math.toRadians(VALUE[2]);
            }
            if (track.position() != null) {
                track.position().sample(time, VALUE);
                part.x += VALUE[0];
                part.y += VALUE[1];
                part.z += VALUE[2];
            }
            if (track.scale() != null) {
                track.scale().sample(time, VALUE);
                part.xScale *= VALUE[0];
                part.yScale *= VALUE[1];
                part.zScale *= VALUE[2];
            }
        }
    }

}
