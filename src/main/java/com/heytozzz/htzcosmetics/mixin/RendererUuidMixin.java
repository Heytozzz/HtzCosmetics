package com.heytozzz.htzcosmetics.mixin;

import com.heytozzz.htzcosmetics.client.Accounts;
import com.heytozzz.htzcosmetics.client.ArmorVisibility;
import com.heytozzz.htzcosmetics.client.PlayerUuidAccess;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.client.render.CosmeticLayer;
import com.heytozzz.htzcosmetics.client.render.PlayerAnimator;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//? if >=1.21.9 {
/*import net.minecraft.world.entity.Avatar;
*///?} else {
import net.minecraft.client.player.AbstractClientPlayer;
//?}

/**
 * Copies the player's UUID, what they are doing, their animation clocks and how animations move their body into the
 * render state (render states no longer keep a reference to the entity), empties the armour slots of players who hide
 * their armour, and hides the cape of players whose cosmetics replace it.
 */
@Mixin(PlayerRenderer.class)
public class RendererUuidMixin {
    //? if >=1.21.9 {
    /*@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL"))
    private void htzcosmetics$captureUuid(Avatar player, PlayerRenderState state, float partialTick, CallbackInfo ci) {
    *///?} else {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;F)V",
        at = @At("TAIL"))
    private void htzcosmetics$captureUuid(AbstractClientPlayer player, PlayerRenderState state, float partialTick,
                                          CallbackInfo ci) {
    //?}
        PlayerAnimator.extract(player, state);
        ArmorVisibility.apply(Accounts.of(player.getUUID()), state); // players may hide their own armour
        if (CosmeticLayer.hidesCape(state)) state.showCape = false; // a cosmetic cape or wings take its place
    }

    /** Emotes may move the whole player: done at the feet, after the player is turned and scaled. */
    @Inject(method = "scale(Lnet/minecraft/client/renderer/entity/state/PlayerRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
        at = @At("TAIL"))
    private void htzcosmetics$moveWholePlayer(PlayerRenderState state, PoseStack pose, CallbackInfo ci) {
        AnimationTracker tracker = ((PlayerUuidAccess) state).htzcosmetics$getTracker();
        if (tracker != null) tracker.pose().applyRootAtFeet(pose);
    }
}
