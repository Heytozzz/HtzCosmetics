package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.Rarity;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomOutfitTest {
    private static CosmeticDefinition def(String id, Category category) {
        return new CosmeticDefinition(id, Map.of("en_us", id), category, Rarity.COMMON, category.defaultAnchor(), 1,
            null, null, null, null, null, false, false, null);
    }

    private static final List<CosmeticDefinition> ALL = List.of(def("hat", Category.HEAD), def("crown", Category.HEAD),
        def("wings", Category.BACK), def("cape", Category.BACK), def("jeans", Category.PANTS), def("dance", Category.EMOTE));

    @Test
    void onePerCategoryAndNoEmotes() {
        Set<String> chosen = new HashSet<>();
        for (int seed = 0; seed < 300; seed++) {
            List<String> outfit = RandomOutfit.pick(ALL, List.of(), new Random(seed));
            assertFalse(outfit.isEmpty());
            assertFalse(outfit.containsAll(List.of("hat", "crown")));
            assertFalse(outfit.containsAll(List.of("wings", "cape")));
            chosen.addAll(outfit);
        }
        assertEquals(Set.of("hat", "crown", "wings", "cape", "jeans"), chosen);
    }

    @Test
    void keepsWhatIsLocked() {
        for (int seed = 0; seed < 300; seed++) {
            List<String> outfit = RandomOutfit.pick(ALL, List.of("crown:ff0000"), new Random(seed));
            assertEquals("crown:ff0000", outfit.get(0));
            assertFalse(outfit.contains("hat"));
            assertTrue(outfit.size() > 1, "something changes");
        }
    }

    @Test
    void nothingToChooseFrom() {
        assertEquals(List.of(), RandomOutfit.pick(List.of(), List.of(), new Random(1)));
        assertEquals(List.of("hat"), RandomOutfit.pick(List.of(def("hat", Category.HEAD)), List.of("hat"), new Random(1)));
    }
}
