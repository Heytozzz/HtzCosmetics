package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Players in a window or on the emote wheel: the saved sets, each worn by the player, or the wheel's emotes. Not part of {@link ThumbnailsRenderState}:
 * Minecraft keeps one picture per kind, and the cards behind the window need theirs.
 */
public record OutfitsRenderState(List<Thumb> thumbs, float seconds, int x0, int y0, int x1, int y1,
                                 ScreenRectangle scissorArea, ScreenRectangle bounds)
    implements PictureInPictureRenderState {

    /** The player wearing {@code worn}, centered at (cx, cy) in screen (GUI) coordinates, {@code size} GUI pixels tall. */
    public record Thumb(PlayerModel model, ResourceLocation skin, List<CosmeticRenderUtil.Worn> worn, int cx, int cy,
                        int size, float yawDegrees) {
    }

    public static OutfitsRenderState of(List<Thumb> thumbs, float seconds, int x0, int y0, int x1, int y1,
                                        ScreenRectangle scissor) {
        return new OutfitsRenderState(List.copyOf(thumbs), seconds, x0, y0, x1, y1, scissor,
            PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor));
    }

    @Override
    public float scale() {
        return 1.0F;
    }
}
