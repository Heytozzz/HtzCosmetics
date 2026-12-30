package com.heytozzz.htzcosmetics.neoforge;

//? if neoforge {
/*import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.client.gui.WardrobeButton;
import com.heytozzz.htzcosmetics.client.legacy.LegacyClient;
import com.heytozzz.htzcosmetics.client.render.CosmeticLayer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

// NeoForge client entrypoint: only NeoForge's own glue. Never loaded on a dedicated server.
@Mod(value = HtzCosmetics.MOD_ID, dist = Dist.CLIENT)
public final class HtzCosmeticsNeoForge {
    public HtzCosmeticsNeoForge(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(LegacyClient::start));
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(LegacyClient.OPEN);
            e.register(LegacyClient.WHEEL);
        });
        modBus.addListener((EntityRenderersEvent.AddLayers e) -> {
            for (var skin : e.getSkins()) { // wide and slim arms
                if (e.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new CosmeticLayer(renderer));
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> LegacyClient.tick());
        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> LegacyClient.registerCommand(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) LegacyClient.drawGlows();
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post e) -> {
            List<AbstractWidget> widgets = e.getListenersList().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).toList();
            var button = WardrobeButton.forScreen(e.getScreen(), widgets);
            if (button != null) e.addListener(button);
        });
    }
}
*///?}
