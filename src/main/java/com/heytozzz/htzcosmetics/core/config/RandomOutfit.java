package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/** Puts together a random outfit: at most one cosmetic per category, and not every category, so it stays wearable. */
public final class RandomOutfit {
    private RandomOutfit() {
    }

    /**
     * @param available the published cosmetics (emotes are ignored)
     * @param kept      worn entries to keep as they are; nothing else is chosen for their categories
     * @return the entries to wear: {@code kept} first, then the random ones in their default colour. If there is
     *     anything to choose from, at least one is chosen.
     */
    public static List<String> pick(List<CosmeticDefinition> available, List<String> kept, RandomGenerator random) {
        Map<Category, List<CosmeticDefinition>> choices = new EnumMap<>(Category.class);
        for (CosmeticDefinition def : available) {
            if (!def.category().isEmote()) choices.computeIfAbsent(def.category(), c -> new ArrayList<>()).add(def);
        }
        for (String text : kept) {
            EquippedEntry e = EquippedEntry.parse(text);
            for (CosmeticDefinition def : available) {
                if (e != null && def.id().equals(e.id())) choices.remove(def.category());
            }
        }
        List<String> out = new ArrayList<>(kept);
        for (var entry : choices.entrySet()) {
            if (random.nextDouble() < chance(entry.getKey())) out.add(any(entry.getValue(), random).id());
        }
        if (out.size() == kept.size() && !choices.isEmpty()) {
            out.add(any(any(new ArrayList<>(choices.values()), random), random).id());
        }
        return out;
    }

    private static double chance(Category category) {
        return switch (category) {
            case HEAD -> 0.85;
            case AURA -> 0.2;
            default -> 0.5;
        };
    }

    private static <T> T any(List<T> list, RandomGenerator random) {
        return list.get(random.nextInt(list.size()));
    }
}
