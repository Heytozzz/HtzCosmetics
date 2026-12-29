package com.heytozzz.htzcosmetics.tools;

import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.ManifestParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The published manifest says what each cosmetic hides, as its cosmetic.json does. */
class HideCapeSiteTest {
    @TempDir
    Path tmp;

    private void cosmetic(String id, String category, String extra) throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("cosmetics").resolve(id));
        Files.writeString(dir.resolve("cosmetic.json"),
            "{\"name\":{\"en_us\":\"X\"},\"category\":\"" + category + "\",\"rarity\":\"RARE\"" + extra + "}");
        Files.writeString(dir.resolve("model.bbmodel"), BbmodelConverterTest.bbmodel(
            BbmodelConverterTest.cube("u1", "-4,12,-4", "4,20,4", ""),
            "{\"name\":\"box\",\"origin\":[0,24,0],\"children\":[\"u1\"]}", ""));
        Files.write(dir.resolve("texture.png"), PngAndJsonTest.imageIoPng(64, 64, BufferedImage.TYPE_INT_ARGB));
    }

    @Test
    void publishesWhatEachCosmeticHides() throws Exception {
        cosmetic("a_cape", "BACK", ",\"hideElytra\":true");
        cosmetic("b_wings", "BACK", ",\"hideElytra\":true,\"hideCape\":false");
        cosmetic("c_back", "BACK", ",\"hideCape\":true");
        cosmetic("d_belt", "WAIST", ",\"hideElytra\":true,\"hideCape\":true");
        cosmetic("e_belt", "WAIST", ",\"hideElytra\":true");
        SigningKey key = SigningKey.generate();
        SiteBuilder.build(new SiteBuilder.Options(tmp.resolve("cosmetics"), tmp.resolve("site"), key,
            List.of(key.publicBase64()), 1_800_000_000L, 30));
        StringBuilder hidden = new StringBuilder();
        for (CosmeticDefinition c : ManifestParser.parseUnverified(
            Files.readAllBytes(tmp.resolve("site/manifest.json"))).cosmetics()) {
            hidden.append(c.id()).append(c.hideElytra() ? " elytra" : "").append(c.hideCape() ? " cape" : "").append('\n');
        }
        assertEquals("a_cape elytra cape\nb_wings elytra\nc_back cape\nd_belt elytra cape\ne_belt elytra\n", hidden.toString());
    }

    @Test
    void publishesTheOptionalListOfSets() throws Exception {
        cosmetic("a_cape", "BACK", "");
        Path file = tmp.resolve("cosmetics").resolve(SiteBuilder.SETS);
        Files.writeString(file, "[{\"id\":\"trip\",\"name\":{\"en_us\":\"Trip\"},\"pieces\":[\"a_cape\",\"typo\"]}]");
        SigningKey key = SigningKey.generate();
        SiteBuilder.Options options = new SiteBuilder.Options(tmp.resolve("cosmetics"), tmp.resolve("site"), key,
            List.of(key.publicBase64()), 1_800_000_000L, 30);
        SiteBuilder.Summary summary = SiteBuilder.build(options);
        assertEquals(1, summary.warnings().stream().filter(w -> w.contains("typo")).count());
        assertEquals(List.of("a_cape", "typo"), ManifestParser.parseUnverified(
            Files.readAllBytes(tmp.resolve("site/manifest.json"))).sets().get(0).pieces());
        Files.writeString(file, "[{\"id\":\"trip\"}]");
        assertThrows(ToolException.class, () -> SiteBuilder.build(options));
    }
}
