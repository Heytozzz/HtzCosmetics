package com.heytozzz.htzcosmetics.core.model;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;

/**
 * The texture pixels that take the player's colour, chosen by hand by the owner (in HtzCosmetics Studio).
 * Without a mask, the grey and white pixels are coloured ({@link com.heytozzz.htzcosmetics.core.manifest.Tint#tintable}).
 *
 * <p>Stored in the model JSON as runs of marked pixels, row by row from the top left:
 * <pre>{@code "tintMask": { "width": 64, "height": 64, "runs": [start, length, start, length, ...] }}</pre>
 * Older mod builds ignore the key and fall back to the grey rule.
 *
 * @param width  must match the texture's width, otherwise the mask is ignored
 * @param height must match the texture's height
 */
public record TintMask(int width, int height, BitSet bits) {
    /** At most this many runs (start + length pairs), so the list fits the JSON limits. */
    public static final int MAX_RUNS = Limits.MAX_JSON_CONTAINER_ENTRIES / 2;

    public boolean marked(int x, int y) {
        return bits.get(y * width + x);
    }

    public boolean fits(int textureWidth, int textureHeight) {
        return width == textureWidth && height == textureHeight;
    }

    public boolean isEmpty() {
        return bits.isEmpty();
    }

    /** {@code marked[y * width + x]}. */
    public static TintMask of(int width, int height, boolean[] marked) {
        BitSet bits = new BitSet(width * height);
        for (int i = 0; i < width * height; i++) if (marked[i]) bits.set(i);
        return new TintMask(width, height, bits);
    }

    /** The "runs" list for the JSON (start, length pairs). */
    public List<Integer> runs() {
        List<Integer> runs = new ArrayList<>();
        int i = bits.nextSetBit(0);
        while (i >= 0) {
            int end = bits.nextClearBit(i);
            runs.add(i);
            runs.add(end - i);
            i = bits.nextSetBit(end);
        }
        return runs;
    }

    public static TintMask parse(Map<String, Object> obj) throws ValidationException {
        int width = (int) Json.integer(obj, "width", 1, Limits.MAX_TEXTURE_DIMENSION);
        int height = (int) Json.integer(obj, "height", 1, Limits.MAX_TEXTURE_DIMENSION);
        int total = width * height;
        List<Object> runs = Json.array(obj, "runs", MAX_RUNS * 2);
        if (runs.size() % 2 != 0) throw new ValidationException("tintMask runs come in pairs");
        BitSet bits = new BitSet(total);
        int previousEnd = 0;
        for (int i = 0; i < runs.size(); i += 2) {
            int start = (int) Json.asInteger(runs.get(i), "tintMask run", 0, total - 1);
            int length = (int) Json.asInteger(runs.get(i + 1), "tintMask run", 1, total);
            if (start < previousEnd) throw new ValidationException("tintMask runs must be sorted and apart");
            if ((long) start + length > total) throw new ValidationException("tintMask run outside the texture");
            bits.set(start, start + length);
            previousEnd = start + length;
        }
        return new TintMask(width, height, bits);
    }
}
