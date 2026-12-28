package com.heytozzz.htzcosmetics.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
//? if >=26.4 {
/*import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;

import java.util.HashMap;
import java.util.Map;
*///?} else {
import net.minecraft.client.renderer.texture.DynamicTexture;
//?}

/**
 * A texture made from pixels in memory, registered under a name. Minecraft 26.4 removed its own class for this
 * ({@code DynamicTexture}). Always free it with {@link #release}, never through the texture manager: since 26.4 the
 * manager only forgets the name and leaves the texture in video memory. Render thread only.
 */
public final class PixelTexture {
    //? if >=26.4 {
    /*private static final Map<ResourceLocation, PixelTexture> LIVE = new HashMap<>();

    private final NativeImage pixels;
    private final TextureResources gpu;

    public PixelTexture(String label, NativeImage pixels) {
        this.pixels = pixels;
        this.gpu = TextureResources.from2dImage(() -> label, pixels); // also uploads
    }

    // Makes the texture usable as id; whatever had that name before is freed.
    public void register(ResourceLocation id) {
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(gpu));
        PixelTexture old = LIVE.put(id, this);
        if (old != null && old != this) old.close();
    }

    public static void release(ResourceLocation id) {
        Minecraft.getInstance().getTextureManager().release(id);
        PixelTexture old = LIVE.remove(id);
        if (old != null) old.close();
    }

    public NativeImage pixels() {
        return pixels;
    }

    // Sends changed pixels to the graphics card.
    public void upload() {
        pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), gpu.texture());
    }

    private void close() {
        gpu.close();
        pixels.close();
    }
    *///?} else {
    private final DynamicTexture texture;

    public PixelTexture(String label, NativeImage pixels) {
        this.texture = new DynamicTexture(() -> label, pixels); // also uploads
    }

    /** Makes the texture usable as {@code id}; whatever had that name before is freed. */
    public void register(ResourceLocation id) {
        Minecraft.getInstance().getTextureManager().register(id, texture);
    }

    public static void release(ResourceLocation id) {
        Minecraft.getInstance().getTextureManager().release(id);
    }

    public NativeImage pixels() {
        return texture.getPixels();
    }

    /** Sends changed {@link #pixels} to the graphics card. */
    public void upload() {
        texture.upload();
    }
    //?}
}
