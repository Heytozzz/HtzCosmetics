package com.heytozzz.htzcosmetics.core.net;

import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;
import com.heytozzz.htzcosmetics.core.skin.SkinImage;
import com.heytozzz.htzcosmetics.core.skin.SkinTextures;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

/**
 * Changes the account's skin at Mojang, as the launcher does, and downloads skins.
 *
 * <p>Changing it is the only thing the mod uses the Minecraft access token for. The client that carries the token can
 * talk to Mojang's account service and to nothing else; the clients for our own servers and for textures cannot reach
 * that service, so the token has no other way to go.
 */
public final class MojangSkins {
    private static final URI SKINS = URI.create("https://api.minecraftservices.com/minecraft/profile/skins");
    private static final URI TEXTURES = URI.create("https://textures.minecraft.net/texture/");
    private static final int MAX_ANSWER_BYTES = 64 * 1024;

    private final SecureHttp account;
    private final SecureHttp textures;

    public MojangSkins(String userAgent) {
        this(new SecureHttp(Set.of(SKINS.getHost()), true, userAgent), new SecureHttp(Set.of(TEXTURES.getHost()), true, userAgent));
    }

    MojangSkins(SecureHttp account, SecureHttp textures) {
        this.account = account;
        this.textures = textures;
    }

    /**
     * Puts a skin on the account.
     *
     * @return the name of its texture on textures.minecraft.net
     */
    public String upload(String accessToken, SkinImage skin, boolean slim) throws IOException, ValidationException {
        String boundary = "htzcosmetics" + Long.toHexString(System.nanoTime());
        byte[] answer = account.post(SKINS, body(boundary, skin.toPng(), slim), "multipart/form-data; boundary=" + boundary,
            accessToken, MAX_ANSWER_BYTES);
        return activeSkin(answer);
    }

    static byte[] body(String boundary, byte[] png, boolean slim) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n"
            + (slim ? "slim" : "classic") + "\r\n--" + boundary
            + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n")
            .getBytes(StandardCharsets.US_ASCII));
        out.writeBytes(png);
        out.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return out.toByteArray();
    }

    /** From the profile Mojang answers with. */
    static String activeSkin(byte[] profile) throws ValidationException {
        Map<String, Object> root = Json.asObject(StrictJsonParser.parse(profile, MAX_ANSWER_BYTES), "profile");
        for (Object v : Json.array(root, "skins", 100)) {
            Map<String, Object> skin = Json.asObject(v, "skin");
            String hash = "ACTIVE".equals(skin.get("state")) && skin.get("url") instanceof String url ? SkinTextures.hashOf(url) : null;
            if (hash != null) return hash;
        }
        throw new ValidationException("no active skin in the answer");
    }

    /** The PNG of a texture. */
    public byte[] download(String hash) throws IOException {
        if (!SkinTextures.HASH.matcher(hash).matches()) throw new IOException("bad texture name");
        return textures.get(TEXTURES.resolve(hash), SkinImage.MAX_FILE_BYTES);
    }
}
