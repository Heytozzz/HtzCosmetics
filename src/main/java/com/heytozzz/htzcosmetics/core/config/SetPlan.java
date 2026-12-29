package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticSet;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * What wearing a {@link CosmeticSet} changes, given what is worn now. All its published
 * pieces are worn, also several of one category, instead of anything else worn in their categories. Categories the set
 * does not use stay as they are.
 *
 * @param worn    pieces of the set worn now
 * @param missing pieces that can be put on without touching anything locked
 * @param blocked pieces whose place is taken by a locked cosmetic that is not of the set
 */
public record SetPlan(List<CosmeticDefinition> worn, List<CosmeticDefinition> missing, List<Blocked> blocked) {
    /** {@code piece} would have to replace the locked cosmetic {@code by}. */
    public record Blocked(CosmeticDefinition piece, CosmeticDefinition by) {
    }

    /**
     * @param entries     what is worn now ({@code "id"} or {@code "id:rrggbb"})
     * @param locked      ids of the locked cosmetics
     * @param definitions looks a cosmetic up by id (null = not published)
     */
    public static SetPlan of(CosmeticSet set, List<String> entries, Set<String> locked,
                             Function<String, CosmeticDefinition> definitions) {
        Map<Category, List<CosmeticDefinition>> now = new EnumMap<>(Category.class);
        for (String text : entries) {
            CosmeticDefinition def = definition(text, definitions);
            if (def != null) now.computeIfAbsent(def.category(), c -> new ArrayList<>()).add(def);
        }
        Map<Category, List<CosmeticDefinition>> wanted = new EnumMap<>(Category.class);
        for (String id : set.pieces()) {
            CosmeticDefinition def = definitions.apply(id);
            if (def == null || def.category().isEmote()) continue;
            wanted.computeIfAbsent(def.category(), c -> new ArrayList<>()).add(def);
        }
        List<CosmeticDefinition> worn = new ArrayList<>();
        List<CosmeticDefinition> missing = new ArrayList<>();
        List<Blocked> blocked = new ArrayList<>();
        for (Map.Entry<Category, List<CosmeticDefinition>> e : wanted.entrySet()) {
            List<CosmeticDefinition> there = now.getOrDefault(e.getKey(), List.of());
            CosmeticDefinition by = null;
            for (CosmeticDefinition def : there) {
                if (by == null && locked.contains(def.id()) && !e.getValue().contains(def)) by = def;
            }
            for (CosmeticDefinition piece : e.getValue()) {
                if (there.contains(piece)) worn.add(piece);
                else if (by != null) blocked.add(new Blocked(piece, by));
                else missing.add(piece);
            }
        }
        return new SetPlan(worn, missing, blocked);
    }

    /** How many cosmetics the whole set puts on. */
    public int size() {
        return worn.size() + missing.size() + blocked.size();
    }

    public boolean complete() {
        return missing.isEmpty() && blocked.isEmpty() && !worn.isEmpty();
    }

    /**
     * What is worn once the set is put on; everything that stays keeps its colour.
     *
     * @param replaceLocked also put on the pieces whose place is taken by something locked
     */
    public List<String> apply(List<String> entries, boolean replaceLocked, Function<String, CosmeticDefinition> definitions) {
        List<CosmeticDefinition> add = new ArrayList<>(missing);
        if (replaceLocked) for (Blocked b : blocked) add.add(b.piece());
        Set<Category> taken = new HashSet<>();
        for (CosmeticDefinition def : add) taken.add(def.category());
        List<String> out = new ArrayList<>();
        for (String text : entries) {
            CosmeticDefinition def = definition(text, definitions);
            if (def == null || !taken.contains(def.category()) || worn.contains(def)) out.add(text);
        }
        for (CosmeticDefinition def : add) out.add(def.id());
        return out;
    }

    private static CosmeticDefinition definition(String entry, Function<String, CosmeticDefinition> definitions) {
        EquippedEntry e = EquippedEntry.parse(entry);
        return e == null ? null : definitions.apply(e.id());
    }

    /**
     * The set to suggest after putting on {@code id}: of those it belongs to, the one with the most pieces worn.
     *
     * @return null if it is in no set, or its sets are complete
     */
    public static CosmeticSet suggest(String id, List<CosmeticSet> sets, List<String> entries, Set<String> locked,
                                      Function<String, CosmeticDefinition> definitions) {
        CosmeticSet best = null;
        int bestWorn = 0;
        for (CosmeticSet set : sets) {
            if (!set.pieces().contains(id)) continue;
            SetPlan plan = of(set, entries, locked, definitions);
            if (plan.complete() || plan.size() < 2 || plan.worn().size() <= bestWorn) continue;
            best = set;
            bestWorn = plan.worn().size();
        }
        return best;
    }
}
