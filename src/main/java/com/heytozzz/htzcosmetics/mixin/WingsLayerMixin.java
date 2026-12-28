package com.heytozzz.htzcosmetics.mixin;

import com.heytozzz.htzcosmetics.client.render.CosmeticLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=1.21.9 {
/*import net.minecraft.client.renderer.SubmitNodeCollector;
*///?} else {
import net.minecraft.client.renderer.MultiBufferSource;
//?}

/** Skips the elytra of players wearing a cosmetic that hides it (when the viewer's options allow it). */
@Mixin(WingsLayer.class)
public class WingsLayerMixin {
    //? if >=1.21.9 {
    /*@Inject(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
        at = @At("HEAD"), cancellable = true)
    private void htzcosmetics$hideElytra(PoseStack pose, SubmitNodeCollector collector, int light,
                                         HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
    *///?} else {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
        at = @At("HEAD"), cancellable = true)
    private void htzcosmetics$hideElytra(PoseStack pose, MultiBufferSource buffers, int light,
                                         HumanoidRenderState state, float yRot, float xRot, CallbackInfo ci) {
    //?}
        if (state instanceof PlayerRenderState player && CosmeticLayer.hidesElytra(player)) ci.cancel();
    }
}
