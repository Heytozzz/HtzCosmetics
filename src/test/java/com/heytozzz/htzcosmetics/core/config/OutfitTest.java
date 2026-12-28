package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.Rarity;
import com.heytozzz.htzcosmetics.core.manifest.Tint;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Saved sets and favourite colours: validation, limits, and what wearing a set means once cosmetics change. */
class OutfitTest {
    @org.junit.jupiter.api.io.TempDir
    Path dir;

    private static CosmeticDefinition def(String id, Category category, Tint tint) {
        return new CosmeticDefinition(id, Map.of("en_us", id), category, Rarity.COMMON, Anchor.HEAD, 1, null, null,
            null, null, tint, false, false, null);
    }

    private static final Tint FREE = new Tint(0xFFFFFF, new int[0], true, true);
    private static final Tint PALETTE = new Tint(0x3070FF, new int[]{0xFF4040}, false, true);
    private static final Map<String, CosmeticDefinition> DEFS = Map.of(
        "top_hat", def("top_hat", Category.HEAD, FREE),
        "crown", def("crown", Category.HEAD, null),
        "wings", def("wings", Category.BACK, PALETTE),
        "wave", def("wave", Category.EMOTE, null));

    @Test
    void namesAreCleaned() {
        assertEquals("Mi set", Outfit.cleanName("  Mi   set \n"));
        assertEquals("Ñandú rojo ★", Outfit.cleanName("Ñandú rojo ★"));
        assertEquals("red", Outfit.cleanName("§cred"), "formatting codes are dropped");
        assertNull(Outfit.cleanName("   "));
        assertNull(Outfit.cleanName("\u0000\u0007"));
        assertNull(Outfit.cleanName(null));
        assertEquals(Outfit.MAX_NAME, Outfit.cleanName("x".repeat(100)).length());
        String emoji = "😀".repeat(30); // characters outside the BMP count once and are never cut in half
        assertEquals(Outfit.MAX_NAME, Outfit.cleanName(emoji).codePointCount(0, Outfit.cleanName(emoji).length()));
    }

    @Test
    void itemsAreValidatedAndCapped() {
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 15; i++) many.add("c" + i);
        assertEquals(10, new Outfit("a", many).items().size());
        assertEquals(List.of("top_hat:3070ff", "wings"),
            new Outfit("a", List.of("top_hat:3070ff", "BAD", "top_hat", "wings", "x:zzzzzz")).items());
    }

    @Test
    void resolveSkipsMissingCosmeticsAndDisallowedColours() {
        Outfit set = new Outfit("party", List.of("gone", "top_hat:00ff00", "crown", "wings:00ff00", "wave"));
        // "gone" no longer exists, "crown" is a second HEAD (first wins), "wave" is an emote (never worn),
        // and wings only allow their palette: back to the default colour.
        assertEquals(List.of("top_hat:00ff00", "wings"), set.resolve(DEFS::get));
        assertEquals(3, set.missing(DEFS::get));
        assertEquals(List.of("wings:ff4040"), new Outfit("p", List.of("wings:ff4040")).resolve(DEFS::get));
    }

    @Test
    void setsAndFavouritesRoundTrip() throws Exception {
        Path file = dir.resolve("htzcosmetics.json");
        ClientConfig c = new ClientConfig();
        assertTrue(c.favoriteColors.isEmpty());
        assertTrue(c.outfits.isEmpty());
        assertEquals(0, c.hiddenArmor);
        assertFalse(c.alwaysShowArmor);
        c.favoriteColors = new ArrayList<>(List.of(0x3070FF, 0xFF4040, 0x3070FF));
        c.outfits = new ArrayList<>(List.of(new Outfit("Fiesta \"día\" \\ 1", List.of("top_hat:3070ff", "wings")),
            new Outfit("Plain", List.of("crown"))));
        c.hiddenArmor = ArmorPieces.HEAD | ArmorPieces.FEET;
        c.alwaysShowArmor = true;
        c.save(file);
        String text = Files.readString(file);
        assertTrue(text.chars().allMatch(ch -> ch < 0x80), "the file stays plain ASCII");
        ClientConfig back = ClientConfig.load(file);
        assertEquals(List.of(0x3070FF, 0xFF4040), back.favoriteColors, "duplicates are dropped");
        assertEquals(2, back.outfits.size());
        assertEquals("Fiesta \"día\" \\ 1", back.outfits.get(0).name());
        assertEquals(List.of("top_hat:3070ff", "wings"), back.outfits.get(0).items());
        assertEquals("Plain", back.outfits.get(1).name());
        assertEquals(ArmorPieces.HEAD | ArmorPieces.FEET, back.hiddenArmor);

        java.nio.file.Files.writeString(file, "{\"hiddenArmor\": 99}");
        assertEquals(0, ClientConfig.load(file).hiddenArmor, "an invalid mask is ignored");
        java.nio.file.Files.writeString(file, "{\"hideArmor\": true}");
        assertEquals(ArmorPieces.ALL, ClientConfig.load(file).hiddenArmor, "the early single switch means all pieces");
        assertTrue(back.alwaysShowArmor);
    }

    @Test
    void handEditedFavouritesAndSetsAreReadLeniently() throws Exception {
        Path file = dir.resolve("hand.json");
        StringBuilder colors = new StringBuilder();
        for (int i = 0; i < 40; i++) colors.append(i == 0 ? "" : ",").append(String.format("\"%06x\"", i));
        StringBuilder sets = new StringBuilder();
        for (int i = 0; i < 30; i++) sets.append(i == 0 ? "" : ",").append("{\"name\":\"s").append(i).append("\",\"items\":[\"a\"]}");
        Files.writeString(file, "{\"showOthers\": false, \"favoriteColors\": [\"FF0000\", \"#00ff00\", 5, " + colors
            + "], \"outfits\": [{\"name\":\"\",\"items\":[\"a\"]}, {\"name\":\"ok\"}, 7, " + sets + "]}");
        ClientConfig c = ClientConfig.load(file);
        assertFalse(c.showOthers, "other options survive bad favourites/sets");
        assertEquals(ClientConfig.MAX_FAVORITE_COLORS, c.favoriteColors.size());
        assertEquals(0, c.favoriteColors.get(0), "upper case and '#' forms are skipped");
        assertEquals(Outfit.MAX_OUTFITS, c.outfits.size());
        assertEquals("s0", c.outfits.get(0).name(), "nameless sets and sets without items are skipped");
    }
}
