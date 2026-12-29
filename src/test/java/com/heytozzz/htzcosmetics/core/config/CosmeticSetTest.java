package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticSet;
import com.heytozzz.htzcosmetics.core.manifest.Manifest;
import com.heytozzz.htzcosmetics.core.manifest.ManifestParser;
import com.heytozzz.htzcosmetics.core.manifest.Rarity;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sets of cosmetics: reading them, and what putting one on changes. */
class CosmeticSetTest {
    private static final Map<String, CosmeticDefinition> ALL = new HashMap<>();

    static {
        def("halo", Category.HEAD);
        def("sun_halo", Category.HEAD);
        def("top_hat", Category.HEAD);
        def("wings", Category.BACK);
        def("robe", Category.COAT);
        def("jeans", Category.PANTS);
    }

    private static final CosmeticSet ANGEL = set("angel", "halo", "sun_halo", "wings", "robe", "not_published");

    private static void def(String id, Category category) {
        ALL.put(id, new CosmeticDefinition(id, Map.of("en_us", id), category, Rarity.COMMON, category.defaultAnchor(), 1,
            null, null, null, null, null, false, false, null));
    }

    private static CosmeticSet set(String id, String... pieces) {
        return new CosmeticSet(id, Map.of("en_us", id), List.of(pieces));
    }

    private static SetPlan plan(List<String> worn, String... locked) {
        return SetPlan.of(ANGEL, worn, Set.of(locked), ALL::get);
    }

    private static Set<String> wear(List<String> worn, boolean replaceLocked, String... locked) {
        List<String> out = plan(worn, locked).apply(worn, replaceLocked, ALL::get);
        assertEquals(out.size(), Set.copyOf(out).size(), "nothing twice");
        return Set.copyOf(out);
    }

    @Test
    void severalOfOneTypeWorkToo() {
        // A piece that is on already leaves what is worn beside it alone.
        assertEquals(Set.of("top_hat", "halo", "wings", "robe"), wear(List.of("top_hat", "halo"), false));
        assertEquals(Set.of("top_hat", "jeans", "wings", "robe"), wear(List.of("top_hat", "jeans"), false, "top_hat"));
        assertEquals(1, plan(List.of("jeans", "top_hat"), "top_hat").blocked().size());
        assertEquals(List.of("halo"), plan(List.of("top_hat", "halo"), "top_hat").worn().stream().map(CosmeticDefinition::id).toList());
    }

    @Test
    void putsOnTheRestAndKeepsOtherCategories() {
        assertEquals(Set.of("wings:ff0000", "jeans", "halo", "robe"), wear(List.of("wings:ff0000", "top_hat", "jeans"), false));
        assertEquals(Set.of("sun_halo", "wings", "robe"), wear(List.of("sun_halo"), false), "either halo is fine");
        assertTrue(plan(List.of("halo", "wings", "robe")).complete());
        assertFalse(plan(List.of()).complete());
        assertEquals(3, plan(List.of()).size(), "one per category, only what is published");
    }

    @Test
    void lockedPiecesStayUnlessAskedOtherwise() {
        List<String> worn = List.of("top_hat:00ff00", "robe");
        SetPlan plan = plan(worn, "top_hat");
        assertEquals(1, plan.blocked().size());
        assertEquals("halo", plan.blocked().get(0).piece().id());
        assertEquals("top_hat", plan.blocked().get(0).by().id());
        assertEquals(Set.of("top_hat:00ff00", "robe", "wings"), wear(worn, false, "top_hat"));
        assertEquals(Set.of("halo", "robe", "wings"), wear(worn, true, "top_hat"));
        assertFalse(plan(List.of("top_hat", "robe", "wings"), "top_hat").complete());
        assertTrue(plan(List.of("halo", "wings", "robe"), "halo").complete(), "a locked piece of the set is not in the way");
    }

    @Test
    void suggestsTheSetWithMostPieces() {
        CosmeticSet casual = set("casual", "robe", "jeans");
        List<CosmeticSet> sets = List.of(ANGEL, casual);
        assertEquals(casual, SetPlan.suggest("robe", List.of(ANGEL, set("x", "robe"), casual), List.of("robe", "top_hat"), Set.of(), id -> "wings".equals(id) || id.contains("halo") ? null : ALL.get(id)));
        assertEquals(ANGEL, SetPlan.suggest("robe", sets, List.of("robe", "wings"), Set.of(), ALL::get));
        assertNull(SetPlan.suggest("top_hat", sets, List.of("top_hat"), Set.of(), ALL::get));
        assertNull(SetPlan.suggest("jeans", sets, List.of("robe", "jeans"), Set.of(), ALL::get), "already complete");
    }

    @Test
    void theModsOwnListIsValid() throws Exception {
        byte[] json = Files.readAllBytes(Path.of(System.getProperty("htz.mainSrc", "src/main/java"))
            .resolve("../resources/assets/htzcosmetics/sets.json"));
        List<CosmeticSet> sets = CosmeticSet.parseFile(json);
        int written = new String(json, StandardCharsets.UTF_8).split("\"pieces\"", -1).length - 1;
        assertEquals(written, sets.size(), "none is skipped");
        for (CosmeticSet set : sets) {
            assertTrue(set.pieces().size() > 1, set.id());
            assertTrue(set.names().containsKey("es_es") && set.names().containsKey("es_mx"), set.id());
        }
    }

    @Test
    void theManifestAddsChangesAndRemovesSets() throws Exception {
        Manifest m = manifest(",\"sets\":[{\"id\":\"b\",\"name\":{\"en_us\":\"B2\"},\"pieces\":[\"x\",\"y\"]},"
            + "{\"id\":\"BAD\",\"name\":{\"en_us\":\"B\"},\"pieces\":[]},null,7,"
            + "{\"id\":\"a\",\"name\":{\"en_us\":\"A\"},\"pieces\":[]},{\"id\":\"c\",\"name\":{\"en_us\":\"C\"},\"pieces\":[\"z\"]}]");
        List<String> merged = CosmeticSet.merge(List.of(set("a", "p"), set("b", "q"), set("d", "r")), m.sets())
            .stream().map(s -> s.id() + s.pieces()).toList();
        assertEquals(List.of("b[x, y]", "d[r]", "c[z]"), merged);
        assertEquals(List.of(), manifest("").sets());
        assertEquals(List.of(), manifest(",\"sets\":\"nonsense\"").sets(), "never a reason to reject the cosmetics");
    }

    private static Manifest manifest(String extra) throws Exception {
        return ManifestParser.parseUnverified(("{\"format\":1,\"manifestVersion\":1,\"expiresAt\":32000000000,\"cosmetics\":[]"
            + extra + "}").getBytes(StandardCharsets.UTF_8));
    }
}
