package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.client.render.PlayerPose;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
//? if <26.2 {
import net.minecraft.client.renderer.MultiBufferSource;
//?}

/**
 * Draws the wardrobe preview: the player model with the account's skin and the worn cosmetics.
 * Same coordinate setup as {@link ThumbnailsRenderer}.
 */
public final class PlayerPreviewRenderer extends HtzPipRenderer<PlayerPreviewRenderState> {
    /** Model pixels shown vertically: from a bit above the head (cosmetics) down to the feet. */
    private static final float TOP = -21.0F;
    private static final float BOTTOM = 24.5F;
    /** The feet, in model pixels below the middle of the picture (the point it tilts around). */
    static final float FEET = 24.0F - (TOP + BOTTOM) / 2.0F;

    /** GUI pixels per model pixel in a preview of this size. */
    static float scale(float width, float height, float zoom) {
        return Math.min(height * 0.92F / (BOTTOM - TOP), width * 0.9F / 16.0F) * zoom;
    }

    //? if >=26.2 {
    /*public PlayerPreviewRenderer() {
        super();
    }
    *///?} else {
    public PlayerPreviewRenderer(MultiBufferSource.BufferSource bufferSource) {
        super(bufferSource);
    }
    //?}

    @Override
    public Class<PlayerPreviewRenderState> getRenderStateClass() {
        return PlayerPreviewRenderState.class;
    }

    @Override
    protected Lighting.Entry lighting() {
        return Lighting.Entry.PLAYER_SKIN; // same light as the vanilla skin customisation preview
    }

    @Override
    protected void draw(PlayerPreviewRenderState state, PoseStack pose, Drawer drawer) {
        float height = state.y1() - state.y0();
        float width = state.x1() - state.x0();
        float k = scale(width, height, state.zoom());

        pose.pushPose();
        pose.translate(state.panX(), state.panY(), 0.0F);
        // A plain (non-mirrored) scale: a negative axis here would show the player mirrored, left and right swapped,
        // and turn the lighting around.
        pose.scale(k * 16.0F, k * 16.0F, k * 16.0F);
        pose.mulPose(Axis.XP.rotationDegrees(-state.pitchDegrees())); // tilt towards / away from the viewer
        pose.mulPose(Axis.YP.rotationDegrees(state.yawDegrees()));
        pose.translate(0.0F, -(TOP + BOTTOM) / 2.0F / 16.0F, 0.0F);
        drawPlayer(state.model(), state.skin(), state.cosmetics(), state.seconds(), pose, drawer);
        pose.popPose();
    }

    /**
     * The player model with {@code skin}, moved by the emote and cosmetics in {@code worn} (menu clock), and the worn
     * cosmetics on it. {@code pose} is at the model origin.
     */
    static void drawPlayer(PlayerModel model, ResourceLocation skin, List<CosmeticRenderUtil.Worn> worn, float seconds,
                           PoseStack pose, Drawer drawer) {
        List<CosmeticRenderUtil.Worn> previews = new ArrayList<>(worn.size());
        for (CosmeticRenderUtil.Worn w : worn) previews.add(CosmeticRenderUtil.Worn.preview(w.cosmetic(), w.color(), seconds));
        PlayerPose body = PlayerPose.menu(previews);
        pose.pushPose();
        body.applyRootAtOrigin(pose);
        int light = LightTexture.FULL_BRIGHT;
        drawer.draw(pose, CosmeticRenderUtil.translucent(skin), (p, vertices) -> {
            model.resetPose(); // posed here: the drawing may happen later, after other previews used the model
            body.applyTo(model);
            //? if >=1.21.2 {
            model.root().render(p, vertices, light, OverlayTexture.NO_OVERLAY);
            //?} else
            /*com.heytozzz.htzcosmetics.client.legacy.LegacyModels.render(model, p, vertices, light, OverlayTexture.NO_OVERLAY);*/
        });
        model.resetPose(); // cosmetic anchors read the posed parts right now
        body.applyTo(model);
        CosmeticRenderUtil.drawOnModel(model, worn, pose, drawer::draw, seconds, light, OverlayTexture.NO_OVERLAY);
        model.resetPose();
        pose.popPose();
    }

    @Override
    protected String getTextureLabel() {
        return "htzcosmetics player preview";
    }
}
