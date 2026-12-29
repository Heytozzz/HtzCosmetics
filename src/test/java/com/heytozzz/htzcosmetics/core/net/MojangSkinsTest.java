package com.heytozzz.htzcosmetics.core.net;

import com.heytozzz.htzcosmetics.core.ValidationException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MojangSkinsTest {
    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void uploadBody() {
        assertEquals("--b\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\nslim\r\n--b\r\nContent-Disposition: form-data; "
            + "name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\nPNG\r\n--b--\r\n",
            new String(MojangSkins.body("b", ascii("PNG"), true), StandardCharsets.US_ASCII));
    }

    @Test
    void readsTheActiveSkin() throws Exception {
        assertEquals("beef", MojangSkins.activeSkin(ascii("{\"id\":\"x\",\"name\":\"y\",\"skins\":["
            + "{\"id\":\"1\",\"state\":\"INACTIVE\",\"url\":\"http://textures.minecraft.net/texture/dead\",\"variant\":\"SLIM\"},"
            + "{\"id\":\"2\",\"state\":\"ACTIVE\",\"url\":\"http://textures.minecraft.net/texture/beef\",\"textureKey\":\"beef\",\"variant\":\"CLASSIC\"}],\"capes\":[]}")));
        assertThrows(ValidationException.class, () -> MojangSkins.activeSkin(ascii("{\"skins\":[]}")));
        assertThrows(ValidationException.class, () -> MojangSkins.activeSkin(ascii("{\"skins\":[{\"state\":\"ACTIVE\",\"url\":\"https://evil.com/texture/beef\"}]}")));
        assertThrows(IOException.class, () -> new MojangSkins("test").download("../x"));
    }

    @Test
    void ourOwnClientCannotReachTheAccountService() {
        // The access token only travels in MojangSkins' own client.
        SecureHttp ours = SecureHttp.production("test");
        assertThrows(IOException.class, () -> ours.checkAllowed(URI.create("https://api.minecraftservices.com/minecraft/profile/skins")));
    }
}
