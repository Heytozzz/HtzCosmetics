package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;

/**
 * What the player chose to hide while using one cosmetic: their own cape and the elytra. {@code null} = as the
 * cosmetic was published, also when that changes later.
 */
public record HideChoice(Boolean cape, Boolean elytra) {
    public static final HideChoice NONE = new HideChoice(null, null);
    /** Most cosmetics with a choice of their own. */
    public static final int MAX = 200;

    /** Only what sits where the cape and the elytra are lets the player choose. */
    public static boolean isFor(CosmeticDefinition def) {
        return def.category() == Category.BACK || def.category() == Category.AURA;
    }

    public boolean isEmpty() {
        return cape == null && elytra == null;
    }

    public boolean hidesCape(CosmeticDefinition def) {
        return cape != null ? cape : def.hideCape();
    }

    public boolean hidesElytra(CosmeticDefinition def) {
        return elytra != null ? elytra : def.hideElytra();
    }

    /** Hides or shows the cape; choosing what was published is no choice. */
    public HideChoice toggleCape(CosmeticDefinition def) {
        boolean hide = !hidesCape(def);
        return new HideChoice(hide == def.hideCape() ? null : hide, elytra);
    }

    public HideChoice toggleElytra(CosmeticDefinition def) {
        boolean hide = !hidesElytra(def);
        return new HideChoice(cape, hide == def.hideElytra() ? null : hide);
    }
}
