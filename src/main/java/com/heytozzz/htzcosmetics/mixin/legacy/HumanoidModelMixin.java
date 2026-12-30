package com.heytozzz.htzcosmetics.mixin.legacy;

import com.heytozzz.htzcosmetics.client.legacy.LegacyModels;
import com.heytozzz.htzcosmetics.client.legacy.PlayerRenderState;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * After vanilla poses the player model, adds what emotes and cosmetics do to the player's body. Armour copies the pose
 * from it. Vanilla does not put back everything an emote may move, so that is undone before the next pose.
 */
@Mixin(HumanoidModel.class)
public class HumanoidModelMixin {
    private static final String SETUP = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V";

    @Unique
    private boolean htzcosmetics$moved;

    @Inject(method = SETUP, at = @At("HEAD"))
    private void htzcosmetics$undo(LivingEntity entity, float limbSwing, float limbSwingAmount, float age, float yRot,
                                   float xRot, CallbackInfo ci) {
        if (!htzcosmetics$moved) return;
        htzcosmetics$moved = false;
        LegacyModels.resetPose((HumanoidModel<?>) (Object) this);
    }

    @Inject(method = SETUP, at = @At("TAIL"))
    private void htzcosmetics$animatePlayer(LivingEntity entity, float limbSwing, float limbSwingAmount, float age,
                                            float yRot, float xRot, CallbackInfo ci) {
        PlayerRenderState state = PlayerRenderState.drawing(entity);
        AnimationTracker tracker = state == null ? null : state.htzcosmetics$getTracker();
        if (tracker == null || !tracker.pose().any()) return;
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        htzcosmetics$moved = true;
        tracker.pose().applyTo(model);
    }
}
