package com.heytozzz.htzcosmetics.mixin;

import com.heytozzz.htzcosmetics.client.ChangeSignal;
import com.heytozzz.htzcosmetics.core.signal.ChangeSignalPolicy;
import net.minecraft.client.Options;
//? if >=1.20.2
import net.minecraft.server.level.ClientInformation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the "cosmetics changed" signal bit to the skin-parts byte the client sends to the server.
 * Vanilla only uses the low 7 bits, so this has no visible effect for anyone.
 */
@Mixin(Options.class)
public class OptionsMixin {
    //? if >=1.20.2 {
    @Inject(method = "buildPlayerInformation", at = @At("RETURN"), cancellable = true)
    private void htzcosmetics$addSignalBit(CallbackInfoReturnable<ClientInformation> cir) {
        if (!ChangeSignal.bit()) return;
        ClientInformation i = cir.getReturnValue();
        cir.setReturnValue(new ClientInformation(i.language(), i.viewDistance(), i.chatVisibility(), i.chatColors(),
            i.modelCustomisation() | ChangeSignalPolicy.SIGNAL_BIT, i.mainHand(), i.textFilteringEnabled(),
            i.allowsListing()
            //? if >=1.21.2
            , i.particleStatus()
            ));
    }
    //?} else {
    /*@org.spongepowered.asm.mixin.injection.ModifyArg(method = "broadcastOptions", index = 4, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/protocol/game/ServerboundClientInformationPacket;<init>(Ljava/lang/String;ILnet/minecraft/world/entity/player/ChatVisiblity;ZILnet/minecraft/world/entity/HumanoidArm;ZZ)V"))
    private int htzcosmetics$addSignalBit(int skinParts) {
        return ChangeSignal.bit() ? skinParts | ChangeSignalPolicy.SIGNAL_BIT : skinParts;
    }
    *///?}
}
