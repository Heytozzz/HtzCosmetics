package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.core.config.ClientConfig;
import com.heytozzz.htzcosmetics.core.config.EmotePage;
import com.heytozzz.htzcosmetics.core.config.HideChoice;
import com.heytozzz.htzcosmetics.core.config.Outfit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's favourite colours and cosmetics, saved sets ("outfits") and saved pages of emotes. They live only in {@code config/htzcosmetics.json}
 * on this computer; nothing here is sent anywhere. Client thread only.
 */
public final class Presets {
    private Presets() {
    }

    public static List<Integer> favoriteColors() {
        return List.copyOf(ClientState.config().favoriteColors);
    }

    public static boolean isFavorite(int rgb) {
        return ClientState.config().favoriteColors.contains(rgb & 0xFFFFFF);
    }

    /** @return false if it already was a favourite or the list is full */
    public static boolean addFavorite(int rgb) {
        List<Integer> list = ClientState.config().favoriteColors;
        int color = rgb & 0xFFFFFF;
        if (list.contains(color) || list.size() >= ClientConfig.MAX_FAVORITE_COLORS) return false;
        List<Integer> next = new ArrayList<>(list);
        next.add(color);
        ClientState.config().favoriteColors = next;
        ClientState.saveConfig();
        return true;
    }

    public static void removeFavorite(int rgb) {
        List<Integer> next = new ArrayList<>(ClientState.config().favoriteColors);
        if (next.remove(Integer.valueOf(rgb & 0xFFFFFF))) {
            ClientState.config().favoriteColors = next;
            ClientState.saveConfig();
        }
    }

    /** What you chose to hide while using this cosmetic. */
    public static HideChoice hideChoice(String id) {
        return ClientState.config().hideChoices.getOrDefault(id, HideChoice.NONE);
    }

    /** @return false if there are already too many choices */
    public static boolean setHideChoice(String id, HideChoice choice) {
        Map<String, HideChoice> next = new LinkedHashMap<>(ClientState.config().hideChoices);
        if (choice.isEmpty()) next.remove(id);
        else if (next.size() < HideChoice.MAX || next.containsKey(id)) next.put(id, choice);
        else return false;
        ClientState.config().hideChoices = next; // the render thread may be reading the old one
        ClientState.saveConfig();
        return true;
    }

    public static boolean isFavoriteCosmetic(String id) {
        return ClientState.config().favoriteCosmetics.contains(id);
    }

    /** Adds or removes a cosmetic's star. @return false if the list is full */
    public static boolean toggleFavoriteCosmetic(String id) {
        List<String> next = new ArrayList<>(ClientState.config().favoriteCosmetics);
        if (!next.remove(id)) {
            if (next.size() >= ClientConfig.MAX_FAVORITE_COSMETICS) return false;
            next.add(id);
        }
        ClientState.config().favoriteCosmetics = next;
        ClientState.saveConfig();
        return true;
    }

    /** A worn cosmetic that random outfits, sets and other cosmetics of its type leave alone. */
    public static boolean isLocked(String id) {
        return ClientState.config().lockedCosmetics.contains(id);
    }

    public static java.util.Set<String> locked() {
        return new java.util.HashSet<>(ClientState.config().lockedCosmetics);
    }

    public static void setLocked(String id, boolean locked) {
        List<String> next = new ArrayList<>(ClientState.config().lockedCosmetics);
        next.remove(id);
        if (locked) next.add(id);
        ClientState.config().lockedCosmetics = next;
        ClientState.saveConfig();
    }

    public static List<Outfit> outfits() {
        return List.copyOf(ClientState.config().outfits);
    }

    /**
     * What you wear now, as a set would keep it: only cosmetics that can be worn (no emotes).
     * Before the cosmetics list has loaded nothing can be checked, so the entries are kept as they are.
     */
    private static List<String> wornNow() {
        List<String> worn = EquippedCosmetics.entries(ClientState.self());
        List<String> clean = new Outfit("-", worn).resolve(CosmeticLibrary.get()::definition);
        return clean.isEmpty() ? worn : clean;
    }

    /**
     * Saves what you wear now (with colours) as a new set.
     *
     * @return false if the name is not usable, nothing is worn, or the list is full
     */
    public static boolean saveOutfit(String name) {
        String clean = Outfit.cleanName(name);
        List<String> worn = wornNow();
        List<Outfit> list = ClientState.config().outfits;
        if (clean == null || worn.isEmpty() || list.size() >= Outfit.MAX_OUTFITS) return false;
        List<Outfit> next = new ArrayList<>(list);
        next.add(new Outfit(clean, worn));
        ClientState.config().outfits = next;
        ClientState.saveConfig();
        return true;
    }

    /** Replaces set {@code index}'s cosmetics with what you wear now (keeps its name). */
    public static boolean updateOutfit(int index) {
        List<String> worn = wornNow();
        List<Outfit> next = new ArrayList<>(ClientState.config().outfits);
        if (index < 0 || index >= next.size() || worn.isEmpty()) return false;
        next.set(index, new Outfit(next.get(index).name(), worn));
        ClientState.config().outfits = next;
        ClientState.saveConfig();
        return true;
    }

    public static boolean renameOutfit(int index, String name) {
        String clean = Outfit.cleanName(name);
        List<Outfit> next = new ArrayList<>(ClientState.config().outfits);
        if (clean == null || index < 0 || index >= next.size()) return false;
        next.set(index, new Outfit(clean, next.get(index).items()));
        ClientState.config().outfits = next;
        ClientState.saveConfig();
        return true;
    }

    public static void deleteOutfit(int index) {
        List<Outfit> next = new ArrayList<>(ClientState.config().outfits);
        if (index < 0 || index >= next.size()) return;
        next.remove(index);
        ClientState.config().outfits = next;
        ClientState.saveConfig();
    }

    // ------------------------------------------------------------------ pages of the emote wheel

    public static List<EmotePage> emotePages() {
        return List.copyOf(ClientState.config().emotePages);
    }

    /** Saves emotes as a new page. @return false if the name is not usable, there are none, or the list is full */
    public static boolean saveEmotePage(String name, List<String> slots) {
        String clean = Outfit.cleanName(name);
        List<EmotePage> next = new ArrayList<>(ClientState.config().emotePages);
        if (clean == null || next.size() >= EmotePage.MAX_PAGES) return false;
        EmotePage page = new EmotePage(clean, slots);
        if (page.size() == 0) return false;
        next.add(page);
        return setEmotePages(next);
    }

    /** Changes the emotes of a saved page (keeps its name). */
    public static boolean updateEmotePage(int index, List<String> slots) {
        List<EmotePage> next = new ArrayList<>(ClientState.config().emotePages);
        if (index < 0 || index >= next.size()) return false;
        EmotePage page = new EmotePage(next.get(index).name(), slots);
        if (page.size() == 0) return false;
        next.set(index, page);
        return setEmotePages(next);
    }

    public static boolean renameEmotePage(int index, String name) {
        String clean = Outfit.cleanName(name);
        List<EmotePage> next = new ArrayList<>(ClientState.config().emotePages);
        if (clean == null || index < 0 || index >= next.size()) return false;
        next.set(index, new EmotePage(clean, next.get(index).slots()));
        return setEmotePages(next);
    }

    public static void deleteEmotePage(int index) {
        List<EmotePage> next = new ArrayList<>(ClientState.config().emotePages);
        if (index < 0 || index >= next.size()) return;
        next.remove(index);
        setEmotePages(next);
    }

    private static boolean setEmotePages(List<EmotePage> pages) {
        ClientState.config().emotePages = pages;
        ClientState.saveConfig();
        return true;
    }

    /** True if you wear exactly this set now (same cosmetics, same colours, any order). */
    public static boolean isWorn(Outfit outfit) {
        List<String> worn = EquippedCosmetics.entries(ClientState.self());
        List<String> wanted = outfit.resolve(CosmeticLibrary.get()::definition);
        return !wanted.isEmpty() && worn.size() == wanted.size() && worn.containsAll(wanted);
    }
}
