package com.heytozzz.htzcosmetics.core.skin;

import com.heytozzz.htzcosmetics.core.png.SafePngDecoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinTest {
    @TempDir
    Path dir;

    /** Every pixel different, all opaque. */
    private static int[] pixels(int rows) {
        int[] p = new int[64 * rows];
        for (int i = 0; i < p.length; i++) p[i] = 0xFF000000 | i * 37;
        return p;
    }

    @Test
    void pngRoundTrip() throws Exception {
        int[] p = pixels(64);
        p[5] = 0x00123456; // see-through pixels lose their colour
        p[6] = 0x80123456;
        byte[] png = new SkinImage(p).toPng();
        assertTrue(SkinImage.looksLikeSkin(png));
        p[5] = 0;
        assertArrayEquals(p, SafePngDecoder.decode(png, 64, 1 << 20).argb());
        assertFalse(SkinImage.looksLikeSkin(new byte[100]));
        png[19] = 65;
        assertFalse(SkinImage.looksLikeSkin(png), "65 wide");
    }

    @Test
    void oldSkinsGetALeftSide() {
        SkinImage skin = SkinImage.of(pixels(32), 32);
        assertEquals(skin.pixel(4, 20), skin.pixel(23, 52), "front of the leg, mirrored");
        assertEquals(skin.pixel(44, 20), skin.pixel(39, 52), "front of the arm, mirrored");
        assertEquals(skin.pixel(40, 20), skin.pixel(43, 52), "outer side of the arm");
        assertFalse(skin.looksSlim());
        assertEquals(0, skin.pixel(40, 8), "a hat with no holes is no hat");
        assertEquals(skin.pixel(8, 8), skin.flat(false, false, true)[4], "so the face shows");
        int[] real = pixels(32);
        real[32] = 0;
        assertEquals(real[8 * 64 + 40], SkinImage.of(real, 32).pixel(40, 8), "one with holes stays");
        assertEquals(pixels(64)[8 * 64 + 40], SkinImage.of(pixels(64), 64).pixel(40, 8), "and so do those of new skins");
    }

    @Test
    void slimArmsAndFlatViews() {
        int[] p = pixels(64);
        for (int y = 20; y < 32; y++) p[y * 64 + 54] = p[y * 64 + 55] = 0;
        SkinImage skin = new SkinImage(p);
        assertTrue(skin.looksSlim());
        int[] front = skin.flat(false, true, false);
        assertEquals(skin.pixel(8, 8), front[4], "face");
        assertEquals(0, front[8 * 16], "slim arms leave a gap");
        assertEquals(skin.pixel(44, 20), front[8 * 16 + 1], "right arm on the left");
        assertEquals(skin.pixel(20, 52), front[20 * 16 + 8], "left leg on the right");
        assertEquals(skin.pixel(40, 8), skin.flat(false, true, true)[4], "hat over the face");
        assertEquals(skin.pixel(51, 20), skin.flat(true, true, false)[8 * 16 + 12], "back of the right arm");
    }

    private static String property(String json) {
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void texturesProperty() {
        SkinTextures t = SkinTextures.parse(property("{\"timestamp\":1700000000123,\"profileId\":\"x\",\"textures\":{\"SKIN\":{\"url\":"
            + "\"http://textures.minecraft.net/texture/abc123\",\"metadata\":{\"model\":\"slim\"}},\"CAPE\":{\"url\":\"http://textures.minecraft.net/texture/ca9e\"}}}"));
        assertEquals(new SkinTextures(1700000000123L, "abc123", true, "ca9e"), t);
        assertEquals(new SkinTextures(1700000000123L, "def", false, "ca9e"), SkinTextures.parse(t.with("def", false).toProperty()), "the cape stays");
        assertEquals(t, SkinTextures.parse(t.toProperty()));
        SkinTextures none = new SkinTextures(0, null, false, null);
        for (String bad : new String[]{null, "", "%%%", property("[]"), property("{\"timestamp\":\"x\",\"textures\":5}")}) {
            assertEquals(none, SkinTextures.parse(bad));
        }
        assertNull(SkinTextures.hashOf("http://textures.minecraft.net.evil.com/texture/abc"));
        assertNull(SkinTextures.hashOf("http://textures.minecraft.net/texture/../abc"));
    }

    @Test
    void library() throws Exception {
        SkinLibrary lib = new SkinLibrary(dir.resolve("skins"));
        assertEquals(List.of(), lib.list());
        byte[] png = new SkinImage(pixels(64)).toPng();
        assertEquals("Ñandú", lib.add("Ñandú/..\\", png, null, null));
        assertEquals("Ñandú 2", lib.add("Ñandú", png, true, "abc"));
        assertEquals("Skin", lib.add("...", png, null, null));
        SkinLibrary.Entry two = entry(lib, "Ñandú 2");
        assertEquals(Boolean.TRUE, two.slim());
        assertEquals("abc", two.hash());
        assertArrayEquals(png, lib.read("Ñandú 2"));

        assertEquals("CON".length() + 1, SkinLibrary.cleanName("CON").length(), "a name Windows keeps for itself");
        assertEquals("Azul", lib.rename("Ñandú 2", "Azul"));
        assertEquals("abc", entry(lib, "Azul").hash(), "keeps its notes");
        assertEquals("Skin 2", lib.rename("Azul", "Skin"), "never over another one");
        assertNull(lib.rename("Skin 2", "///"));

        // Changed outside the game: it no longer is the texture that was put on.
        Files.setLastModifiedTime(lib.folder().resolve("Skin 2.png"), FileTime.fromMillis(1_600_000_000_000L));
        assertNull(entry(lib, "Skin 2").hash());
        assertEquals(Boolean.TRUE, entry(lib, "Skin 2").slim());

        lib.delete("Skin");
        assertEquals(2, lib.list().size());
        Files.writeString(lib.folder().resolve("skins.json"), "broken");
        assertEquals(2, lib.list().size());
        for (int i = 0; i < 80; i++) lib.add("x", png, null, null);
        assertEquals(SkinLibrary.MAX_SKINS, lib.list().size());
        assertNull(lib.add("x", png, null, null), "full");
    }

    private static SkinLibrary.Entry entry(SkinLibrary lib, String name) throws Exception {
        return lib.list().stream().filter(e -> e.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void findsTheFileMinecraftKeeps() {
        // Same as Guava's Hashing.sha1().hashUnencodedChars("abc123"), which the game names its files with.
        assertEquals(java.nio.file.Path.of("skins", "68", "689307d2fc53af0fb941bc1bb42737ce4f3ef540"),
            SkinTextures.gameFile(java.nio.file.Path.of("skins"), "abc123"));
        assertThrows(IllegalArgumentException.class, () -> SkinTextures.gameFile(java.nio.file.Path.of("skins"), "../x"));
    }
}
