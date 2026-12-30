package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.client.skin.SkinOverrides;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21.9 {
/*import net.minecraft.world.entity.player.PlayerModelType;
*///?} else {
import net.minecraft.client.resources.PlayerSkin;
//?}

import java.util.function.Supplier;

/** Small differences between Minecraft versions in GUI-related APIs, kept in one place. */
public final class GuiCompat {
    private GuiCompat() {
    }

    /** The account's skin texture and arm type. */
    public record SkinInfo(ResourceLocation texture, boolean slim) {
    }

    public static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        //? if >=26.1 {
        /*g.outline(x, y, w, h, color);
        *///?} else if >=1.21.9 && <1.21.11 {
        /*// submitOutline is painted after everything else, on top of any window opened over it.
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
        *///?} else {
        g.renderOutline(x, y, w, h, color);
        //?}
    }

    /** Skin of the logged-in account (also one put on with the mod just now); the default skin until the real one has downloaded. */
    public static Supplier<SkinInfo> accountSkin(Minecraft mc) {
        //? if >=1.21.9 {
        /*var lookup = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        return () -> {
            var changed = SkinOverrides.skin(mc.getGameProfile());
            var skin = changed != null ? changed : lookup.get();
            return new SkinInfo(skin.body().texturePath(), skin.model() == PlayerModelType.SLIM);
        };
        *///?} else {
        //? if >=1.20.2 {
        var lookup = mc.getSkinManager().lookupInsecure(profile(mc));
        //?} else
        /*var lookup = PlayerSkin.lookup(profile(mc));*/
        return () -> {
            var changed = SkinOverrides.skin(profile(mc));
            var skin = changed != null ? changed : lookup.get();
            return new SkinInfo(skin.texture(), skin.model() == PlayerSkin.Model.SLIM);
        };
        //?}
    }

    /** The profile of the logged-in account. */
    public static com.mojang.authlib.GameProfile profile(Minecraft mc) {
        //? if >=1.20.2 {
        return mc.getGameProfile();
        //?} else
        /*return PlayerSkin.ownProfile();*/
    }

    /** Opens a page in the browser. */
    public static void openUri(String uri) {
        //? if >=26.3 {
        /*com.mojang.blaze3d.Blaze3D.openUri(java.net.URI.create(uri));
        *///?} else if >=1.21.11 {
        /*net.minecraft.util.Util.getPlatform().openUri(uri);
        *///?} else {
        net.minecraft.Util.getPlatform().openUri(uri);
        //?}
    }

    /** Opens a folder in the system's file browser. */
    public static void openPath(java.nio.file.Path path) {
        //? if >=26.3 {
        /*com.mojang.blaze3d.Blaze3D.openPath(path);
        *///?} else if >=1.21.11 {
        /*net.minecraft.util.Util.getPlatform().openPath(path);
        *///?} else if <1.20.5 {
        /*net.minecraft.Util.getPlatform().openFile(path.toFile());
        *///?} else {
        net.minecraft.Util.getPlatform().openPath(path);
        //?}
    }

    //? if >=1.21.9 {
    /*private static KeyMapping.Category category; // registered once, shared by all our keys
    *///?}

    /** Creates a key mapping in our own controls category. */
    public static KeyMapping keyMapping(String name, int defaultKey) {
        //? if >=1.21.9 {
        /*if (category == null) {
            category = KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath(HtzCosmetics.MOD_ID, "main"));
        }
        return new KeyMapping(name, defaultKey, category);
        *///?} else {
        return new KeyMapping(name, defaultKey, "key.categories." + HtzCosmetics.MOD_ID);
        //?}
    }
}
