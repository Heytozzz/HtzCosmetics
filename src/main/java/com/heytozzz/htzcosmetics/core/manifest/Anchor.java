package com.heytozzz.htzcosmetics.core.manifest;

/**
 * Body part a cosmetic is attached to. It follows that part's movement and rotation.
 *
 * <p>{@link #ROOT} ("fixed", content format 5) follows only the player as a whole: where it stands and which way its
 * body faces, but not what the head, body or limbs do (crouching, walking, looking around). Its coordinates are
 * the body's: model pixels from the neck.
 */
public enum Anchor {
    HEAD, BODY, LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG, ROOT;

    /** True for {@link #ROOT}: not attached to a moving part. */
    public boolean fixed() {
        return this == ROOT;
    }
}
