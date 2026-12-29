package com.heytozzz.htzcosmetics.core.skin;

import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a player's profile says about their skin: the "textures" property that Mojang writes and servers pass on.
 *
 * @param timestamp when Mojang wrote it (epoch milliseconds)
 * @param skin      name of the skin's texture on textures.minecraft.net, or null (a default skin)
 * @param cape      the same for the cape, or null
 */
public record SkinTextures(long timestamp, String skin, boolean slim, String cape) {
    /** A texture's name: the SHA-256 of its pixels in hex, sometimes without its first zeros. */
    public static final Pattern HASH = Pattern.compile("[0-9a-f]{1,64}");
    private static final Pattern URL = Pattern.compile("https?://textures\\.minecraft\\.net/texture/([0-9a-f]{1,64})");
    private static final int MAX_BYTES = 8 * 1024;

    /** @param value the property's Base64 text; null or anything unexpected gives a profile without skin or date */
    public static SkinTextures parse(String value) {
        try {
            if (value == null) return new SkinTextures(0, null, false, null);
            byte[] json = Base64.getDecoder().decode(value);
            Map<String, Object> root = Json.asObject(StrictJsonParser.parse(json, MAX_BYTES), "textures");
            long timestamp = root.get("timestamp") instanceof Double d ? d.longValue() : 0;
            Map<?, ?> textures = root.get("textures") instanceof Map<?, ?> m ? m : Map.of();
            boolean slim = textures.get("SKIN") instanceof Map<?, ?> skin && skin.get("metadata") instanceof Map<?, ?> meta
                && "slim".equals(meta.get("model"));
            return new SkinTextures(timestamp, hash(textures.get("SKIN")), slim, hash(textures.get("CAPE")));
        } catch (ValidationException | IllegalArgumentException e) {
            return new SkinTextures(0, null, false, null);
        }
    }

    private static String hash(Object texture) {
        return texture instanceof Map<?, ?> m && m.get("url") instanceof String url ? hashOf(url) : null;
    }

    /** The texture's name in a textures.minecraft.net address, or null. */
    public static String hashOf(String url) {
        Matcher m = URL.matcher(url);
        return m.matches() ? m.group(1) : null;
    }

    /** Where Minecraft keeps a texture it has downloaded, in its folder of skins. */
    public static Path gameFile(Path skins, String hash) {
        if (!HASH.matcher(hash).matches()) throw new IllegalArgumentException("bad texture name");
        String name;
        try {
            // Guava's hashUnencodedChars, which the game uses: two bytes per letter, the low one first.
            name = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(hash.getBytes(StandardCharsets.UTF_16LE)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        return skins.resolve(name.substring(0, 2)).resolve(name);
    }

    /** The same profile with another skin. */
    public SkinTextures with(String skin, boolean slim) {
        return new SkinTextures(timestamp, skin, slim, cape);
    }

    /** The property's text for this. Unsigned, so only for this computer. */
    public String toProperty() {
        StringBuilder sb = new StringBuilder("{\"timestamp\":").append(timestamp).append(",\"textures\":{");
        if (skin != null) {
            sb.append("\"SKIN\":{\"url\":\"").append(url(skin)).append('"')
                .append(slim ? ",\"metadata\":{\"model\":\"slim\"}}" : "}");
        }
        if (cape != null) sb.append(skin != null ? "," : "").append("\"CAPE\":{\"url\":\"").append(url(cape)).append("\"}");
        return Base64.getEncoder().encodeToString(sb.append("}}").toString().getBytes(StandardCharsets.US_ASCII));
    }

    private static String url(String hash) {
        if (!HASH.matcher(hash).matches()) throw new IllegalArgumentException("bad texture name");
        return "http://textures.minecraft.net/texture/" + hash;
    }
}
