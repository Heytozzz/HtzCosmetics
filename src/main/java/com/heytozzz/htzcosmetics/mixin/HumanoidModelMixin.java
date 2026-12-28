package com.heytozzz.htzcosmetics.mixin;

import com.heytozzz.htzcosmetics.client.EmfCompat;
import com.heytozzz.htzcosmetics.client.PlayerUuidAccess;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * After vanilla poses a humanoid model for a player, adds what emotes and cosmetics do to the player's body. Every
 * humanoid model drawn for that player (the player itself, armour, cape) gets the same pose, so they move together.
 */
@Mixin(HumanoidModel.class)
public class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void htzcosmetics$animatePlayer(HumanoidRenderState state, CallbackInfo ci) {
        if (!(state instanceof PlayerRenderState player)) return;
        PlayerUuidAccess access = (PlayerUuidAccess) player;
        AnimationTracker tracker = access.htzcosmetics$getTracker();
        if (tracker == null || !tracker.pose().any()) return;
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        // With Entity Model Features animating this model, the pose is added after its animation instead.
        if (EmfCompat.posedAfterEmf(model, access.htzcosmetics$getUuid())) return;
        tracker.pose().applyTo(model);
    }
}
