package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.Limits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmoteWheelConfigTest {
    @Test
    void keepsEveryPageAndTheProps(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("c.json");
        ClientConfig config = new ClientConfig();
        assertEquals(Limits.EMOTE_WHEEL, config.emoteWheel.size());
        assertTrue(config.showEmoteProps);
        config.emoteWheel.set(0, "floss_emote");
        config.emoteWheel.set(8, "bee_emote");
        config.emoteWheel.set(Limits.EMOTE_WHEEL - 1, "crab_emote");
        config.showEmoteProps = false;
        config.save(file);
        ClientConfig read = ClientConfig.load(file);
        assertEquals(config.emoteWheel, read.emoteWheel);
        assertFalse(read.showEmoteProps);
        // Builds from before the pages reject a longer "emoteWheel" and would lose the whole file.
        String wheel = Files.readString(file).replaceAll("(?s).*\"emoteWheel\": \\[(.*?)].*", "$1");
        assertEquals(Limits.EMOTE_SLOTS, wheel.split(",").length);
    }

    @Test
    void readsAWheelFromBeforeThePages(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("c.json");
        Files.writeString(file, "{\"emoteWheel\": [\"floss_emote\", \"\", \"\", \"\", \"\", \"\", \"\", \"bow_emote\"]}");
        ClientConfig config = ClientConfig.load(file);
        assertEquals("floss_emote", config.emoteWheel.get(0));
        assertEquals("bow_emote", config.emoteWheel.get(7));
        assertEquals("", config.emoteWheel.get(8));
    }
}
