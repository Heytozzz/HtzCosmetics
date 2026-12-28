package com.heytozzz.htzcosmetics.mixin;

import net.minecraft.client.model.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether a player model has slim (Alex) arms, even when an animation mod replaced the arm's boxes. */
@Mixin(PlayerModel.class)
public interface PlayerModelAccessor {
    @Accessor("slim")
    boolean htzcosmetics$slim();
}
