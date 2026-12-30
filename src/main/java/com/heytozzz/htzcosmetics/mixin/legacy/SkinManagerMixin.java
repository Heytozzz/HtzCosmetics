package com.heytozzz.htzcosmetics.mixin.legacy;

import com.heytozzz.htzcosmetics.client.legacy.SkinFolder;
import net.minecraft.client.resources.SkinManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers the skins folder: Forge and NeoForge do not give mods the game's launch arguments. */
@Mixin(SkinManager.class)
public abstract class SkinManagerMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    //? if <1.20.2 {
    /*private void htzcosmetics$folder(net.minecraft.client.renderer.texture.TextureManager textures, java.io.File folder,
                                     com.mojang.authlib.minecraft.MinecraftSessionService sessions, CallbackInfo ci) {
        SkinFolder.path = folder.toPath();
    }
    *///?} else {
    private void htzcosmetics$folder(net.minecraft.client.renderer.texture.TextureManager textures, java.nio.file.Path folder,
                                     com.mojang.authlib.minecraft.MinecraftSessionService sessions,
                                     java.util.concurrent.Executor executor, CallbackInfo ci) {
        SkinFolder.path = folder;
    }
    //?}
}
