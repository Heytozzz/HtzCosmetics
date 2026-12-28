package com.heytozzz.htzcosmetics.core.config;

/**
 * Which pieces of armour a player hides, as a bit mask (0 = all shown, {@link #ALL} = all hidden). Stored in the
 * config, sent to the backend and received for other players with the same numbers.
 */
public final class ArmorPieces {
    public static final int HEAD = 1;
    public static final int CHEST = 2;
    public static final int LEGS = 4;
    public static final int FEET = 8;
    public static final int ALL = HEAD | CHEST | LEGS | FEET;
    /** In display order: helmet, chestplate, leggings, boots. */
    public static final int[] PIECES = {HEAD, CHEST, LEGS, FEET};

    private ArmorPieces() {
    }

    public static boolean valid(long mask) {
        return mask >= 0 && mask <= ALL;
    }

    /** How many pieces the mask hides. */
    public static int count(int mask) {
        return Integer.bitCount(mask & ALL);
    }
}
