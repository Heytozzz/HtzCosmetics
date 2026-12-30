package com.heytozzz.htzcosmetics.client.legacy;

import com.heytozzz.htzcosmetics.client.gui.OutfitsRenderer;
import com.heytozzz.htzcosmetics.client.gui.PlayerPreviewRenderer;
import com.heytozzz.htzcosmetics.client.gui.ThumbnailsRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/** Drawing in menus that newer versions of {@link GuiGraphics} do by themselves. Render thread only. */
public final class LegacyGui {
    private static List<PictureInPictureRenderer<?>> renderers;

    private LegacyGui() {
    }

    /**
     * Draws a 3D scene in its rectangle, over what is already there. The depth buffer is cleared before and after, so the
     * model neither cuts into the menu nor covers what is drawn on top later.
     */
    public static void picture(GuiGraphics g, PictureInPictureRenderState state) {
        if (state.x1() <= state.x0() || state.y1() <= state.y0()) return;
        if (renderers == null) {
            var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            renderers = List.of(new ThumbnailsRenderer(buffers), new PlayerPreviewRenderer(buffers), new OutfitsRenderer(buffers));
        }
        for (PictureInPictureRenderer<?> renderer : renderers) {
            if (renderer.getRenderStateClass().isInstance(state)) draw(g, renderer, state);
        }
    }

    private static <T extends PictureInPictureRenderState> void draw(GuiGraphics g, PictureInPictureRenderer<T> renderer,
                                                                     PictureInPictureRenderState state) {
        g.flush();
        g.enableScissor(state.x0(), state.y0(), state.x1(), state.y1());
        clearDepth();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate((state.x0() + state.x1()) / 2.0F, state.y0() + renderer.getTranslateY(state.y1() - state.y0(), 1), 0);
        pose.scale(state.scale(), state.scale(), -state.scale()); // like the newer versions: towards the viewer is -Z
        renderer.renderToTexture(renderer.getRenderStateClass().cast(state), pose);
        pose.popPose();
        g.flush();
        clearDepth();
        g.disableScissor();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
    }

    private static void clearDepth() {
        RenderSystem.depthMask(true); // or nothing would be cleared
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /** What is drawn from now on goes over everything drawn before. */
    public static void nextStratum(GuiGraphics g) {
        g.flush();
        clearDepth();
    }

    /** Clipping is applied right away in these versions, so there is nothing to pass on. */
    public static ScreenRectangle scissor(GuiGraphics g) {
        return null;
    }

    public static void tooltip(Font font, Component text, int x, int y) {
        tooltips(font, List.of(text), x, y);
    }

    /** Shown at the mouse once the screen has been drawn. */
    public static void tooltips(Font font, List<? extends Component> lines, int x, int y) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen == null) return;
        List<net.minecraft.util.FormattedCharSequence> out = new ArrayList<>(lines.size());
        for (Component line : lines) out.add(line.getVisualOrderText());
        screen.setTooltipForNextRenderPass(out);
    }

    /** These versions leave the background to the screen's own drawing. */
    public static void background(Screen screen, GuiGraphics g) {
        //? if >=1.20.2 {
        screen.renderBackground(g, 0, 0, 0);
        //?} else
        /*screen.renderBackground(g);*/
    }

    /** A whole texture, multiplied by {@code color} (ARGB). */
    public static void blit(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h, int color) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, (color >>> 24) / 255.0F);
        g.blit(texture, x, y, 0, 0, w, h, w, h);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
