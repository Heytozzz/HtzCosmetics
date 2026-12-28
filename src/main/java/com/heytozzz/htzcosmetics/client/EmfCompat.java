package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import net.minecraft.client.model.HumanoidModel;

import java.util.UUID;

/**
 * Works with Entity Model Features (Fresh Animations, FA: Player Extension, Touch'n Motion...). EMF animates the
 * player after vanilla does and would overwrite what emotes and cosmetics do to the player's body:
 * <ul>
 *   <li>while a player plays an emote, EMF's animations for that player are paused, so the emote shows;</li>
 *   <li>otherwise, what cosmetics do to the player is added after EMF's animation (EMF's animation hook), on the
 *       parts EMF really draws.</li>
 * </ul>
 * This class never touches EMF itself: {@link EmfHooks} does, and it is only loaded once EMF is known to be
 * installed, so the mod works the same without it. Any problem with EMF's API only disables this.
 */
public final class EmfCompat {
    private static boolean active;

    private EmfCompat() {
    }

    /** Client start, only when EMF is installed. */
    public static void init() {
        try {
            EmfHooks.install();
            active = true;
            HtzCosmetics.LOGGER.info("Entity Model Features found: emotes pause its animations{}",
                EmfHooks.hookActive() ? ", cosmetics move the player after them" : "");
        } catch (Throwable e) {
            HtzCosmetics.LOGGER.warn("Could not work with Entity Model Features: {}", e.toString());
        }
    }

    /**
     * True if EMF will animate {@code model} for {@code player} and our pose is added afterwards by its hook, so
     * vanilla's step must not add it too.
     */
    public static boolean posedAfterEmf(HumanoidModel<?> model, UUID player) {
        if (!active || player == null || Emotes.current(player) != null) return false; // emotes pause EMF
        try {
            return EmfHooks.hookActive() && EmfHooks.animates(model);
        } catch (Throwable e) {
            active = false;
            return false;
        }
    }
}
