package com.heytozzz.htzcosmetics.core.model;

import com.heytozzz.htzcosmetics.core.manifest.Tint;
import com.heytozzz.htzcosmetics.core.png.DecodedImage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The secondary colours of a texture: the visible pixels that do not take the main colour, split into up to
 * {@link #MAX} groups of alike colours (the gold trim, the brown strap...), so players can change each one too.
 *
 * <p>Worked out from the validated pixels, the same way on every computer: nothing about it is published or sent.
 * Shades of one colour stay together, since they are told apart by hue and saturation much more than by brightness.
 *
 * @param zones  the group of each pixel plus one, 0 = none; {@code zones[y * width + x]}
 * @param colors what each group looks like (0xRRGGBB), the one with the most pixels first
 */
public record TintZones(byte[] zones, int[] colors) {
    /** Most secondary colours of one cosmetic. */
    public static final int MAX = 3;
    /** Groups closer than this are one colour, even if there is room for more. */
    private static final double SAME = 0.2;
    public static final TintZones NONE = new TintZones(new byte[0], new int[0]);

    /** One group of alike colours while they are being joined. */
    private static final class Group {
        final List<Integer> members = new ArrayList<>(); // colour keys
        long count;
        double x, y, z; // sums, weighted by count
        long r, g, b;

        double distance(Group o) {
            double dx = x / count - o.x / o.count;
            double dy = y / count - o.y / o.count;
            double dz = z / count - o.z / o.count;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Big groups count as farther apart: what is joined first is what is seen least. */
        double cost(Group o, long total) {
            double small = Math.min(count, o.count) / (double) total;
            return distance(o) * (0.35 + Math.sqrt(small));
        }

        void add(Group o) {
            members.addAll(o.members);
            count += o.count;
            x += o.x;
            y += o.y;
            z += o.z;
            r += o.r;
            g += o.g;
            b += o.b;
        }

        int color() {
            return (int) (r / count) << 16 | (int) (g / count) << 8 | (int) (b / count);
        }
    }

    /**
     * @param mask the pixels that take the main colour (it may cover one frame of an animated texture), or null = the
     *             grey ones
     */
    public static TintZones of(DecodedImage image, TintMask mask) {
        TintZones fine = of(image, mask, 4);
        return fine != null ? fine : of(image, mask, 3);
    }

    /** @return null if there are too many colours to compare with so many {@code bits} of each channel */
    private static TintZones of(DecodedImage image, TintMask mask, int bits) {
        int w = image.width();
        int h = image.height();
        Map<Integer, Group> byColor = new TreeMap<>(); // sorted: the same order everywhere
        long total = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int px = image.pixel(x, y);
                if (px >>> 24 == 0 || main(px, mask, x, y)) continue;
                Group g = byColor.computeIfAbsent(key(px, bits), k -> {
                    Group n = new Group();
                    n.members.add(k);
                    return n;
                });
                int r = px >> 16 & 255;
                int gr = px >> 8 & 255;
                int b = px & 255;
                double[] at = place(r, gr, b);
                g.count++;
                g.x += at[0];
                g.y += at[1];
                g.z += at[2];
                g.r += r;
                g.g += gr;
                g.b += b;
                total++;
            }
        }
        if (total == 0) return NONE;
        if (bits > 3 && byColor.size() > 400) return null;
        List<Group> groups = new ArrayList<>(byColor.values());
        while (groups.size() > 1) {
            int bestA = 0, bestB = 1;
            double best = Double.MAX_VALUE;
            for (int a = 0; a < groups.size(); a++) {
                for (int b = a + 1; b < groups.size(); b++) {
                    double cost = groups.get(a).cost(groups.get(b), total);
                    if (cost < best) {
                        best = cost;
                        bestA = a;
                        bestB = b;
                    }
                }
            }
            if (groups.size() <= MAX && groups.get(bestA).distance(groups.get(bestB)) > SAME) break;
            groups.get(bestA).add(groups.remove(bestB));
        }
        groups.sort((a, b) -> a.count != b.count ? Long.compare(b.count, a.count) : Integer.compare(a.color(), b.color()));

        byte[] byKey = new byte[1 << 12];
        int[] colors = new int[groups.size()];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = groups.get(i).color();
            for (int k : groups.get(i).members) byKey[k] = (byte) (i + 1);
        }
        byte[] zones = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int px = image.pixel(x, y);
                if (px >>> 24 != 0 && !main(px, mask, x, y)) zones[y * w + x] = byKey[key(px, bits)];
            }
        }
        return new TintZones(zones, colors);
    }

    private static boolean main(int px, TintMask mask, int x, int y) {
        return mask != null ? mask.marked(x, y % mask.height()) : Tint.tintable(px);
    }

    /** The highest bits of each channel: close enough, and fewer colours to compare. */
    private static int key(int px, int bits) {
        int drop = 8 - bits;
        return (px >> 16 & 255) >> drop << 2 * bits | (px >> 8 & 255) >> drop << bits | (px & 255) >> drop;
    }

    /** Where a colour goes to be compared: hue around, saturation outwards, and a little of its brightness upwards. */
    private static double[] place(int r, int g, int b) {
        int max = Math.max(r, Math.max(g, b));
        int chroma = max - Math.min(r, Math.min(g, b));
        if (max == 0) return new double[3];
        double hue = chroma == 0 ? 0 : max == r ? (g - b) / (double) chroma : max == g ? 2 + (b - r) / (double) chroma
            : 4 + (r - g) / (double) chroma;
        // The saturation of a very dark colour is not seen.
        double sat = chroma / (double) max * Math.min(1, max / 80.0);
        double angle = hue * Math.PI / 3;
        return new double[]{StrictMath.cos(angle) * sat, StrictMath.sin(angle) * sat, max / 255.0 * 0.45};
    }

    /**
     * A pixel of a group in a new colour: as much lighter or darker than {@code rgb} as it was than {@code from}, the
     * colour of its group. So a colour looks as chosen whether the original was light or dark.
     */
    public static int apply(int argb, int from, int rgb) {
        int light = light(argb);
        int middle = Math.max(1, light(from));
        int out = argb & 0xFF000000;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int c = rgb >> shift & 255;
            int v = light <= middle ? c * light / middle
                : c + (255 - c) * (light - middle) / (2 * Math.max(1, 255 - middle));
            out |= Math.max(0, Math.min(255, v)) << shift;
        }
        return out;
    }

    private static int light(int rgb) {
        return ((rgb >> 16 & 255) * 299 + (rgb >> 8 & 255) * 587 + (rgb & 255) * 114) / 1000;
    }
}
