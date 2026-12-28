package com.heytozzz.htzcosmetics.core.manifest;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What a cosmetic hides: the elytra and the player's own cape, separately. */
class HideCapeTest {
    private static String cosmetic(String id, String category, String extra) {
        String asset = "{\"sha256\":\"" + "a".repeat(64) + "\",\"size\":100}";
        return "{\"id\":\"" + id + "\",\"name\":{\"en_us\":\"X\"},\"category\":\"" + category + "\",\"rarity\":\"RARE\","
            + "\"anchor\":\"BODY\",\"minFormat\":2,\"model\":" + asset + ",\"texture\":" + asset + extra + "}";
    }

    @Test
    void capeAndElytraAreHiddenSeparately() throws Exception {
        String elytra = ",\"hideElytra\":true";
        String manifest = "{\"format\":1,\"manifestVersion\":1,\"expiresAt\":32000000000,\"cosmetics\":[" + String.join(",",
            cosmetic("plain", "BACK", ""),
            cosmetic("old_cape", "BACK", elytra), // published before "hideCape" existed
            cosmetic("old_belt", "WAIST", elytra),
            cosmetic("wings", "BACK", elytra + ",\"hideCape\":false"),
            cosmetic("scarf", "NECKLACE", ",\"hideCape\":true")) + "]}";
        StringBuilder hidden = new StringBuilder();
        for (CosmeticDefinition c : ManifestParser.parseUnverified(manifest.getBytes(StandardCharsets.UTF_8)).cosmetics()) {
            hidden.append(c.id()).append(c.hideElytra() ? " elytra" : "").append(c.hideCape() ? " cape" : "").append('\n');
        }
        assertEquals("plain\nold_cape elytra cape\nold_belt elytra\nwings elytra\nscarf cape\n", hidden.toString());
    }
}
