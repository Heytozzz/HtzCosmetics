package com.heytozzz.htzcosmetics.client.legacy;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

/** Draws one kind of {@link PictureInPictureRenderState}. Here straight onto the menu (see {@link LegacyGui#picture}). */
public abstract class PictureInPictureRenderer<T extends PictureInPictureRenderState> {
    protected final MultiBufferSource.BufferSource bufferSource;

    protected PictureInPictureRenderer(MultiBufferSource.BufferSource bufferSource) {
        this.bufferSource = bufferSource;
    }

    public abstract Class<T> getRenderStateClass();

    protected abstract void renderToTexture(T state, PoseStack pose);

    protected abstract float getTranslateY(int height, int guiScale);

    protected abstract String getTextureLabel();
}
