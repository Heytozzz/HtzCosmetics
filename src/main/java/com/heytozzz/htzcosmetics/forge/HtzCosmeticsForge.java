package com.heytozzz.htzcosmetics.forge;

//? if forge {
/*import com.heytozzz.htzcosmetics.HtzCosmetics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

// Forge entrypoint. Does nothing on a dedicated server, where the client classes do not exist.
@Mod(HtzCosmetics.MOD_ID)
public final class HtzCosmeticsForge {
    public HtzCosmeticsForge() {
        if (FMLEnvironment.dist == Dist.CLIENT) HtzCosmeticsForgeClient.init(FMLJavaModLoadingContext.get().getModEventBus());
    }
}
*///?}
