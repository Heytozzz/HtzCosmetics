package com.heytozzz.htzcosmetics.mixin;

import com.heytozzz.htzcosmetics.client.skin.SkinOverrides;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
//? if >=1.21.9 {
/*import net.minecraft.world.entity.player.PlayerSkin;
*///?} else {
import net.minecraft.client.resources.PlayerSkin;
//?}
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shows the skin a player put on with the mod while they are playing; Minecraft itself only sees it when they rejoin. */
@Mixin(PlayerInfo.class)
public class PlayerInfoMixin {
    @Shadow
    @Final
    private GameProfile profile;

    //? if >=1.20.2 {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void htzcosmetics$newSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin skin = SkinOverrides.skin(profile);
        if (skin != null) cir.setReturnValue(skin);
    }
    //?} else {
    /*@Inject(method = "getSkinLocation", at = @At("RETURN"), cancellable = true)
    private void htzcosmetics$newSkin(CallbackInfoReturnable<net.minecraft.resources.ResourceLocation> cir) {
        PlayerSkin skin = SkinOverrides.skin(profile);
        if (skin != null) cir.setReturnValue(skin.texture());
    }

    @Inject(method = "getModelName", at = @At("RETURN"), cancellable = true)
    private void htzcosmetics$newModel(CallbackInfoReturnable<String> cir) {
        PlayerSkin skin = SkinOverrides.skin(profile);
        if (skin != null) cir.setReturnValue(skin.model() == PlayerSkin.Model.SLIM ? "slim" : "default");
    }
    *///?}
}
