package com.heytozzz.htzcosmetics.core.skin;

/**
 * A skin a player put on with the mod.
 *
 * @param hash the texture's name on textures.minecraft.net
 * @param at   when (epoch milliseconds): a profile written later already has it, or something newer
 */
public record SkinChange(String hash, boolean slim, long at) {
}
