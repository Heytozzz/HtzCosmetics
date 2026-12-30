package com.heytozzz.htzcosmetics.mixin.legacy;

import com.heytozzz.htzcosmetics.client.render.CosmeticLayer;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks entities drawn inside a menu (the inventory's player, ...): there the view is flat, so glows must face the
 * screen, not the world camera.
 */
@Mixin(InventoryScreen.class)
public class InventoryScreenMixin {
    //? if >=1.20.2 {
    private static final String RENDER = "renderEntityInInventory(Lnet/minecraft/client/gui/GuiGraphics;FFFLorg/joml/Vector3f;Lorg/joml/Quaternionf;Lorg/joml/Quaternionf;Lnet/minecraft/world/entity/LivingEntity;)V";
    //?} else
    /*private static final String RENDER = "renderEntityInInventory(Lnet/minecraft/client/gui/GuiGraphics;IIILorg/joml/Quaternionf;Lorg/joml/Quaternionf;Lnet/minecraft/world/entity/LivingEntity;)V";*/

    @Inject(method = RENDER, at = @At("HEAD"))
    private static void htzcosmetics$enterMenu(CallbackInfo ci) {
        CosmeticLayer.enterMenu();
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private static void htzcosmetics$leaveMenu(CallbackInfo ci) {
        CosmeticLayer.leaveMenu();
    }
}
