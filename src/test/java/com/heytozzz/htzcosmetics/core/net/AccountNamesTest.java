package com.heytozzz.htzcosmetics.core.net;

import com.heytozzz.htzcosmetics.core.ValidationException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountNamesTest {
    private static final String PATH = "/minecraft/profile/lookup/bulk/byname";
    private static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    private static TestServer.Reply ok(String json) {
        return TestServer.Reply.ok(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void recognisesOfflinePlayers() {
        UUID steve = UUID.fromString("5627dd98-e6be-3c21-b8a8-e92344183641"); // what a vanilla server gives "Steve"
        assertTrue(AccountNames.isOffline(steve, "Steve"));
        assertFalse(AccountNames.isOffline(steve, "steve"));
        assertFalse(AccountNames.isOffline(NOTCH, "Notch"));
        String odd = "a\"b";
        assertFalse(AccountNames.isOffline(UUID.nameUUIDFromBytes(("OfflinePlayer:" + odd).getBytes(StandardCharsets.UTF_8)), odd));
    }

    @Test
    void findsAccountsByNameAndRemembersThem() throws Exception {
        try (TestServer server = new TestServer()) {
            AccountNames names = new AccountNames(server.client(), server.base());
            // The answer has the name as the account writes it; players nobody asked about are ignored.
            server.routes.put(PATH, ok("[{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"},"
                + "{\"id\":\"853c80ef3c3749fdaa49938b674adae6\",\"name\":\"jeb_\"}]"));
            List<String> asked = List.of("notch", "nobody_here");
            assertEquals(asked, names.due(asked, 0));
            names.fetch(asked, 0);

            assertEquals("POST", server.lastRequest.get(PATH)[0]);
            assertEquals("[\"notch\",\"nobody_here\"]", server.lastRequest.get(PATH)[1]);
            assertEquals("null", server.lastRequest.get(PATH)[2]); // no access token
            assertEquals(NOTCH, names.get("notch"));
            assertNull(names.get("nobody_here"));
            assertNull(names.get("jeb_"));
            assertEquals(List.of(), names.due(asked, AccountNames.NO_ACCOUNT_TTL_MS));
            assertEquals(List.of("nobody_here"), names.due(asked, AccountNames.NO_ACCOUNT_TTL_MS + 1));
        }
    }

    @Test
    void waitsAfterAnErrorAndAsksInBatches() throws Exception {
        try (TestServer server = new TestServer()) {
            AccountNames names = new AccountNames(server.client(), server.base());
            List<String> many = IntStream.range(0, 25).mapToObj(i -> "player" + i).toList();
            List<String> first = names.due(many, 0);
            assertEquals(many.subList(0, AccountNames.MAX_BATCH), first);
            server.routes.put(PATH, new TestServer.Reply(429, new byte[0], Map.of(), false));
            assertThrows(IOException.class, () -> names.fetch(first, 0));
            assertEquals(List.of(), names.due(many, AccountNames.ERROR_BACKOFF_MS - 1));
            assertEquals(first, names.due(many, AccountNames.ERROR_BACKOFF_MS));

            server.routes.put(PATH, ok("[{\"id\":\"../x\",\"name\":\"player0\"}]"));
            assertThrows(ValidationException.class, () -> names.fetch(first, 0));
            assertNull(names.get("player0"));
            assertThrows(IllegalArgumentException.class, () -> names.fetch(many, 0));
            assertThrows(IllegalArgumentException.class, () -> names.fetch(List.of("a\",\"b"), 0));
        }
    }

    @Test
    void ourOwnClientCannotReachTheNameService() {
        SecureHttp ours = SecureHttp.production("test");
        assertThrows(IOException.class, () -> ours.checkAllowed(URI.create("https://api.minecraftservices.com" + PATH)));
    }
}
