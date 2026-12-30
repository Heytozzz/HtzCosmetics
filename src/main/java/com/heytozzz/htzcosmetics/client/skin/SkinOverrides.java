package com.heytozzz.htzcosmetics.client.skin;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import com.heytozzz.htzcosmetics.client.Accounts;
import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.core.skin.SkinChange;
import com.heytozzz.htzcosmetics.core.skin.SkinTextures;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
//? if >=1.21.9 {
/*import net.minecraft.world.entity.player.PlayerSkin;
*///?} else {
import net.minecraft.client.resources.PlayerSkin;
//?}

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Skins put on with the mod during the game. A server tells everyone a player's skin only when that player joins; until
 * then these are shown instead. They are loaded by Minecraft's own skin manager, from Mojang's texture server.
 */
public final class SkinOverrides {
    private static final Map<UUID, SkinChange> CHANGES = new ConcurrentHashMap<>();
    /** Render thread only: what the skin manager answered, by player. */
    private static final Map<UUID, Loaded> LOADED = new ConcurrentHashMap<>();

    /** @param property the textures of the profile this was made from */
    private record Loaded(SkinChange change, String property, Supplier<PlayerSkin> skin) {
    }

    private SkinOverrides() {
    }

    /** Any thread. */
    public static void set(UUID player, SkinChange change) {
        if (change == null) return;
        SkinChange old = CHANGES.get(player);
        if (old == null || old.at() < change.at()) CHANGES.put(player, change);
    }

    public static SkinChange get(UUID player) {
        return CHANGES.get(player);
    }

    public static void forget(UUID player) {
        CHANGES.remove(player);
        LOADED.remove(player);
    }

    public static void clearAllExcept(UUID player) {
        CHANGES.keySet().removeIf(id -> !id.equals(player));
        LOADED.keySet().removeIf(id -> !id.equals(player));
    }

    /**
     * The skin to show for a player instead of their profile's, or null: they changed nothing, the profile is newer
     * (they joined again), or the new skin is still downloading.
     */
    public static PlayerSkin skin(GameProfile profile) {
        if (CHANGES.isEmpty() || profile == null) return null;
        UUID player = Accounts.of(id(profile));
        SkinChange change = player == null ? null : CHANGES.get(player);
        if (change == null) return null;
        String property = property(profile);
        Loaded loaded = LOADED.get(player);
        if (loaded == null || loaded.change() != change || !java.util.Objects.equals(loaded.property(), property)) {
            SkinTextures textures = SkinTextures.parse(property);
            // Your own is always the newest: the one of this session's profile is from when the game started.
            boolean newer = player.equals(ClientState.self()) || change.at() > textures.timestamp();
            loaded = new Loaded(change, property, newer ? lookup(withTextures(profile, textures.with(change.hash(), change.slim()))) : null);
            LOADED.put(player, loaded);
        }
        if (loaded.skin() == null) return null;
        PlayerSkin skin = loaded.skin().get();
        return texture(skin).getPath().startsWith("skins/") ? skin : null; // else the default one, while it loads
    }

    /** What a profile says about its skin. */
    public static SkinTextures textures(GameProfile profile) {
        return SkinTextures.parse(property(profile));
    }

    private static UUID id(GameProfile profile) {
        //? if >=1.21.9 {
        /*return profile.id();
        *///?} else {
        return profile.getId();
        //?}
    }

    private static String property(GameProfile profile) {
        //? if >=1.21.9 {
        /*PropertyMap properties = profile.properties();
        *///?} else {
        PropertyMap properties = profile.getProperties();
        //?}
        for (Property p : properties.get("textures")) {
            //? if >=1.20.2 {
            return p.value();
            //?} else
            /*return p.getValue();*/
        }
        return null;
    }

    private static GameProfile withTextures(GameProfile profile, SkinTextures textures) {
        Property property = new Property("textures", textures.toProperty());
        //? if >=1.21.9 {
        /*Multimap<String, Property> map = LinkedHashMultimap.create();
        map.put("textures", property);
        return new GameProfile(profile.id(), profile.name(), new PropertyMap(map));
        *///?} else {
        GameProfile copy = new GameProfile(profile.getId(), profile.getName());
        copy.getProperties().put("textures", property);
        return copy;
        //?}
    }

    private static Supplier<PlayerSkin> lookup(GameProfile profile) {
        //? if >=1.21.9 {
        /*return Minecraft.getInstance().getSkinManager().createLookup(profile, false);
        *///?} else if <1.20.2 {
        /*return PlayerSkin.lookup(profile);
        *///?} else {
        return Minecraft.getInstance().getSkinManager().lookupInsecure(profile);
        //?}
    }

    private static ResourceLocation texture(PlayerSkin skin) {
        //? if >=1.21.9 {
        /*return skin.body().texturePath();
        *///?} else {
        return skin.texture();
        //?}
    }
}
