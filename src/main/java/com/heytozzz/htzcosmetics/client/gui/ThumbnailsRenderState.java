package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.render.BakedCosmetic;
import com.heytozzz.htzcosmetics.core.net.WornColors;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * All cosmetic thumbnails visible in the menu, drawn in ONE 3D pass (Minecraft keeps a single renderer per kind).
 *
 * @param thumbs  thumbnails with their centers in screen (GUI) coordinates
 * @param outfits the player wearing each listed set
 */
public record ThumbnailsRenderState(List<Thumb> thumbs, List<PlayerThumb> players,
                                    List<OutfitsRenderState.Thumb> outfits, float seconds, int x0, int y0, int x1,
                                    int y1, ScreenRectangle scissorArea, ScreenRectangle bounds)
    implements PictureInPictureRenderState {

    /** One cosmetic in {@code color} (null = default) drawn centered at (cx, cy), fitted into {@code size} GUI pixels. */
    public record Thumb(BakedCosmetic cosmetic, WornColors color, int cx, int cy, int size, float yawDegrees) {
    }

    /** An emote: the player (with {@code skin}) doing it (null = just standing), centered at (cx, cy) and fitted into {@code size} GUI pixels. */
    public record PlayerThumb(PlayerModel model, ResourceLocation skin, BakedCosmetic emote, int cx, int cy, int size,
                              float yawDegrees) {
    }

    public static ThumbnailsRenderState of(List<Thumb> thumbs, List<PlayerThumb> players,
                                           List<OutfitsRenderState.Thumb> outfits, float seconds, int x0, int y0,
                                           int x1, int y1, ScreenRectangle scissor) {
        return new ThumbnailsRenderState(List.copyOf(thumbs), List.copyOf(players), List.copyOf(outfits), seconds, x0, y0, x1, y1, scissor,
            PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissor));
    }

    @Override
    public float scale() {
        return 1.0F;
    }
}
