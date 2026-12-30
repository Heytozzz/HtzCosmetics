package com.heytozzz.htzcosmetics.core.net;

import java.net.URI;
import java.util.Set;

/**
 * Our own servers. The mod talks to these and to Mojang's services ({@link MojangSkins}, {@link AccountNames}); {@link SecureHttp} refuses
 * anything else.
 */
public final class Endpoints {
    /** Signed manifest + content-addressed assets (GitHub Pages). */
    public static final URI SITE = URI.create("https://heytozzz.github.io/HtzCosmetics/");
    /** Equipped-cosmetics backend (Cloudflare Worker). */
    public static final URI BACKEND = URI.create("https://htzcosmetics.htzcosmetics-backend.workers.dev/");

    public static final Set<String> ALLOWED_HOSTS = Set.of(SITE.getHost(), BACKEND.getHost());

    private Endpoints() {
    }
}
