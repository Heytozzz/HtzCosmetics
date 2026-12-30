package com.heytozzz.htzcosmetics.client.legacy;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The glow's way of drawing. Minecraft's "eyes" ignored transparency before 1.21.2 (it added the whole colour), so a soft
 * glow would show as a solid block: this is the same one, blended like in the newer versions.
 */
public final class LegacyRenderTypes extends RenderType {
    private LegacyRenderTypes(RenderType eyes, ResourceLocation texture) {
        super("htzcosmetics_glow", eyes.format(), eyes.mode(), eyes.bufferSize(), false, true, () -> {
            eyes.setupRenderState();
            Minecraft.getInstance().getTextureManager().getTexture(texture).setFilter(true, false); // smooth
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        }, () -> {
            RenderSystem.defaultBlendFunc();
            eyes.clearRenderState();
        });
    }

    public static RenderType glow(ResourceLocation texture) {
        return new LegacyRenderTypes(RenderType.eyes(texture), texture);
    }
}
