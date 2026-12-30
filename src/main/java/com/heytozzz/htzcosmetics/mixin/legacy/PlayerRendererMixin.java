package com.heytozzz.htzcosmetics.mixin.legacy;

import com.heytozzz.htzcosmetics.client.PlayerUuidAccess;
import com.heytozzz.htzcosmetics.client.legacy.PlayerRenderState;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Works out what the mod needs to know about a player before it is drawn, and lets emotes move the whole player. */
@Mixin(PlayerRenderer.class)
public class PlayerRendererMixin {
    private static final String RENDER = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @Inject(method = RENDER, at = @At("HEAD"))
    private void htzcosmetics$begin(AbstractClientPlayer player, float yaw, float partialTick, PoseStack pose,
                                    MultiBufferSource buffers, int light, CallbackInfo ci) {
        PlayerRenderState.begin(player, partialTick);
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void htzcosmetics$end(AbstractClientPlayer player, float yaw, float partialTick, PoseStack pose,
                                  MultiBufferSource buffers, int light, CallbackInfo ci) {
        PlayerRenderState.end();
    }

    /** Emotes may move the whole player: done at the feet, after the player is turned and scaled. */
    @Inject(method = "scale(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
        at = @At("TAIL"))
    private void htzcosmetics$moveWholePlayer(AbstractClientPlayer player, PoseStack pose, float partialTick, CallbackInfo ci) {
        PlayerRenderState state = PlayerRenderState.drawing(player);
        AnimationTracker tracker = state == null ? null : ((PlayerUuidAccess) state).htzcosmetics$getTracker();
        if (tracker != null) tracker.pose().applyRootAtFeet(pose);
    }
}
