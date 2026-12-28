package com.heytozzz.htzcosmetics.mixin;

import com.heytozzz.htzcosmetics.client.render.CosmeticLayer;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks entities drawn inside a menu (the inventory's player, ...): there the view is flat, so glows must face the
 * screen, not the world camera.
 */
@Mixin(GuiEntityRenderer.class)
public class GuiEntityRendererMixin {
    @Inject(method = "renderToTexture", at = @At("HEAD"))
    private void htzcosmetics$enterMenu(CallbackInfo ci) {
        CosmeticLayer.enterMenu();
    }

    @Inject(method = "renderToTexture", at = @At("RETURN"))
    private void htzcosmetics$leaveMenu(CallbackInfo ci) {
        CosmeticLayer.leaveMenu();
    }
}
