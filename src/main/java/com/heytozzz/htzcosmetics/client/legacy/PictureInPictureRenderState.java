package com.heytozzz.htzcosmetics.client.legacy;

import net.minecraft.client.gui.navigation.ScreenRectangle;

/** A 3D scene shown inside a rectangle of a menu. */
public interface PictureInPictureRenderState {
    int x0();

    int x1();

    int y0();

    int y1();

    float scale();

    ScreenRectangle scissorArea();

    ScreenRectangle bounds();

    static ScreenRectangle getBounds(int x0, int y0, int x1, int y1, ScreenRectangle scissor) {
        ScreenRectangle area = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0);
        return scissor != null ? scissor.intersection(area) : area;
    }
}
