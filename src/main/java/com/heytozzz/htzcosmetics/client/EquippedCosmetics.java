package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.net.BackendClient;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;
import com.heytozzz.htzcosmetics.core.net.WornColors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which cosmetics each player wears, and in which colour. Read every frame, so lookups are cheap and all lists are
 * immutable.
 *
 * <p>Entries are texts like {@code "id"} or {@code "id:rrggbb"} ({@link EquippedEntry}); a colour is only a request:
 * the renderer shows it only if the cosmetic allows it.
 */
public final class EquippedCosmetics {
    /** One player's selection: ids in order, chosen colours by id, and the entries as saved/sent. */
    private record Worn(List<String> ids, Map<String, WornColors> colors, List<String> entries) {
        static Worn of(List<EquippedEntry> list) {
            List<String> ids = new ArrayList<>();
            Map<String, WornColors> colors = new HashMap<>();
            List<String> entries = new ArrayList<>();
            for (EquippedEntry e : list) {
                if (ids.contains(e.id()) || ids.size() >= BackendClient.MAX_EQUIPPED) continue;
                ids.add(e.id());
                if (!e.colors().equals(WornColors.NONE)) colors.put(e.id(), e.colors());
                entries.add(e.format());
            }
            return new Worn(List.copyOf(ids), Map.copyOf(colors), List.copyOf(entries));
        }

        List<EquippedEntry> list() {
            List<EquippedEntry> out = new ArrayList<>();
            for (String id : ids) out.add(new EquippedEntry(id, colors.getOrDefault(id, WornColors.NONE)));
            return out;
        }
    }

    private static final Map<UUID, Worn> BY_PLAYER = new ConcurrentHashMap<>();

    private EquippedCosmetics() {
    }

    /** Cosmetic ids the player wears (without colours). */
    public static List<String> get(UUID player) {
        Worn w = BY_PLAYER.get(player);
        return w == null ? List.of() : w.ids();
    }

    /** The colours the player chose for a cosmetic. */
    public static WornColors colors(UUID player, String id) {
        Worn w = BY_PLAYER.get(player);
        return w == null ? WornColors.NONE : w.colors().getOrDefault(id, WornColors.NONE);
    }

    /** The selection as saved and sent: "id" or "id:rrggbb". */
    public static List<String> entries(UUID player) {
        Worn w = BY_PLAYER.get(player);
        return w == null ? List.of() : w.entries();
    }

    /** Replaces a player's whole list (from the backend or the saved config); invalid entries are dropped. */
    public static void set(UUID player, List<String> entries) {
        List<EquippedEntry> parsed = new ArrayList<>();
        for (String text : entries) {
            EquippedEntry e = EquippedEntry.parse(text);
            if (e != null) parsed.add(e);
        }
        if (parsed.isEmpty()) BY_PLAYER.remove(player);
        else BY_PLAYER.put(player, Worn.of(parsed));
    }

    /**
     * {@code entries} after putting on {@code def} in its default colour.
     *
     * @param keep which cosmetics of the same category stay on beside it
     */
    public static List<String> with(List<String> entries, CosmeticDefinition def, java.util.function.Predicate<String> keep) {
        List<String> next = new ArrayList<>();
        for (String text : entries) {
            EquippedEntry e = EquippedEntry.parse(text);
            CosmeticDefinition other = e == null ? null : CosmeticLibrary.get().definition(e.id());
            if (other != null && (other.id().equals(def.id()) || other.category() == def.category() && !keep.test(e.id()))) continue;
            next.add(text);
        }
        next.add(def.id());
        return next;
    }

    /**
     * Changes a colour of a worn cosmetic (null = back to its default).
     *
     * @param part 0 = the main colour, 1 and up = the secondary ones
     * @return false if it is not worn
     */
    public static boolean setColor(UUID player, String id, int part, Integer color) {
        boolean[] changed = {false};
        BY_PLAYER.computeIfPresent(player, (k, old) -> {
            if (!old.ids().contains(id)) return old;
            List<EquippedEntry> next = new ArrayList<>();
            for (EquippedEntry e : old.list()) next.add(e.id().equals(id) ? new EquippedEntry(id, e.colors().with(part, color)) : e);
            changed[0] = true;
            return Worn.of(next);
        });
        return changed[0];
    }

    /** @return true if the cosmetic was being worn */
    public static boolean unequip(UUID player, String id) {
        boolean[] removed = {false};
        BY_PLAYER.computeIfPresent(player, (k, old) -> {
            List<EquippedEntry> next = old.list();
            removed[0] = next.removeIf(e -> e.id().equals(id));
            return next.isEmpty() ? null : Worn.of(next);
        });
        return removed[0];
    }

    public static void clear(UUID player) {
        BY_PLAYER.remove(player);
    }

    /** Forgets everyone except {@code keep} (e.g. when leaving a server). */
    public static void clearAllExcept(UUID keep) {
        BY_PLAYER.keySet().removeIf(u -> !u.equals(keep));
    }
}
