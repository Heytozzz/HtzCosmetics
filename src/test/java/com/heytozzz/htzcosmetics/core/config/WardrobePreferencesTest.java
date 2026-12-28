package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.Rarity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Favourite cosmetics and card size in the options file, and the list of seen cosmetics. */
class WardrobePreferencesTest {
    @TempDir
    Path dir;

    @Test
    void favouritesAndCardSizeRoundTrip() throws Exception {
        Path file = dir.resolve("htzcosmetics.json");
        ClientConfig c = new ClientConfig();
        c.favoriteCosmetics = List.of("royal_crown", "dragon_wings");
        c.cardSize = 2;
        c.save(file);
        ClientConfig back = ClientConfig.load(file);
        assertEquals(List.of("royal_crown", "dragon_wings"), back.favoriteCosmetics);
        assertEquals(2, back.cardSize);
    }

    @Test
    void badFavouritesAndSizesAreSkipped() throws Exception {
        Path file = dir.resolve("htzcosmetics.json");
        Files.writeString(file, "{\"favoriteCosmetics\":[\"ok\",\"../evil\",\"BAD\",5,\"ok\"],\"cardSize\":7}");
        assertEquals(List.of("ok"), ClientConfig.load(file).favoriteCosmetics);
        assertEquals(1, ClientConfig.load(file).cardSize);
        Files.writeString(file, "{\"favoriteCosmetics\":\"ok\",\"cardSize\":0.5}");
        assertTrue(ClientConfig.load(file).favoriteCosmetics.isEmpty());
        assertEquals(1, ClientConfig.load(file).cardSize);
    }

    @Test
    void aFullOptionsFileStillLoads() throws Exception {
        Path file = dir.resolve("htzcosmetics.json");
        ClientConfig c = new ClientConfig();
        List<String> many = new ArrayList<>();
        for (int i = 0; i < ClientConfig.MAX_FAVORITE_COSMETICS + 50; i++) many.add(String.format("%064d", i));
        c.favoriteCosmetics = many;
        for (String id : many) c.hideChoices.put(id, new HideChoice(false, false));
        c.save(file);
        assertEquals(HideChoice.MAX, ClientConfig.load(file).hideChoices.size());
        assertEquals(ClientConfig.MAX_FAVORITE_COSMETICS, ClientConfig.load(file).favoriteCosmetics.size());
    }

    @Test
    void hideChoicesRoundTripAndBadOnesAreSkipped() throws Exception {
        Path file = dir.resolve("htzcosmetics.json");
        ClientConfig c = new ClientConfig();
        c.hideChoices.put("hero_cape", new HideChoice(false, null));
        c.hideChoices.put("dragon_wings", new HideChoice(true, false));
        c.hideChoices.put("scarf", HideChoice.NONE);
        c.save(file);
        assertEquals(Map.of("hero_cape", new HideChoice(false, null), "dragon_wings", new HideChoice(true, false)),
            ClientConfig.load(file).hideChoices);
        Files.writeString(file, "{\"hideChoices\":{\"ok\":{\"elytra\":true,\"cape\":3},\"../evil\":{\"cape\":true},"
            + "\"empty\":{},\"bad\":1}}");
        assertEquals(Map.of("ok", new HideChoice(null, true)), ClientConfig.load(file).hideChoices);
        Files.writeString(file, "{\"hideChoices\":[1]}");
        assertTrue(ClientConfig.load(file).hideChoices.isEmpty());
    }

    @Test
    void aHideChoiceStartsAsPublished() {
        CosmeticDefinition cape = new CosmeticDefinition("cape", Map.of("en_us", "Cape"), Category.BACK, Rarity.COMMON,
            Anchor.BODY, 1, null, null, null, null, null, true, false, null);
        assertTrue(HideChoice.NONE.hidesElytra(cape));
        assertFalse(HideChoice.NONE.hidesCape(cape));
        HideChoice choice = HideChoice.NONE.toggleCape(cape);
        assertEquals(new HideChoice(true, null), choice);
        assertTrue(choice.hidesCape(cape));
        assertFalse(choice.toggleElytra(cape).hidesElytra(cape));
        assertEquals(HideChoice.NONE, choice.toggleCape(cape), "back to the published value");
    }

    @Test
    void seenCosmetics() throws Exception {
        Path file = dir.resolve("config/seen.txt");
        assertNull(SeenCosmetics.load(file), "never stored");
        SeenCosmetics.save(file, List.of("top_hat", "NOT AN ID", "scarf"));
        assertEquals(Set.of("top_hat", "scarf"), SeenCosmetics.load(file));
        Files.writeString(file, "top_hat\r\n../evil\n\nscarf");
        assertEquals(Set.of("top_hat", "scarf"), SeenCosmetics.load(file));
    }
}
