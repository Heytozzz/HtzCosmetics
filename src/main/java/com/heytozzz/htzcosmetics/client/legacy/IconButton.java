package com.heytozzz.htzcosmetics.client.legacy;

//? if <1.20.2 {
/*import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

// A square button with an icon; Minecraft has one since 1.20.2.
public final class IconButton extends Button {
    private static final int ICON = 16;
    private final ResourceLocation texture;

    public IconButton(Component label, ResourceLocation icon, int size, OnPress press) {
        super(0, 0, size, size, label, press, DEFAULT_NARRATION);
        texture = new ResourceLocation(icon.getNamespace(), "textures/gui/sprites/" + icon.getPath() + ".png");
    }

    @Override
    public void renderString(GuiGraphics g, net.minecraft.client.gui.Font font, int color) {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(texture, getX() + (width - ICON) / 2, getY() + (height - ICON) / 2, 0, 0, ICON, ICON, ICON, ICON);
    }
}
*///?}
