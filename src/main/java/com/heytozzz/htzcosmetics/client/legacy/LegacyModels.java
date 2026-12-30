package com.heytozzz.htzcosmetics.client.legacy;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Player models in versions where the outer layer (hat, jacket, sleeves...) is not attached to the body parts. */
public final class LegacyModels {
    private LegacyModels() {
    }

    public static void resetPose(HumanoidModel<?> model) {
        model.head.resetPose();
        model.body.resetPose();
        model.rightArm.resetPose();
        model.leftArm.resetPose();
        model.rightLeg.resetPose();
        model.leftLeg.resetPose();
        followParts(model);
    }

    /** Puts the outer layer where the body parts are. */
    public static void followParts(HumanoidModel<?> model) {
        model.hat.copyFrom(model.head);
        if (!(model instanceof PlayerModel<?> player)) return;
        player.jacket.copyFrom(player.body);
        player.rightSleeve.copyFrom(player.rightArm);
        player.leftSleeve.copyFrom(player.leftArm);
        player.rightPants.copyFrom(player.rightLeg);
        player.leftPants.copyFrom(player.leftLeg);
    }

    /** Draws the player, all parts. */
    public static void render(PlayerModel<?> model, PoseStack pose, VertexConsumer vertices, int light, int overlay) {
        for (ModelPart part : List.of(model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg,
            model.hat, model.jacket, model.rightSleeve, model.leftSleeve, model.rightPants, model.leftPants)) {
            part.render(pose, vertices, light, overlay);
        }
    }

    /** The corners of a cube, four per face: position (in blocks), the face's normal and texture, as x, y, z, nx, ny, nz, u, v. */
    public static List<float[]> corners(ModelPart.Cube cube) {
        Corners out = new Corners();
        new ModelPart(List.of(cube), Map.of()).render(new PoseStack(), out, 0, OverlayTexture.NO_OVERLAY);
        return out.list;
    }

    private static final class Corners implements VertexConsumer {
        private final List<float[]> list = new ArrayList<>();
        private float[] last;

        private Corners add(float x, float y, float z) {
            last = new float[]{x, y, z, 0, 0, 0, 0, 0};
            list.add(last);
            return this;
        }

        private Corners face(float x, float y, float z) {
            last[3] = x;
            last[4] = y;
            last[5] = z;
            return this;
        }

        private Corners texture(float u, float v) {
            last[6] = u;
            last[7] = v;
            return this;
        }

        //? if >=1.21 {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return add(x, y, z);
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return texture(u, v);
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return face(x, y, z);
        }
        //?} else {
        /*@Override
        public VertexConsumer vertex(double x, double y, double z) {
            return add((float) x, (float) y, (float) z);
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return texture(u, v);
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return face(x, y, z);
        }

        @Override
        public void endVertex() {
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
        }

        @Override
        public void unsetDefaultColor() {
        }
        *///?}
    }
}
