package com.heytozzz.htzcosmetics.core.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientConfigTest {
    @TempDir
    Path dir;

    @Test
    void roundTrip() throws Exception {
        Path file = dir.resolve("config/htzcosmetics.json");
        ClientConfig c = new ClientConfig();
        c.showOthers = false;
        c.sendChangeSignal = false;
        c.suggestSets = false;
        c.equipped = List.of("top_hat", "wings");
        c.save(file);
        ClientConfig back = ClientConfig.load(file);
        assertFalse(back.showOthers);
        assertFalse(back.sendChangeSignal);
        assertTrue(back.showOwn);
        assertFalse(back.suggestSets);
        assertEquals(List.of("top_hat", "wings"), back.equipped);
    }

    @Test
    void locksAndLongSelectionsRoundTrip() throws Exception {
        Path file = dir.resolve("long.json");
        ClientConfig c = new ClientConfig();
        List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 24; i++) many.add(i % 2 == 0 ? "hat_" + i : "hat_" + i + ":ff00aa");
        c.equipped = many;
        c.lockedCosmetics = List.of("top_hat", "BAD id", "wings");
        c.save(file);
        ClientConfig back = ClientConfig.load(file);
        assertEquals(many, back.equipped);
        assertEquals(List.of("top_hat", "wings"), back.lockedCosmetics);
        // Version 0.1.0 gives up on the whole file when "equipped" holds more than ten.
        Object root = com.heytozzz.htzcosmetics.core.json.StrictJsonParser.parse(Files.readAllBytes(file), 1 << 20);
        assertEquals(10, ((List<?>) ((java.util.Map<?, ?>) root).get("equipped")).size());
    }

    /** A whole wheel (every page): these slots first, the rest empty. */
    private static List<String> wheel(String... first) {
        List<String> slots = new java.util.ArrayList<>(List.of(first));
        while (slots.size() < com.heytozzz.htzcosmetics.core.Limits.EMOTE_WHEEL) slots.add("");
        return slots;
    }

    @Test
    void emoteWheelRoundTrip() throws Exception {
        Path file = dir.resolve("wheel.json");
        ClientConfig c = new ClientConfig();
        assertEquals(wheel(), c.emoteWheel);
        c.emoteWheel = new java.util.ArrayList<>(List.of("wave", "", "dance", "", "", "", "", "bow"));
        c.emoteThirdPerson = false;
        c.save(file);
        ClientConfig back = ClientConfig.load(file);
        assertEquals(wheel("wave", "", "dance", "", "", "", "", "bow"), back.emoteWheel);
        assertFalse(back.emoteThirdPerson);
        assertTrue(back.showEmotes);

        java.nio.file.Files.writeString(file, "{\"emoteWheel\": [\"wave\", \"BAD id\", 5]}");
        assertEquals(wheel("wave"), ClientConfig.load(file).emoteWheel);
    }

    @Test
    void brokenOrHostileFilesFallBackToDefaults() throws Exception {
        Path file = dir.resolve("htzcosmetics.json");
        for (String content : new String[]{"not json", "[]", "{\"showOthers\":\"yes\"}", "{".repeat(50_000), ""}) {
            Files.writeString(file, content);
            ClientConfig c = ClientConfig.load(file);
            assertTrue(c.showOthers);
            assertTrue(c.equipped.isEmpty());
        }
        Files.writeString(file, "{\"equipped\":[\"ok\",\"../evil\",\"BAD\",5,\"ok\"],\"unknown\":1}");
        assertEquals(List.of("ok"), ClientConfig.load(file).equipped);
        assertTrue(ClientConfig.load(dir.resolve("missing.json")).showOwn);
    }
}
