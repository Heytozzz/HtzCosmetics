package com.heytozzz.htzcosmetics.core.net;

import com.heytozzz.htzcosmetics.core.model.TintZones;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The colours a player chose for one cosmetic, 0xRRGGBB each.
 *
 * @param main the main colour, or null = the default one
 * @param more the secondary colours ({@link TintZones}), null = as in the texture; without nulls at the end
 */
public record WornColors(Integer main, List<Integer> more) {
    public static final WornColors NONE = new WornColors(null, List.of());

    public WornColors {
        List<Integer> clean = new ArrayList<>(more.subList(0, Math.min(more.size(), TintZones.MAX)));
        while (!clean.isEmpty() && clean.get(clean.size() - 1) == null) clean.remove(clean.size() - 1);
        more = Collections.unmodifiableList(clean); // List.copyOf takes no nulls
    }

    /** @param part 0 = the main colour, 1 and up = the secondary ones */
    public Integer get(int part) {
        return part == 0 ? main : part <= more.size() ? more.get(part - 1) : null;
    }

    public WornColors with(int part, Integer rgb) {
        if (part == 0) return new WornColors(rgb, more);
        List<Integer> next = new ArrayList<>(more);
        while (next.size() < part) next.add(null);
        next.set(part - 1, rgb);
        return new WornColors(main, next);
    }
}
