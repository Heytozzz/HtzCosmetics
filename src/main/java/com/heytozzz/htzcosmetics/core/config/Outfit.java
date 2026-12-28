package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.net.BackendClient;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * A saved set of cosmetics ("outfit"): a name and the worn entries ({@code "id"} or {@code "id:rrggbb"}), stored
 * only in the player's own config file.
 *
 * @param name  shown name, already cleaned by {@link #cleanName}
 * @param items worn entries, valid and one per cosmetic, at most {@link BackendClient#MAX_EQUIPPED}
 */
public record Outfit(String name, List<String> items) {
    /** Most sets a player can keep. */
    public static final int MAX_OUTFITS = 20;
    /** Longest set name, in characters. */
    public static final int MAX_NAME = 24;

    public Outfit {
        items = cleanItems(items);
    }

    /**
     * A usable set name: trimmed, without control characters or Minecraft's formatting sign, 1 to {@link #MAX_NAME}
     * characters. Letters of any language are fine.
     *
     * @return the cleaned name, or null if nothing usable is left
     */
    public static String cleanName(String raw) {
        if (raw == null) return null;
        StringBuilder sb = new StringBuilder();
        int[] cps = raw.codePoints().toArray();
        for (int i = 0; i < cps.length; i++) {
            int cp = cps[i];
            if (cp == '§') { // a formatting code: the sign and the letter after it
                i++;
                continue;
            }
            int type = Character.getType(cp);
            if (Character.isISOControl(cp) && !Character.isWhitespace(cp) || type == Character.FORMAT
                || type == Character.SURROGATE || type == Character.PRIVATE_USE || type == Character.UNASSIGNED) continue;
            sb.appendCodePoint(Character.isWhitespace(cp) ? ' ' : cp);
        }
        String name = sb.toString().trim().replaceAll(" {2,}", " ");
        if (name.isEmpty()) return null;
        if (name.codePointCount(0, name.length()) > MAX_NAME) {
            name = name.substring(0, name.offsetByCodePoints(0, MAX_NAME)).trim();
        }
        return name;
    }

    /** Valid entries only, each cosmetic once, at most {@link BackendClient#MAX_EQUIPPED}. */
    public static List<String> cleanItems(List<String> items) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        if (items == null) return List.of();
        for (String text : items) {
            EquippedEntry e = EquippedEntry.parse(text);
            if (e == null || !seen.add(e.id())) continue;
            if (out.size() == BackendClient.MAX_EQUIPPED) break;
            out.add(e.format());
        }
        return List.copyOf(out);
    }

    /**
     * What wearing this set means now: entries for cosmetics that still exist (the manifest may have dropped some),
     * one per category (the first wins, as in the wardrobe), never emotes, and colours only where the cosmetic
     * allows them (otherwise its default colour).
     *
     * @param definitions looks a cosmetic up by id (null = no longer published)
     */
    public List<String> resolve(Function<String, CosmeticDefinition> definitions) {
        List<String> out = new ArrayList<>();
        EnumSet<Category> used = EnumSet.noneOf(Category.class);
        for (String text : items) {
            EquippedEntry e = EquippedEntry.parse(text);
            CosmeticDefinition def = e == null ? null : definitions.apply(e.id());
            if (def == null || def.category().isEmote() || !used.add(def.category())) continue;
            Integer color = e.color() != null && def.tint() != null && def.tint().allows(e.color()) ? e.color() : null;
            out.add(new EquippedEntry(e.id(), color).format());
        }
        return out;
    }

    /** How many of this set's cosmetics {@link #resolve} leaves out. */
    public int missing(Function<String, CosmeticDefinition> definitions) {
        return items.size() - resolve(definitions).size();
    }
}
