package com.heytozzz.htzcosmetics.client.legacy;

//? if <1.20.2 {
/*import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;
import java.util.function.Supplier;

// A player's skin; Minecraft has this class since 1.20.2.
public record PlayerSkin(ResourceLocation texture, Model model) {
    public enum Model {
        SLIM, WIDE
    }

    private static volatile PropertyMap own;

    // In the background, at the start: Minecraft asks Mojang for them and waits for the answer.
    public static void loadOwn() {
        own = Minecraft.getInstance().getProfileProperties();
    }

    public static GameProfile ownProfile() {
        var user = Minecraft.getInstance().getUser();
        GameProfile profile = new GameProfile(user.getProfileId(), user.getName());
        PropertyMap properties = own;
        if (properties != null) profile.getProperties().putAll(properties);
        return profile;
    }

    // The default skin until the profile's own has downloaded.
    public static Supplier<PlayerSkin> lookup(GameProfile profile) {
        UUID id = profile.getId();
        PlayerSkin[] skin = {new PlayerSkin(DefaultPlayerSkin.getDefaultSkin(id),
            DefaultPlayerSkin.getSkinModelName(id).equals("slim") ? Model.SLIM : Model.WIDE)};
        Minecraft.getInstance().getSkinManager().registerSkins(profile, (type, location, texture) -> {
            if (type == MinecraftProfileTexture.Type.SKIN) {
                skin[0] = new PlayerSkin(location, "slim".equals(texture.getMetadata("model")) ? Model.SLIM : Model.WIDE);
            }
        }, false);
        return () -> skin[0];
    }
}
*///?}
