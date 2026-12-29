package com.heytozzz.htzcosmetics.core.skin;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

/**
 * A 64x64 player skin.
 *
 * @param argb pixels row by row, each 0xAARRGGBB
 */
public record SkinImage(int[] argb) {
    public static final int SIZE = 64;
    /** Bigger files are no skins. */
    public static final int MAX_FILE_BYTES = 64 * 1024;
    private static final byte[] MAGIC = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    /** One face of the player in the skin: where it is, and where it goes in {@link #flat}. */
    private record Face(int u, int v, int w, int h, int x, int y) {
    }

    public SkinImage {
        if (argb.length != SIZE * SIZE) throw new IllegalArgumentException("a skin has 64x64 pixels");
    }

    public int pixel(int x, int y) {
        return argb[y * SIZE + x];
    }

    /** Whether these bytes start like a PNG with the size of a skin: 64x64, or 64x32 (before 2014). */
    public static boolean looksLikeSkin(byte[] png) {
        if (png.length < 33 || png.length > MAX_FILE_BYTES || !Arrays.equals(MAGIC, Arrays.copyOf(png, 8))) return false;
        return number(png, 16) == SIZE && (number(png, 20) == SIZE || number(png, 20) == SIZE / 2);
    }

    private static int number(byte[] data, int at) {
        return (data[at] & 255) << 24 | (data[at + 1] & 255) << 16 | (data[at + 2] & 255) << 8 | data[at + 3] & 255;
    }

    /** @param rows 64 or 32; an old 64x32 skin gets its left arm and leg from the right ones, as Minecraft does */
    public static SkinImage of(int[] argb, int rows) {
        if (rows == SIZE) return new SkinImage(argb.clone());
        int[] out = Arrays.copyOf(argb, SIZE * SIZE);
        mirrorLimb(out, 0, 16, 16, 48);  // leg
        mirrorLimb(out, 40, 16, 32, 48); // arm
        clearOpaqueHat(out);
        return new SkinImage(out);
    }

    /**
     * Many skins from when the hat could not be seen through fill it with one colour; Minecraft shows no hat then, if
     * nothing in the right half of the picture is see-through.
     */
    private static void clearOpaqueHat(int[] p) {
        for (int y = 0; y < SIZE / 2; y++) {
            for (int x = SIZE / 2; x < SIZE; x++) if (p[y * SIZE + x] >>> 24 < 128) return;
        }
        for (int y = 0; y < 16; y++) Arrays.fill(p, y * SIZE + SIZE / 2, (y + 1) * SIZE, 0);
    }

    /** Copies a 4x12x4 limb mirrored: its two sides also change places. */
    private static void mirrorLimb(int[] p, int u, int v, int toU, int toV) {
        mirror(p, u + 4, v, 4, 4, toU + 4, toV);           // top
        mirror(p, u + 8, v, 4, 4, toU + 8, toV);           // bottom
        mirror(p, u, v + 4, 4, 12, toU + 8, toV + 4);      // outer side
        mirror(p, u + 4, v + 4, 4, 12, toU + 4, toV + 4);  // front
        mirror(p, u + 8, v + 4, 4, 12, toU, toV + 4);      // inner side
        mirror(p, u + 12, v + 4, 4, 12, toU + 12, toV + 4); // back
    }

    private static void mirror(int[] p, int x, int y, int w, int h, int toX, int toY) {
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) p[(toY + j) * SIZE + toX + w - 1 - i] = p[(y + j) * SIZE + x + i];
        }
    }

    /** Slim (three pixel wide) arms leave the last columns of the arm empty. */
    public boolean looksSlim() {
        for (int y = 20; y < 32; y++) {
            if (pixel(54, y) >>> 24 != 0 || pixel(55, y) >>> 24 != 0) return false;
        }
        return true;
    }

    /**
     * The player seen from the front or from behind, 16 pixels wide and 32 high; 0 = nothing there.
     *
     * @param outer with the hat, the jacket... over the body
     */
    public int[] flat(boolean back, boolean slim, boolean outer) {
        int[] out = new int[16 * 32];
        int arm = slim ? 3 : 4;
        for (int layer = 0; layer < (outer ? 2 : 1); layer++) {
            boolean over = layer == 1;
            // The player's right is on the left when seen from the front.
            int rightArm = over ? 32 : 16;
            int leftArmU = over ? 48 : 32;
            Face[] faces = back ? new Face[]{
                new Face(over ? 56 : 24, 8, 8, 8, 4, 0), new Face(32, over ? 36 : 20, 8, 12, 4, 8),
                new Face(leftArmU + 8 + arm, 52, arm, 12, 4 - arm, 8), new Face(48 + arm, rightArm + 4, arm, 12, 12, 8),
                new Face(over ? 12 : 28, 52, 4, 12, 4, 20), new Face(12, over ? 36 : 20, 4, 12, 8, 20)}
                : new Face[]{
                new Face(over ? 40 : 8, 8, 8, 8, 4, 0), new Face(20, over ? 36 : 20, 8, 12, 4, 8),
                new Face(44, rightArm + 4, arm, 12, 4 - arm, 8), new Face(leftArmU + 4, 52, arm, 12, 12, 8),
                new Face(4, over ? 36 : 20, 4, 12, 4, 20), new Face(over ? 4 : 20, 52, 4, 12, 8, 20)};
            for (Face f : faces) {
                for (int y = 0; y < f.h(); y++) {
                    for (int x = 0; x < f.w(); x++) {
                        int px = pixel(f.u() + x, f.v() + y);
                        if (px >>> 24 >= 128) out[(f.y() + y) * 16 + f.x() + x] = px | 0xFF000000;
                    }
                }
            }
        }
        return out;
    }

    /** A plain RGBA PNG of these pixels: nothing else a file may have carried (texts, dates...) is kept. */
    public byte[] toPng() {
        try {
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            try (DeflaterOutputStream z = new DeflaterOutputStream(raw, new java.util.zip.Deflater(9))) {
                for (int y = 0; y < SIZE; y++) {
                    z.write(0); // no filter
                    for (int x = 0; x < SIZE; x++) {
                        int px = pixel(x, y);
                        if (px >>> 24 == 0) px = 0;
                        z.write(px >> 16);
                        z.write(px >> 8);
                        z.write(px);
                        z.write(px >>> 24);
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(MAGIC);
            chunk(out, "IHDR", new byte[]{0, 0, 0, SIZE, 0, 0, 0, SIZE, 8, 6, 0, 0, 0});
            chunk(out, "IDAT", raw.toByteArray());
            chunk(out, "IEND", new byte[0]);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e); // never: everything is in memory
        }
    }

    private static void chunk(ByteArrayOutputStream to, String type, byte[] data) throws IOException {
        DataOutputStream out = new DataOutputStream(to);
        byte[] name = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        out.writeInt(data.length);
        out.write(name);
        out.write(data);
        out.writeInt((int) crc.getValue());
    }
}
