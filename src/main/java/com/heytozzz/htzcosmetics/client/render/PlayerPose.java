package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.heytozzz.htzcosmetics.core.model.PlayerPart;
import com.heytozzz.htzcosmetics.core.model.PlayerRig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;

/**
 * How animations move one player's own body this frame: an emote, plus cosmetics whose clips move the player
 * (e.g. the arm reaching for a sword). Filled when the player's render state is made, then applied to every humanoid
 * model drawn for that player (the player, armour, cape), so they all move together.
 *
 * <p>Like Blockbench: each animated part turns around its pivot (Minecraft's joint, or the one the model's
 * {@link PlayerRig} gives, e.g. the body at the waist), and a part carried by another (the head inside the body)
 * also follows everything that part does. A part moved by an emote starts from its rest pose (the emote replaces
 * walking, looking around...); cosmetics only add to what the part already does.
 */
public final class PlayerPose {
    private static final int PARTS = PlayerPart.values().length;
    private static final int ROOT = PlayerPart.ROOT.ordinal();
    private static final float FEET = 24.0F; // model pixels from the model origin down to the feet
    // Render thread only: scratch objects.
    private static final float[] VALUE = new float[3];
    private static final Matrix4f[] DELTA = new Matrix4f[PARTS];
    private static final boolean[] MOVED = new boolean[PARTS];
    private static final boolean[] DONE = new boolean[PARTS];
    private static final Matrix4f BEFORE = new Matrix4f();
    private static final Matrix4f FINAL = new Matrix4f();
    private static final Vector3f VEC = new Vector3f();

    static {
        for (int i = 0; i < PARTS; i++) DELTA[i] = new Matrix4f();
    }

    private final float[] rot = new float[PARTS * 3];
    private final float[] pos = new float[PARTS * 3];
    private final float[] scale = new float[PARTS * 3];
    private final boolean[] used = new boolean[PARTS];
    private final boolean[] replace = new boolean[PARTS];
    private final float[][] pivot = new float[PARTS][];
    private final int[] parent = new int[PARTS];
    private boolean any;
    // Turning the whole player with the direction they move in (radians), around a point above the feet (pixels).
    private boolean reacting;
    private float reactForward;
    private float reactLeft;
    private float reactYaw;
    private float reactHeight;

    public PlayerPose() {
        Arrays.fill(parent, -1);
    }

    /** The pose for a menu preview: what {@code worn} (already {@link CosmeticRenderUtil.Worn#preview previews}) do. */
    public static PlayerPose menu(java.util.List<CosmeticRenderUtil.Worn> worn) {
        PlayerPose pose = new PlayerPose();
        for (CosmeticRenderUtil.Worn w : worn) {
            pose.add(w.clip(), w.clipTime(), w.cosmetic().definition().category().isEmote());
        }
        return pose;
    }

    public void clear() {
        if (!any) return;
        Arrays.fill(rot, 0);
        Arrays.fill(pos, 0);
        Arrays.fill(used, false);
        Arrays.fill(replace, false);
        Arrays.fill(pivot, null);
        Arrays.fill(parent, -1);
        any = false;
        reacting = false;
    }

    /**
     * Also turns the whole player as {@code reaction} says, on top of what the clips do, around the point
     * {@code height} pixels above the feet.
     */
    public void react(com.heytozzz.htzcosmetics.core.model.Reaction reaction, float height) {
        reactForward = (float) Math.toRadians(reaction.tiltForward());
        reactLeft = (float) Math.toRadians(reaction.tiltLeft());
        reactYaw = (float) Math.toRadians(reaction.yaw());
        reactHeight = height;
        reacting = Math.abs(reactForward) + Math.abs(reactLeft) + Math.abs(reactYaw) > 1e-3F;
        any |= reacting;
    }

    /** True if some part moves. */
    public boolean any() {
        return any;
    }

    /**
     * Adds the player tracks of {@code clip} at {@code time} seconds (negative: nothing).
     *
     * @param emote true for an emote: the parts it moves start from their rest pose
     */
    public void add(AnimationClip clip, float time, boolean emote) {
        add(clip, time, emote, 1);
    }

    /**
     * Same, only {@code weight} (0 to 1) of the way: two clips whose weights add up to 1 fade into each other. While
     * fading, whole turns do not count, so a player who has rolled three quarters of a turn goes on instead of
     * unwinding.
     */
    public void add(AnimationClip clip, float time, boolean emote, float weight) {
        if (clip == null || time < 0 || weight <= 0 || clip.player().isEmpty()) return;
        boolean fading = weight < 1;
        PlayerRig rig = clip.rig();
        if (rig != null) {
            for (int i = 0; i < PARTS; i++) {
                if (rig.pivots()[i] != null) pivot[i] = rig.pivots()[i];
                if (rig.parents()[i] >= 0) parent[i] = rig.parents()[i];
            }
        }
        for (AnimationClip.PlayerTrack track : clip.player()) {
            int i = track.part().ordinal();
            if (!used[i]) {
                used[i] = true;
                scale[i * 3] = scale[i * 3 + 1] = scale[i * 3 + 2] = 1;
            }
            any = true;
            if (emote) replace[i] = true;
            if (track.rotation() != null) {
                track.rotation().sample(time, VALUE);
                for (int a = 0; a < 3; a++) {
                    float degrees = fading ? (VALUE[a] - 360 * Math.round(VALUE[a] / 360)) * weight : VALUE[a];
                    rot[i * 3 + a] += (float) Math.toRadians(degrees);
                }
            }
            if (track.position() != null) {
                track.position().sample(time, VALUE);
                for (int a = 0; a < 3; a++) pos[i * 3 + a] += VALUE[a] * weight;
            }
            if (track.scale() != null) {
                track.scale().sample(time, VALUE);
                for (int a = 0; a < 3; a++) scale[i * 3 + a] *= 1 + (VALUE[a] - 1) * weight;
            }
        }
    }

    /** Moves the body parts of {@code model} (already posed by vanilla for this frame). */
    public void applyTo(HumanoidModel<?> model) {
        applyToParts(model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg);
        //? if <1.21.2 {
        /*int b = PlayerPart.BODY.ordinal();
        if (any && MOVED[b]) bodyMoved.set(DELTA[b]);
        else bodyMoved.identity();
        com.heytozzz.htzcosmetics.client.legacy.LegacyModels.followParts(model);
        *///?}
    }

    //? if <1.21.2 {
    /*private final Matrix4f bodyMoved = new Matrix4f();

    // Capes and elytra are not part of the body in these versions: moves them with it.
    public void followBody(PoseStack pose) {
        if (any) CosmeticRenderUtil.transform(pose, bodyMoved);
    }
    *///?}

    /** Same as {@link #applyTo}, for the parts an animation mod draws instead (any may be null: left alone). */
    public void applyToParts(ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg,
                             ModelPart leftLeg) {
        if (!any) return;
        ModelPart[] parts = {null, head, body, rightArm, leftArm, rightLeg, leftLeg};
        Arrays.fill(DONE, false);
        DONE[ROOT] = true; // the root moves the whole pose stack instead (applyRoot...)
        // Parents first: a part carried by another needs that part's movement.
        for (int pass = 0; pass < PARTS; pass++) {
            for (int i = 0; i < PARTS; i++) {
                if (DONE[i] || (parent[i] >= 0 && !DONE[parent[i]])) continue;
                if (parts[i] != null) apply(parts[i], i);
                else MOVED[i] = false;
                DONE[i] = true;
            }
        }
    }

    /** Poses one part; DELTA[i] = how far it moved (what the parts it carries must follow). */
    private void apply(ModelPart part, int i) {
        int p = parent[i];
        boolean carried = p >= 0 && p != ROOT && MOVED[p] && DONE[p];
        MOVED[i] = false;
        if (!used[i] && !carried) return;
        if (replace[i]) part.resetPose();
        local(part, BEFORE);

        Matrix4f delta = DELTA[i];
        if (carried) delta.set(DELTA[p]);
        else delta.identity();
        if (used[i]) {
            // As in Blockbench: moved by "pos", turned and scaled around the pivot.
            float px;
            float py;
            float pz;
            if (pivot[i] != null) {
                px = pivot[i][0];
                py = pivot[i][1];
                pz = pivot[i][2];
            } else {
                var rest = part.getInitialPose();
                //? if >=1.21.2 {
                px = rest.x();
                py = rest.y();
                pz = rest.z();
                //?} else {
                /*px = rest.x;
                py = rest.y;
                pz = rest.z;
                *///?}
            }
            delta.translate((px + pos[i * 3]) / 16.0F, (py + pos[i * 3 + 1]) / 16.0F, (pz + pos[i * 3 + 2]) / 16.0F)
                .rotateZYX(rot[i * 3 + 2], rot[i * 3 + 1], rot[i * 3])
                .scale(scale[i * 3], scale[i * 3 + 1], scale[i * 3 + 2])
                .translate(-px / 16.0F, -py / 16.0F, -pz / 16.0F);
        }
        FINAL.set(delta).mul(BEFORE);
        set(part, FINAL);
        MOVED[i] = true;
    }

    /** The part's own transform, as {@link ModelPart#translateAndRotate} applies it. */
    private static void local(ModelPart part, Matrix4f out) {
        out.translation(part.x / 16.0F, part.y / 16.0F, part.z / 16.0F)
            .rotateZYX(part.zRot, part.yRot, part.xRot)
            .scale(part.xScale, part.yScale, part.zScale);
    }

    /** Sets the part's position, rotation and scale from a transform. */
    private static void set(ModelPart part, Matrix4f m) {
        m.getTranslation(VEC);
        part.x = VEC.x * 16.0F;
        part.y = VEC.y * 16.0F;
        part.z = VEC.z * 16.0F;
        m.getScale(VEC);
        float sx = VEC.x;
        float sy = VEC.y;
        float sz = VEC.z;
        part.xScale = sx;
        part.yScale = sy;
        part.zScale = sz;
        BEFORE.set(m).scale(1 / Math.max(sx, 1e-6F), 1 / Math.max(sy, 1e-6F), 1 / Math.max(sz, 1e-6F));
        BEFORE.getEulerAnglesZYX(VEC);
        part.xRot = VEC.x;
        part.yRot = VEC.y;
        part.zRot = VEC.z;
    }

    /**
     * Moves the whole player ({@link PlayerPart#ROOT}) around its pivot (the feet unless the model says otherwise).
     * {@code pose} must be at the feet in model orientation (Y down), as in the player renderer's {@code scale} step.
     */
    public void applyRootAtFeet(PoseStack pose) {
        if (reacting) {
            // Model space: -Z is forwards, +X the player's left, -Y up.
            FINAL.translation(0, -reactHeight / 16.0F, 0).rotateY(-reactYaw);
            float tilt = (float) Math.sqrt(reactForward * reactForward + reactLeft * reactLeft);
            if (tilt > 1e-4F) FINAL.rotate(tilt, reactForward / tilt, 0, reactLeft / tilt);
            FINAL.translate(0, reactHeight / 16.0F, 0);
            CosmeticRenderUtil.transform(pose, FINAL);
        }
        if (!used[ROOT]) return;
        float px = pivot[ROOT] != null ? pivot[ROOT][0] : 0;
        float py = pivot[ROOT] != null ? pivot[ROOT][1] - FEET : 0;
        float pz = pivot[ROOT] != null ? pivot[ROOT][2] : 0;
        FINAL.translation((px + pos[0]) / 16.0F, (py + pos[1]) / 16.0F, (pz + pos[2]) / 16.0F)
            .rotateZYX(rot[2], rot[1], rot[0])
            .scale(scale[0], scale[1], scale[2])
            .translate(-px / 16.0F, -py / 16.0F, -pz / 16.0F);
        CosmeticRenderUtil.transform(pose, FINAL);
    }

    /** Same as {@link #applyRootAtFeet}, for a pose at the model origin (menus). */
    public void applyRootAtOrigin(PoseStack pose) {
        if (!used[ROOT] && !reacting) return;
        pose.translate(0, FEET / 16.0F, 0);
        applyRootAtFeet(pose);
        pose.translate(0, -FEET / 16.0F, 0);
    }
}
