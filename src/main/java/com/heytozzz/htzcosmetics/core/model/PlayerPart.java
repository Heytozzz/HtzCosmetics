package com.heytozzz.htzcosmetics.core.model;

/**
 * A part of the player's own body that an animation can move (emotes, or a cosmetic that moves the player's arm).
 * {@link #ROOT} moves the whole player around the feet.
 */
public enum PlayerPart {
    ROOT("root"), HEAD("head"), BODY("body"), RIGHT_ARM("right_arm"), LEFT_ARM("left_arm"), RIGHT_LEG("right_leg"),
    LEFT_LEG("left_leg");

    private final String key;

    PlayerPart(String key) {
        this.key = key;
    }

    /** Name used in model files ({@code "player": {"right_arm": ...}}). */
    public String key() {
        return key;
    }

    /** The part with this key, or null. */
    public static PlayerPart byKey(String key) {
        for (PlayerPart p : values()) {
            if (p.key.equals(key)) return p;
        }
        return null;
    }
}
