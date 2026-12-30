package com.heytozzz.htzcosmetics.mixin.legacy;

import com.heytozzz.htzcosmetics.client.legacy.PlayerRenderState;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Players may hide their own armour: its layer sees those slots empty (elytra have their own layer and stay). */
@Mixin(HumanoidArmorLayer.class)
public class HumanoidArmorLayerMixin {
    // "*": NeoForge has more than one method with this name.
    @Redirect(method = "renderArmorPiece*", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack htzcosmetics$hideArmor(LivingEntity entity, EquipmentSlot slot) {
        PlayerRenderState state = PlayerRenderState.drawing(entity);
        return state != null && state.hidesArmor(slot) ? ItemStack.EMPTY : entity.getItemBySlot(slot);
    }
}
