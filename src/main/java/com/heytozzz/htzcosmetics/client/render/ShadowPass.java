package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import net.irisshaders.iris.api.v0.IrisApi;

/**
 * Tells whether a shader pack is drawing its shadow map now. Iris draws the players once more for it, as seen from
 * the sun. Glows are light, so they cast no shadow; and as they are worked out for the camera, one worked out in that
 * pass would show up away from the player.
 *
 * <p>Uses Iris' public API, which is only touched once Iris is known to be installed: the mod works the same without
 * it, and any problem with that API only disables this.
 */
public final class ShadowPass {
    private static boolean iris;

    private ShadowPass() {
    }

    /** Client start, only when Iris is installed. */
    public static void irisInstalled() {
        iris = true;
    }

    static boolean active() {
        if (!iris) return false;
        try {
            return Iris.shadowPass();
        } catch (Throwable e) {
            iris = false;
            HtzCosmetics.LOGGER.warn("Could not work with Iris: {}", e.toString());
            return false;
        }
    }

    /** Apart, so that Iris' class is not looked for without Iris. */
    private static final class Iris {
        static boolean shadowPass() {
            return IrisApi.getInstance().isRenderingShadowPass();
        }
    }
}
