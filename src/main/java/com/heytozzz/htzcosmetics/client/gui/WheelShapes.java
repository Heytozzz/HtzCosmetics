package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.client.render.PixelTexture;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
//? if >=26.4 {
/*import net.minecraft.client.gui.GuiPipeline;
*///?} else if >=1.21.6 {
import net.minecraft.client.renderer.RenderPipelines;
//?}
import net.minecraft.resources.ResourceLocation;

/**
 * The round shapes of the emote wheel. Minecraft's GUI only draws rectangles, so each shape is a small white texture
 * made once at the real size in screen pixels (smooth at any GUI scale) and coloured when drawn.
 */
final class WheelShapes {
    /** Outer and inner radius of the ring, and radius of the disc in the middle, in GUI pixels. */
    final float outer;
    final float inner;
    final float disc;
    private final int scale; // screen pixels per GUI pixel

    private final Shape[] body = new Shape[2]; // the sector pointing up and the one pointing up and right
    private final Shape[] tint = new Shape[2];
    private final Shape[] rim = new Shape[2];
    private final Shape middle;
    private final Shape middleRing;
    private final Shape glow;

    private static WheelShapes last;

    /** A texture whose top-left corner is at (x, y) from the wheel's centre, in screen pixels; {@code zoom} pixels per texel. */
    private record Shape(ResourceLocation id, int x, int y, int w, int h, int zoom) {
    }

    /** How much of a point (from the wheel's centre, in screen pixels) is covered, 0..1. */
    private interface Coverage {
        float at(float x, float y);
    }

    /** The shapes for a ring of radius {@code outer}; the last ones are kept, so opening the wheel again costs nothing. */
    static WheelShapes of(float outer) {
        int scale = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        if (last == null || last.outer != outer || last.scale != scale) last = new WheelShapes(outer, scale);
        return last;
    }

    private WheelShapes(float outer, int scale) {
        this.outer = outer;
        this.scale = scale;
        inner = outer * 0.42F;
        disc = outer * 0.37F;
        float big = outer * scale;
        float small = inner * scale;
        float half = (float) Math.sin(Math.PI / 8) * big + 2; // half width of a sector
        float low = (float) Math.cos(Math.PI / 8) * small - 2;
        for (int i = 0; i < 2; i++) {
            float angle = (float) Math.toRadians(-90 + 45 * i);
            // Bounds of the sector: straight up, or between straight up and straight right.
            float x0 = i == 0 ? -half : (float) Math.sin(Math.PI / 8) * small - 2;
            float x1 = i == 0 ? half : (float) Math.cos(Math.PI / 8) * big + 2;
            float y0 = i == 0 ? -big - 2 : -x1;
            float y1 = i == 0 ? -low : -x0;
            body[i] = shape("body" + i, x0, y0, x1, y1, 1, (x, y) -> sector(x, y, angle, small, big));
            tint[i] = shape("tint" + i, x0, y0, x1, y1, 1, (x, y) -> {
                float t = Math.max(0, ((float) Math.hypot(x, y) - small) / (big - small));
                return sector(x, y, angle, small, big) * t * t;
            });
            rim[i] = shape("rim" + i, x0, y0, x1, y1, 1, (x, y) ->
                sector(x, y, angle, small, big) * edge(big - 2.2F * scale - (float) Math.hypot(x, y)));
        }
        float d = disc * scale;
        middle = shape("middle", -d - 2, -d - 2, d + 2, d + 2, 1, (x, y) -> edge((float) Math.hypot(x, y) - d));
        middleRing = shape("middle_ring", -d - 2, -d - 2, d + 2, d + 2, 1, (x, y) ->
            edge(Math.abs((float) Math.hypot(x, y) - d + 0.75F * scale) - 0.6F * scale));
        // A soft spot needs no detail: one texel per GUI pixel.
        glow = shape("glow", -d, -d, d, d, scale, (x, y) -> {
            float t = Math.max(0, 1 - (float) Math.hypot(x, y) / d);
            return t * t;
        });
    }

    /** Coverage of a pixel at signed distance {@code d} (negative = inside) from an edge: one pixel of smoothing. */
    private static float edge(float d) {
        return Math.max(0, Math.min(1, 0.5F - d));
    }

    /** An eighth of the ring around {@code angle}, with rounded corners and an even gap to its neighbours. */
    private float sector(float x, float y, float angle, float small, float big) {
        float corner = outer * 0.045F * scale;
        float gap = outer * 0.016F * scale; // half of it
        float along = x * (float) Math.cos(angle) + y * (float) Math.sin(angle);
        float across = Math.abs(y * (float) Math.cos(angle) - x * (float) Math.sin(angle));
        float r = (float) Math.hypot(x, y);
        float out = r - big + corner;
        float in = small + corner - r;
        float side = across * (float) Math.cos(Math.PI / 8) - along * (float) Math.sin(Math.PI / 8) + gap + corner;
        float a = Math.max(out, 0);
        float b = Math.max(in, 0);
        float c = Math.max(side, 0);
        return edge((float) Math.sqrt(a * a + b * b + c * c) + Math.min(Math.max(Math.max(out, in), side), 0) - corner);
    }

    private static Shape shape(String name, float x0, float y0, float x1, float y1, int zoom, Coverage coverage) {
        int x = (int) Math.floor(x0 / zoom);
        int y = (int) Math.floor(y0 / zoom);
        int w = (int) Math.ceil(x1 / zoom) - x;
        int h = (int) Math.ceil(y1 / zoom) - y;
        NativeImage image = new NativeImage(w, h, false);
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                float a = coverage.at((x + i + 0.5F) * zoom, (y + j + 0.5F) * zoom);
                PixelTexture.setPixel(image, i, j, Math.round(255 * a) << 24 | 0xFFFFFF);
            }
        }
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(HtzCosmetics.MOD_ID, "gui/wheel/" + name);
        String label = HtzCosmetics.MOD_ID + " wheel " + name;
        // Registering again under the same name frees the texture of the previous size.
        new PixelTexture(label, image).register(id);
        return new Shape(id, x, y, w, h, zoom);
    }

    /** Draws {@code s} around (cx, cy) in GUI pixels, on whole screen pixels, turned clockwise by quarter turns. */
    private void draw(GuiGraphics g, Shape s, float cx, float cy, int quarters, int color) {
        if (color >>> 24 == 0) return;
        var pose = g.pose();
        pose.pushMatrix();
        //? if >=1.21.6 {
        pose.scale(1.0F / scale, 1.0F / scale);
        pose.translate(Math.round(cx * scale), Math.round(cy * scale));
        if (quarters != 0) pose.rotate((float) (quarters * Math.PI / 2));
        if (s.zoom() != 1) pose.scale(s.zoom(), s.zoom());
        //?} else {
        /*pose.scale(1.0F / scale, 1.0F / scale, 1);
        pose.translate(Math.round(cx * scale), Math.round(cy * scale), 0);
        if (quarters != 0) pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(quarters * 90));
        if (s.zoom() != 1) pose.scale(s.zoom(), s.zoom(), 1);
        *///?}
        //? if >=26.4 {
        /*g.blit(GuiPipeline.TEXTURED, s.id(), s.x(), s.y(), 0, 0, s.w(), s.h(), s.w(), s.h(), color);
        *///?} else if >=1.21.6 {
        g.blit(RenderPipelines.GUI_TEXTURED, s.id(), s.x(), s.y(), 0, 0, s.w(), s.h(), s.w(), s.h(), color);
        //?} else {
        /*com.heytozzz.htzcosmetics.client.legacy.LegacyGui.blit(g, s.id(), s.x(), s.y(), s.w(), s.h(), color);
        *///?}
        pose.popMatrix();
    }

    /** Sector {@code i} of 8 (0 = up, then clockwise): plain, plus {@code tint} towards the outside and on the outer edge. */
    void sector(GuiGraphics g, int i, float cx, float cy, int color, int tintColor, int rimColor) {
        draw(g, body[i % 2], cx, cy, i / 2, color);
        draw(g, tint[i % 2], cx, cy, i / 2, tintColor);
        draw(g, rim[i % 2], cx, cy, i / 2, rimColor);
    }

    void middle(GuiGraphics g, float cx, float cy, int color, int glowColor, int ringColor) {
        draw(g, middle, cx, cy, 0, color);
        draw(g, glow, cx, cy, 0, glowColor);
        draw(g, middleRing, cx, cy, 0, ringColor);
    }
}
