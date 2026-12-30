package com.heytozzz.htzcosmetics.forge;

//? if forge {
/*import com.heytozzz.htzcosmetics.client.gui.WardrobeButton;
import com.heytozzz.htzcosmetics.client.legacy.LegacyClient;
import com.heytozzz.htzcosmetics.client.render.CosmeticLayer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.List;

// Forge's own glue on the client.
final class HtzCosmeticsForgeClient {
    private HtzCosmeticsForgeClient() {
    }

    static void init(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(LegacyClient::start));
        modBus.addListener((RegisterKeyMappingsEvent e) -> {
            e.register(LegacyClient.OPEN);
            e.register(LegacyClient.WHEEL);
        });
        modBus.addListener((EntityRenderersEvent.AddLayers e) -> {
            for (var skin : e.getSkins()) { // wide and slim arms
                //? if <1.21 {
                /^EntityRenderer<?> found = e.getSkin(skin);
                ^///?} else
                EntityRenderer<?> found = e.getPlayerSkin(skin);
                if (found instanceof PlayerRenderer renderer) renderer.addLayer(new CosmeticLayer(renderer));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) LegacyClient.tick();
        });
        MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent e) -> LegacyClient.registerCommand(e.getDispatcher()));
        MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) LegacyClient.drawGlows();
        });
        MinecraftForge.EVENT_BUS.addListener((ScreenEvent.Init.Post e) -> {
            List<AbstractWidget> widgets = e.getListenersList().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).toList();
            var button = WardrobeButton.forScreen(e.getScreen(), widgets);
            if (button != null) e.addListener(button);
        });
    }
}
*///?}
