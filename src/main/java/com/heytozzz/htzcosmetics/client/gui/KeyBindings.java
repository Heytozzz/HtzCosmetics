package com.heytozzz.htzcosmetics.client.gui;

import java.util.function.IntSupplier;

/** Key codes of our key bindings, set by the loader entrypoint (screens cannot ask the loader themselves). */
public final class KeyBindings {
    /** The key that opens the emote wheel (-1 = unknown or unbound). */
    public static volatile IntSupplier emoteWheelKey = () -> -1;

    private KeyBindings() {
    }
}
