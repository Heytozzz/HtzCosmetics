package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Player options, stored in {@code config/htzcosmetics.json}. A damaged or hand-edited file never breaks the game:
 * unknown keys are ignored and anything invalid falls back to the default.
 */
public final class ClientConfig {
    private static final int MAX_FILE_BYTES = 256 * 1024;
    /** Most favourite colours a player can keep. */
    public static final int MAX_FAVORITE_COLORS = 16;
    /** Most cosmetics a player can mark with a star. */
    public static final int MAX_FAVORITE_COSMETICS = 200;
    /** Number of card sizes. */
    public static final int CARD_SIZES = 3;
    private static final java.util.regex.Pattern COSMETIC_ID = java.util.regex.Pattern.compile("[a-z0-9_]{1,64}");
    private static final java.util.regex.Pattern HEX_COLOR = java.util.regex.Pattern.compile("[0-9a-f]{6}");
    /** A wheel slot: an emote id, or empty. */
    private static final java.util.regex.Pattern EMOTE_ID = java.util.regex.Pattern.compile("[a-z0-9_]{0,32}");

    /** See other players' cosmetics. */
    public boolean showOthers = true;
    /** See your own cosmetics (third person, inventory, menus). */
    public boolean showOwn = true;
    /** Draw your own cosmetics in first person too (only matters with first-person body mods). */
    public boolean showOwnFirstPerson = false;
    /** Tell nearby players right away when you change cosmetics. */
    public boolean sendChangeSignal = true;
    /** React right away when nearby players change cosmetics. */
    public boolean receiveChangeSignal = true;
    /** Last known own selection, used until the backend answers (or when offline). */
    public List<String> equipped = new ArrayList<>();
    /** Emote id in each slot of the emote wheel ("" = empty), page after page: {@link Limits#EMOTE_WHEEL} long. */
    public List<String> emoteWheel = emptyWheel();
    /** Switch to third person while you play an emote (back to first person when it ends). */
    public boolean emoteThirdPerson = true;
    /** See other players' emotes. */
    public boolean showEmotes = true;
    /** Draw the objects of emotes (a guitar, a cape...); off: only the player moves. */
    public boolean showEmoteProps = true;
    /** Favourite colours (0xRRGGBB, no duplicates, at most {@link #MAX_FAVORITE_COLORS}), offered for tintable cosmetics. */
    public List<Integer> favoriteColors = new ArrayList<>();
    /** Ids of the cosmetics marked with a star (no duplicates, at most {@link #MAX_FAVORITE_COSMETICS}). */
    public List<String> favoriteCosmetics = new ArrayList<>();
    /** What you chose to hide while using a cosmetic, by its id; one that is not here hides what was published. */
    public Map<String, HideChoice> hideChoices = new java.util.LinkedHashMap<>();
    /** Worn cosmetics that random outfits, sets and other cosmetics of their type leave alone (ids, no duplicates). */
    public List<String> lockedCosmetics = new ArrayList<>();
    /** Offer the rest of a set when you put on one of its cosmetics. */
    public boolean suggestSets = true;
    /** Size of the wardrobe's cards: 0 small, 1 medium, 2 large. */
    public int cardSize = 1;
    /** Saved sets of cosmetics, at most {@link Outfit#MAX_OUTFITS}. */
    public List<Outfit> outfits = new ArrayList<>();
    /** Saved pages of the emote wheel, at most {@link EmotePage#MAX_PAGES}. */
    public List<EmotePage> emotePages = new ArrayList<>();
    /** Pieces of your own armour you hide ({@link ArmorPieces} mask; synced: other players with the mod see it too). */
    public int hiddenArmor = 0;
    /** Always show other players' armour, even when they chose to hide it (e.g. for PvP). */
    public boolean alwaysShowArmor = false;

    private static List<String> emptyWheel() {
        List<String> slots = new ArrayList<>();
        for (int i = 0; i < Limits.EMOTE_WHEEL; i++) slots.add("");
        return slots;
    }

    public static ClientConfig load(Path file) {
        ClientConfig config = new ClientConfig();
        if (!Files.isRegularFile(file)) return config;
        try (InputStream in = Files.newInputStream(file)) {
            return parse(in.readNBytes(MAX_FILE_BYTES + 1));
        } catch (IOException e) {
            return config;
        }
    }

    /** Reads the text of the options file; a broken one gives the defaults. */
    static ClientConfig parse(byte[] data) {
        ClientConfig config = new ClientConfig();
        if (data.length > MAX_FILE_BYTES) return config;
        try {
            var root = Json.asObject(StrictJsonParser.parse(data, MAX_FILE_BYTES), "config");
            config.showOthers = Json.boolOr(root, "showOthers", config.showOthers);
            config.showOwn = Json.boolOr(root, "showOwn", config.showOwn);
            config.showOwnFirstPerson = Json.boolOr(root, "showOwnFirstPerson", config.showOwnFirstPerson);
            config.sendChangeSignal = Json.boolOr(root, "sendChangeSignal", config.sendChangeSignal);
            config.receiveChangeSignal = Json.boolOr(root, "receiveChangeSignal", config.receiveChangeSignal);
            config.emoteThirdPerson = Json.boolOr(root, "emoteThirdPerson", config.emoteThirdPerson);
            config.showEmotes = Json.boolOr(root, "showEmotes", config.showEmotes);
            config.suggestSets = Json.boolOr(root, "suggestSets", config.suggestSets);
            config.showEmoteProps = Json.boolOr(root, "showEmoteProps", config.showEmoteProps);
            if (root.get("hiddenArmor") instanceof Double d && d == Math.rint(d) && ArmorPieces.valid(d.longValue())) {
                config.hiddenArmor = d.intValue();
            } else if (Boolean.TRUE.equals(root.get("hideArmor"))) {
                config.hiddenArmor = ArmorPieces.ALL; // early test builds stored a single switch
            }
            config.alwaysShowArmor = Json.boolOr(root, "alwaysShowArmor", config.alwaysShowArmor);
            // Favourites and sets are read leniently: a bad entry is skipped, extra entries are ignored.
            if (root.get("favoriteColors") instanceof List<?> favorites) {
                for (Object v : favorites) {
                    if (config.favoriteColors.size() == MAX_FAVORITE_COLORS) break;
                    if (v instanceof String hex && HEX_COLOR.matcher(hex).matches()) {
                        Integer rgb = Integer.parseInt(hex, 16);
                        if (!config.favoriteColors.contains(rgb)) config.favoriteColors.add(rgb);
                    }
                }
            }
            readIds(root.get("favoriteCosmetics"), config.favoriteCosmetics);
            readIds(root.get("lockedCosmetics"), config.lockedCosmetics);
            if (root.get("hideChoices") instanceof Map<?, ?> choices) {
                for (Map.Entry<?, ?> e : choices.entrySet()) {
                    if (config.hideChoices.size() == HideChoice.MAX) break;
                    if (!(e.getKey() instanceof String id) || !COSMETIC_ID.matcher(id).matches()) continue;
                    if (!(e.getValue() instanceof Map<?, ?> v)) continue;
                    HideChoice choice = new HideChoice(v.get("cape") instanceof Boolean b ? b : null,
                        v.get("elytra") instanceof Boolean b ? b : null);
                    if (!choice.isEmpty()) config.hideChoices.put(id, choice);
                }
            }
            if (root.get("cardSize") instanceof Double d && d == Math.rint(d) && d >= 0 && d < CARD_SIZES) {
                config.cardSize = d.intValue();
            }
            if (root.get("outfits") instanceof List<?> outfits) {
                for (Object v : outfits) {
                    if (config.outfits.size() == Outfit.MAX_OUTFITS) break;
                    if (!(v instanceof Map<?, ?>)) continue;
                    var obj = Json.asObject(v, "outfit");
                    String name = Json.has(obj, "name") && obj.get("name") instanceof String n ? Outfit.cleanName(n) : null;
                    if (name == null || !Json.has(obj, "items") || !(obj.get("items") instanceof List<?> raw)) continue;
                    List<String> items = new ArrayList<>();
                    for (Object item : raw) if (item instanceof String text) items.add(text);
                    config.outfits.add(new Outfit(name, items));
                }
            }
            if (root.get("emotePages") instanceof List<?> pages) {
                for (Object v : pages) {
                    if (config.emotePages.size() == EmotePage.MAX_PAGES) break;
                    if (!(v instanceof Map<?, ?> obj) || !(obj.get("slots") instanceof List<?> raw)) continue;
                    String name = obj.get("name") instanceof String n ? Outfit.cleanName(n) : null;
                    if (name == null) continue;
                    List<String> slots = new ArrayList<>();
                    for (Object id : raw) slots.add(id instanceof String text ? text : "");
                    config.emotePages.add(new EmotePage(name, slots));
                }
            }
            readWheel(root, "emoteWheel", config.emoteWheel, 0, Limits.EMOTE_SLOTS);
            readWheel(root, "emoteWheelMore", config.emoteWheel, Limits.EMOTE_SLOTS, Limits.EMOTE_WHEEL);
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String key : List.of("equipped", "equippedMore")) {
                if (!Json.has(root, key)) continue;
                for (Object v : Json.array(root, key, com.heytozzz.htzcosmetics.core.net.BackendClient.MAX_EQUIPPED)) {
                    var entry = v instanceof String text ? com.heytozzz.htzcosmetics.core.net.EquippedEntry.parse(text) : null;
                    if (entry != null && seen.add(entry.id())) config.equipped.add(entry.format());
                }
            }
        } catch (ValidationException | RuntimeException e) {
            return new ClientConfig(); // broken file: defaults
        }
        return config;
    }

    private static void readIds(Object list, List<String> out) {
        if (!(list instanceof List<?> ids)) return;
        for (Object v : ids) {
            if (out.size() == MAX_FAVORITE_COSMETICS) break;
            if (v instanceof String id && COSMETIC_ID.matcher(id).matches() && !out.contains(id)) out.add(id);
        }
    }

    private static void writeIds(StringBuilder sb, String key, List<String> ids) {
        sb.append("  \"").append(key).append("\": [");
        int written = 0;
        for (String id : ids) {
            if (id == null || !COSMETIC_ID.matcher(id).matches() || written == MAX_FAVORITE_COSMETICS) continue;
            sb.append(written++ == 0 ? "" : ", ").append('"').append(id).append('"');
        }
        sb.append("],\n");
    }

    private static void readWheel(Map<String, Object> root, String key, List<String> wheel, int from, int to)
        throws ValidationException {
        if (!Json.has(root, key)) return;
        List<Object> slots = Json.array(root, key, to - from);
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i) instanceof String id && EMOTE_ID.matcher(id).matches()) wheel.set(from + i, id);
        }
    }

    private void writeWheel(StringBuilder sb, String key, int from, int to) {
        sb.append("  \"").append(key).append("\": [");
        for (int i = from; i < to; i++) {
            String id = i < emoteWheel.size() && emoteWheel.get(i) != null ? emoteWheel.get(i) : "";
            if (!EMOTE_ID.matcher(id).matches()) id = ""; // [a-z0-9_] only: no escaping needed
            sb.append(i == from ? "" : ", ").append('"').append(id).append('"');
        }
        sb.append("],\n");
    }

    /** A JSON string in plain ASCII: quotes, backslashes, control and non-ASCII characters are escaped. */
    static String quote(String text) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < 0x20 || c > 0x7E) sb.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    /** The text of the options file: also a snapshot that can be written later, on another thread. */
    public byte[] toBytes() {
        StringBuilder sb = new StringBuilder("{\n");
        sb.append("  \"showOthers\": ").append(showOthers).append(",\n");
        sb.append("  \"showOwn\": ").append(showOwn).append(",\n");
        sb.append("  \"showOwnFirstPerson\": ").append(showOwnFirstPerson).append(",\n");
        sb.append("  \"sendChangeSignal\": ").append(sendChangeSignal).append(",\n");
        sb.append("  \"emoteThirdPerson\": ").append(emoteThirdPerson).append(",\n");
        sb.append("  \"showEmotes\": ").append(showEmotes).append(",\n");
        sb.append("  \"suggestSets\": ").append(suggestSets).append(",\n");
        sb.append("  \"showEmoteProps\": ").append(showEmoteProps).append(",\n");
        // The first page apart: a build from before the pages rejects the whole file if "emoteWheel" is longer.
        writeWheel(sb, "emoteWheel", 0, Limits.EMOTE_SLOTS);
        writeWheel(sb, "emoteWheelMore", Limits.EMOTE_SLOTS, Limits.EMOTE_WHEEL);
        sb.append("  \"receiveChangeSignal\": ").append(receiveChangeSignal).append(",\n");
        sb.append("  \"hiddenArmor\": ").append(ArmorPieces.valid(hiddenArmor) ? hiddenArmor : 0).append(",\n");
        sb.append("  \"alwaysShowArmor\": ").append(alwaysShowArmor).append(",\n");
        sb.append("  \"favoriteColors\": [");
        List<Integer> colors = new ArrayList<>();
        for (Integer rgb : favoriteColors) {
            if (rgb != null && !colors.contains(rgb & 0xFFFFFF) && colors.size() < MAX_FAVORITE_COLORS) colors.add(rgb & 0xFFFFFF);
        }
        for (int i = 0; i < colors.size(); i++) {
            sb.append(i == 0 ? "" : ", ").append('"').append(String.format(java.util.Locale.ROOT, "%06x", colors.get(i))).append('"');
        }
        sb.append("],\n");
        writeIds(sb, "favoriteCosmetics", favoriteCosmetics);
        writeIds(sb, "lockedCosmetics", lockedCosmetics);
        sb.append("  \"hideChoices\": {");
        int choices = 0;
        for (Map.Entry<String, HideChoice> e : hideChoices.entrySet()) {
            HideChoice choice = e.getValue();
            if (choice == null || choice.isEmpty() || !COSMETIC_ID.matcher(e.getKey()).matches() || choices == HideChoice.MAX) continue;
            sb.append(choices++ == 0 ? "" : ", ").append('"').append(e.getKey()).append("\": {");
            if (choice.cape() != null) sb.append("\"cape\": ").append(choice.cape());
            if (choice.elytra() != null) sb.append(choice.cape() != null ? ", " : "").append("\"elytra\": ").append(choice.elytra());
            sb.append('}');
        }
        sb.append("},\n");
        sb.append("  \"cardSize\": ").append(cardSize >= 0 && cardSize < CARD_SIZES ? cardSize : 1).append(",\n");
        sb.append("  \"outfits\": [");
        int sets = 0;
        for (Outfit o : outfits) {
            String name = o == null ? null : Outfit.cleanName(o.name());
            if (name == null || sets == Outfit.MAX_OUTFITS) continue;
            sb.append(sets++ == 0 ? "\n    " : ",\n    ").append("{\"name\": ").append(quote(name)).append(", \"items\": [");
            List<String> items = o.items(); // already valid "id" / "id:rrggbb": no escaping needed
            for (int i = 0; i < items.size(); i++) sb.append(i == 0 ? "" : ", ").append('"').append(items.get(i)).append('"');
            sb.append("]}");
        }
        sb.append(sets == 0 ? "],\n" : "\n  ],\n");
        sb.append("  \"emotePages\": [");
        int pages = 0;
        for (EmotePage p : emotePages) {
            String name = p == null ? null : Outfit.cleanName(p.name());
            if (name == null || pages == EmotePage.MAX_PAGES) continue;
            sb.append(pages++ == 0 ? "\n    " : ",\n    ").append("{\"name\": ").append(quote(name)).append(", \"slots\": [\"")
                .append(String.join("\", \"", p.slots())).append("\"]}"); // [a-z0-9_] only: no escaping needed
        }
        sb.append(pages == 0 ? "],\n" : "\n  ],\n");
        // The first ones apart: builds with one cosmetic per type reject the whole file if "equipped" is longer.
        List<String> worn = new ArrayList<>();
        for (String id : equipped) {
            // "id" or "id:rrggbb" ([a-z0-9_:] only): no escaping needed
            if (com.heytozzz.htzcosmetics.core.net.EquippedEntry.parse(id) != null
                && worn.size() < com.heytozzz.htzcosmetics.core.net.BackendClient.MAX_EQUIPPED) worn.add('"' + id + '"');
        }
        int first = Math.min(worn.size(), com.heytozzz.htzcosmetics.core.net.BackendClient.MAX_EQUIPPED_BEFORE);
        sb.append("  \"equipped\": [").append(String.join(", ", worn.subList(0, first))).append("],\n");
        sb.append("  \"equippedMore\": [").append(String.join(", ", worn.subList(first, worn.size()))).append("]\n}\n");
        return sb.toString().getBytes(StandardCharsets.US_ASCII);
    }

    public void save(Path file) throws IOException {
        write(file, toBytes());
    }

    /** Replaces the options file in one step. */
    public static void write(Path file, byte[] data) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, data);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
