package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.manifest.TextureAnimation;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * Animated cosmetic textures. The GPU texture is one frame big; every game tick the frame due now (or a blend of two
 * frames, when the animation interpolates) is copied in from the already validated sheet and uploaded, like
 * Minecraft's own animated block textures. All players see the same frame. Render thread only.
 */
public final class AnimatedTextures {
    private static final Map<ResourceLocation, Entry> ENTRIES = new HashMap<>();
    private static final int[] FRAME = new int[2];
    private static long ticks;

    private static final class Entry {
        final PixelTexture texture;
        final int[] sheet;
        final int width;
        final int frameHeight;
        final TextureAnimation animation;
        int shown = -1;
        int shownNext = -1;
        float shownBlend = -1;

        Entry(PixelTexture texture, int[] sheet, int width, TextureAnimation animation) {
            this.texture = texture;
            this.sheet = sheet;
            this.width = width;
            this.frameHeight = animation.frameHeight();
            this.animation = animation;
        }
    }

    private AnimatedTextures() {
    }

    /**
     * Registers an animated texture at {@code location}.
     *
     * @param sheet ARGB pixels of the whole sheet (frames stacked top to bottom), {@code width} wide
     */
    public static void register(ResourceLocation location, String label, int[] sheet, int width, TextureAnimation animation) {
        NativeImage image = new NativeImage(width, animation.frameHeight(), false);
        PixelTexture texture = new PixelTexture(label, image);
        Entry entry = new Entry(texture, sheet, width, animation);
        update(entry);
        texture.register(location);
        ENTRIES.put(location, entry);
    }

    /** The texture at {@code location} was released. */
    public static void forget(ResourceLocation location) {
        ENTRIES.remove(location);
    }

    /** True if {@code location} is an animated texture. */
    public static boolean isAnimated(ResourceLocation location) {
        return ENTRIES.containsKey(location);
    }

    /** Once per client tick: shows the frame due now. */
    public static void tick() {
        ticks++;
        for (Entry e : ENTRIES.values()) update(e);
    }

    private static void update(Entry e) {
        float blend = e.animation.sample(ticks, FRAME);
        int frame = FRAME[0];
        int next = FRAME[1];
        if (frame == e.shown && next == e.shownNext && blend == e.shownBlend) return;
        e.shown = frame;
        e.shownNext = next;
        e.shownBlend = blend;
        NativeImage image = e.texture.pixels();
        if (image == null) return;
        int a = frame * e.frameHeight * e.width;
        int b = next * e.frameHeight * e.width;
        for (int y = 0; y < e.frameHeight; y++) {
            for (int x = 0; x < e.width; x++) {
                int i = y * e.width + x;
                int px = e.sheet[a + i];
                if (blend > 0) px = mix(px, e.sheet[b + i], blend);
                PixelTexture.setPixel(image, x, y, px);
            }
        }
        e.texture.upload();
    }

    private static int mix(int p, int q, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int c0 = (p >>> shift) & 0xFF;
            int c1 = (q >>> shift) & 0xFF;
            out |= (Math.round(c0 + (c1 - c0) * t) & 0xFF) << shift;
        }
        return out;
    }
}
