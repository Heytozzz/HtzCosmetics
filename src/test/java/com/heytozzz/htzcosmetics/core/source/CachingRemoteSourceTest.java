package com.heytozzz.htzcosmetics.core.source;

import com.heytozzz.htzcosmetics.core.cache.AssetCache;
import com.heytozzz.htzcosmetics.core.cache.ManifestStore;
import com.heytozzz.htzcosmetics.core.crypto.Hashes;
import com.heytozzz.htzcosmetics.core.manifest.AssetRef;
import com.heytozzz.htzcosmetics.core.net.TestServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CachingRemoteSourceTest {
    @TempDir
    Path dir;

    @Test
    void downloadsOnceThenUsesCacheAndFallsBackWhenOffline() throws Exception {
        byte[] manifest = "{\"m\":1}".getBytes(StandardCharsets.UTF_8);
        byte[] sig = "c2ln".getBytes(StandardCharsets.US_ASCII);
        byte[] asset = "asset-bytes".getBytes(StandardCharsets.UTF_8);
        String sha = Hashes.sha256Hex(asset);
        AssetCache cache = new AssetCache(dir.resolve("cache"), 1 << 20);
        ManifestStore store = new ManifestStore(dir);

        try (TestServer server = new TestServer()) {
            server.routes.put("/manifest.json", TestServer.Reply.ok(manifest));
            server.routes.put("/manifest.json.sig", TestServer.Reply.ok(sig));
            server.routes.put("/a/" + sha, TestServer.Reply.ok(asset));
            CachingRemoteSource source = new CachingRemoteSource(server.client(), server.base(), cache, store);

            assertArrayEquals(manifest, source.manifest());
            assertArrayEquals(sig, source.signature());
            assertArrayEquals(asset, source.asset(sha, 100));
            assertArrayEquals(asset, source.asset(sha, 100));
            assertEquals(1, server.hits("/a/" + sha), "second read comes from the disk cache");
            source.onManifestAccepted(manifest, sig, 7);

            // A tampered cache file is detected and downloaded again.
            Files.writeString(dir.resolve("cache").resolve(sha), "evil");
            assertArrayEquals(asset, source.asset(sha, 100));
            assertEquals(2, server.hits("/a/" + sha));

            assertThrows(IOException.class, () -> source.asset("../../x", 100));
        }

        // Server gone: the stored (previously verified) manifest is offered again; assets come from cache.
        try (TestServer offline = new TestServer()) {
            CachingRemoteSource source = new CachingRemoteSource(offline.client(), offline.base(), cache, store);
            assertArrayEquals(manifest, source.manifest());
            assertArrayEquals(sig, source.signature());
            assertArrayEquals(asset, source.asset(sha, 100));
            assertEquals(7, source.lastAcceptedVersion());
        }
    }

    @Test
    void prefetchDownloadsEverythingMissingAtTheSameTime() throws Exception {
        AssetCache cache = new AssetCache(dir.resolve("cache"), 1 << 20);
        List<AssetRef> refs = new ArrayList<>();
        try (TestServer server = new TestServer()) {
            server.delayMs = 50;
            for (int i = 0; i < 64; i++) {
                byte[] data = ("asset " + i).getBytes(StandardCharsets.UTF_8);
                String sha = Hashes.sha256Hex(data);
                refs.add(new AssetRef(sha, data.length));
                server.routes.put("/a/" + sha, TestServer.Reply.ok(data));
            }
            refs.add(refs.get(0)); // two cosmetics with the same texture
            AssetRef gone = new AssetRef("0".repeat(64), 5);
            refs.add(gone);
            CachingRemoteSource source = new CachingRemoteSource(server.client(), server.base(), cache,
                new ManifestStore(dir));

            source.prefetch(refs);
            assertTrue(server.mostAtOnce.get() > 1, "downloads overlap");
            assertTrue(server.mostAtOnce.get() <= CachingRemoteSource.PARALLEL_DOWNLOADS);
            for (AssetRef ref : refs) {
                assertEquals(1, server.hits("/a/" + ref.sha256()));
                if (ref != gone) assertTrue(cache.has(ref.sha256()));
            }
            assertThrows(IOException.class, () -> source.asset(gone.sha256(), gone.size()), "a failure is still reported");

            source.prefetch(refs.subList(0, 65));
            assertEquals(1, server.hits("/a/" + refs.get(1).sha256()), "nothing is downloaded twice");
        }
    }

    @Test
    void prefetchGivesUpWhenEverythingFails() throws Exception {
        List<AssetRef> refs = new ArrayList<>();
        for (int i = 0; i < 300; i++) refs.add(new AssetRef(Hashes.sha256Hex(new byte[]{(byte) i, (byte) (i >> 8)}), 2));
        try (TestServer server = new TestServer()) { // answers 404 to all
            new CachingRemoteSource(server.client(), server.base(), new AssetCache(dir.resolve("cache"), 1 << 20),
                new ManifestStore(dir)).prefetch(refs);
            assertTrue(server.hits.size() < 2 * CachingRemoteSource.PARALLEL_DOWNLOADS + 1, "asked " + server.hits.size());
        }
    }
}
