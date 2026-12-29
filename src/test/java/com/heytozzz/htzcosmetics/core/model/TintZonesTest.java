package com.heytozzz.htzcosmetics.core.model;

import com.heytozzz.htzcosmetics.core.png.DecodedImage;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TintZonesTest {
    private static final int GREY = 0xFF909090, GOLD = 0xFFE0B040, DARK_GOLD = 0xFFA08030, BROWN = 0xFF604020, BLUE = 0xFF3050D0,
        CLEAR = 0x00FF0000;

    private static DecodedImage image(int... argb) {
        return new DecodedImage(argb.length, 1, argb);
    }

    @Test
    void shadesOfOneColourAreOneZone() {
        TintZones z = TintZones.of(image(GREY, GOLD, GOLD, DARK_GOLD, BLUE, BLUE, CLEAR, GREY), null);
        assertArrayEquals(new byte[]{0, 1, 1, 1, 2, 2, 0, 0}, z.zones());
        assertEquals(2, z.colors().length);
        assertEquals(0x3050D0, z.colors()[1]);
    }

    @Test
    void neverMoreThanTheLimitAndNoneWithoutColour() {
        assertEquals(0, TintZones.of(image(GREY, CLEAR), null).colors().length);
        assertEquals(TintZones.MAX, TintZones.of(image(GOLD, BROWN, BLUE, 0xFF20C020, 0xFFD02020, 0xFFE040E0), null).colors().length);
        int[] noise = new int[128 * 128];
        Random random = new Random(1);
        for (int i = 0; i < noise.length; i++) noise[i] = 0xFF000000 | random.nextInt(1 << 24);
        long start = System.nanoTime();
        assertTrue(TintZones.of(new DecodedImage(128, 128, noise), null).colors().length <= TintZones.MAX);
        assertTrue(System.nanoTime() - start < 5_000_000_000L, "even a texture of pure noise is quick");
    }

    @Test
    void aMaskDecidesWhatIsLeft() {
        BitSet bits = new BitSet();
        bits.set(1);
        // The marked gold takes the main colour; the grey that is not marked is a secondary one.
        assertArrayEquals(new byte[]{1, 0, 1}, TintZones.of(image(GREY, GOLD, GREY), new TintMask(3, 1, bits)).zones());
    }

    @Test
    void theNewColourKeepsTheShading() {
        assertEquals(0xFFFF0000, TintZones.apply(BROWN, BROWN, 0xFF0000), "the zone's own colour becomes the chosen one");
        assertEquals(0x80FF0000, TintZones.apply(0x80604020, BROWN, 0xFF0000), "see-through pixels stay so");
        int darker = TintZones.apply(DARK_GOLD, GOLD, 0xFF0000) >> 16 & 255;
        assertTrue(darker < 255 && darker > 120, "" + darker);
        assertTrue((TintZones.apply(GOLD, DARK_GOLD, 0xFF0000) >> 8 & 255) > 0, "lighter pixels go towards white");
    }
}
