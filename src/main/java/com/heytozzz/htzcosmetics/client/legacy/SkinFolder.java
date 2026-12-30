package com.heytozzz.htzcosmetics.client.legacy;

import java.nio.file.Path;

/** Where the game keeps the skins it has downloaded. Set by {@code SkinManagerMixin} when the game starts. */
public final class SkinFolder {
    public static volatile Path path;

    private SkinFolder() {
    }
}
