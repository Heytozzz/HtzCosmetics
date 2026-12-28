package com.heytozzz.htzcosmetics.core.model;

import java.util.List;

/**
 * A validated cosmetic model. Bones are ordered so that every parent comes before its children.
 *
 * @param tintMask pixels that take the player's colour, or null to colour the grey ones
 */
public record CosmeticModel(int format, int textureWidth, int textureHeight, List<Bone> bones, int cubeCount,
                            List<AnimationClip> animations, TintMask tintMask) {
}
