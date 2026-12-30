package com.heytozzz.htzcosmetics.mixin.legacy;

import com.heytozzz.htzcosmetics.client.legacy.PlayerRenderState;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.client.render.CosmeticLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips the cape of players whose cosmetics replace it; otherwise the cape moves with the body during emotes. */
@Mixin(CapeLayer.class)
public class CapeLayerMixin {
    private static final String RENDER = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V";

    @Inject(method = RENDER, at = @At("HEAD"), cancellable = true)
    private void htzcosmetics$hide(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer entity,
                                   float limbSwing, float limbSwingAmount, float partialTick, float age, float yRot,
                                   float xRot, CallbackInfo ci) {
        PlayerRenderState state = PlayerRenderState.drawing(entity);
        if (state != null && CosmeticLayer.hidesCape(state)) ci.cancel();
    }

    @Inject(method = RENDER, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",
        shift = At.Shift.AFTER))
    private void htzcosmetics$followBody(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer entity,
                                   float limbSwing, float limbSwingAmount, float partialTick, float age, float yRot,
                                   float xRot, CallbackInfo ci) {
        PlayerRenderState state = PlayerRenderState.drawing(entity);
        AnimationTracker tracker = state == null ? null : state.htzcosmetics$getTracker();
        if (tracker != null) tracker.pose().followBody(pose);
    }
}
