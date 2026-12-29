package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.Limits;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A saved page of the emote wheel, stored only in the player's own config file.
 *
 * @param name  shown name, already cleaned by {@link Outfit#cleanName}
 * @param slots the emote id of each of the {@link Limits#EMOTE_SLOTS} slots, "" = empty
 */
public record EmotePage(String name, List<String> slots) {
    /** Most pages a player can keep. */
    public static final int MAX_PAGES = 20;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{0,32}");

    public EmotePage {
        List<String> clean = new ArrayList<>();
        for (int i = 0; i < Limits.EMOTE_SLOTS; i++) {
            String id = i < slots.size() ? slots.get(i) : null;
            // An emote has one slot in a page.
            clean.add(id == null || !ID.matcher(id).matches() || clean.contains(id) ? "" : id);
        }
        slots = List.copyOf(clean);
    }

    /** How many emotes it has. */
    public int size() {
        int n = 0;
        for (String id : slots) if (!id.isEmpty()) n++;
        return n;
    }
}
