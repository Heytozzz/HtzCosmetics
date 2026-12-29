package com.heytozzz.htzcosmetics.client.gui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
//? if <26.2 {
import net.minecraft.client.renderer.MultiBufferSource;
//?}

/** Draws the player wearing each saved set. Same coordinate setup as {@link ThumbnailsRenderer}. */
public final class OutfitsRenderer extends HtzPipRenderer<OutfitsRenderState> {
    /** Model pixels shown vertically: the player (32) and room for hats and horns. */
    static final float SHOWN = 42.0F;
    /** Middle of what is shown, below the model origin (the neck), in model pixels. */
    static final float MIDDLE_DOWN = 4.0F;

    //? if >=26.2 {
    /*public OutfitsRenderer() {
        super();
    }
    *///?} else {
    public OutfitsRenderer(MultiBufferSource.BufferSource bufferSource) {
        super(bufferSource);
    }
    //?}

    @Override
    public Class<OutfitsRenderState> getRenderStateClass() {
        return OutfitsRenderState.class;
    }

    @Override
    protected Lighting.Entry lighting() {
        return Lighting.Entry.PLAYER_SKIN;
    }

    @Override
    protected void draw(OutfitsRenderState state, PoseStack pose, Drawer drawer) {
        float midX = (state.x0() + state.x1()) / 2.0F;
        float midY = (state.y0() + state.y1()) / 2.0F;
        for (OutfitsRenderState.Thumb thumb : state.thumbs()) drawThumb(thumb, midX, midY, state.seconds(), pose, drawer);
    }

    /** One player; (midX, midY) is the middle of the whole picture in screen coordinates. */
    static void drawThumb(OutfitsRenderState.Thumb thumb, float midX, float midY, float seconds, PoseStack pose, Drawer drawer) {
        float scale = thumb.size() / SHOWN * 16.0F;
        pose.pushPose();
        pose.translate(thumb.cx() - midX, thumb.cy() - midY, 0.0F);
        pose.scale(scale, scale, scale);
        pose.mulPose(Axis.YP.rotationDegrees(thumb.yawDegrees()));
        pose.translate(0.0F, -MIDDLE_DOWN / 16.0F, 0.0F); // from 17 above the neck to 25 below: the middle is at 4
        PlayerPreviewRenderer.drawPlayer(thumb.model(), thumb.skin(), thumb.worn(), seconds, pose, drawer);
        pose.popPose();
    }

    @Override
    protected String getTextureLabel() {
        return "htzcosmetics outfits";
    }
}
