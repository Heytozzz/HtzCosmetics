package com.heytozzz.htzcosmetics.core.net;

import com.heytozzz.htzcosmetics.core.model.TintZones;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One worn cosmetic as text: {@code "top_hat"}, with a chosen colour {@code "top_hat:3070ff"}, or with secondary colours
 * too, {@code "top_hat:3070ff:-:ff0000"} ({@code -} = not chosen).
 * Strictly validated: an id of a-z, 0-9 and _, then colours of exactly six lowercase hex digits.
 *
 * <p>The backend gets the secondary colours apart ({@link #base}, {@link #accents}), since versions of the mod from before
 * them drop any entry with more than one colour.
 */
public record EquippedEntry(String id, WornColors colors) {
    private static final String COLOR = ":(?:[0-9a-f]{6}|-)";
    public static final Pattern FORMAT = Pattern.compile("([a-z0-9_]{1,32})((?:" + COLOR + "){0," + TintZones.MAX + "}:[0-9a-f]{6})?");
    /** Longest valid entry: 32-character id, then ":" + 6 hex digits per colour. */
    public static final int MAX_LENGTH = 32 + 7 * (1 + TintZones.MAX);

    /** @param color 0xRRGGBB, or null when the player kept the default colour */
    public EquippedEntry(String id, Integer color) {
        this(id, new WornColors(color, List.of()));
    }

    /** The main colour, or null when the player kept the default one. */
    public Integer color() {
        return colors.main();
    }

    /** @return the entry, or null if {@code text} is not valid */
    public static EquippedEntry parse(String text) {
        if (text == null || text.length() > MAX_LENGTH) return null;
        Matcher m = FORMAT.matcher(text);
        if (!m.matches()) return null;
        if (m.group(2) == null) return new EquippedEntry(m.group(1), WornColors.NONE);
        String[] parts = m.group(2).substring(1).split(":");
        List<Integer> more = new ArrayList<>();
        for (int i = 1; i < parts.length; i++) more.add(color(parts[i]));
        return new EquippedEntry(m.group(1), new WornColors(color(parts[0]), more));
    }

    public String format() {
        return colors.main() == null && colors.more().isEmpty() ? id : id + text(colors.main(), !colors.more().isEmpty()) + more();
    }

    /** Without the secondary colours: what every version of the mod understands. */
    public String base() {
        return id + text(colors.main(), false);
    }

    /** Only the secondary colours, as {@code "id:-:ff0000"}; null if there are none. */
    public String accents() {
        return colors.more().isEmpty() ? null : id + more();
    }

    /** This entry with the secondary colours of an {@link #accents} text; the same one if that is not valid. */
    public EquippedEntry withAccents(String text) {
        EquippedEntry e = parse(text);
        if (e == null || !e.id().equals(id) || e.colors().more().size() >= TintZones.MAX) return this;
        List<Integer> more = new ArrayList<>();
        more.add(e.color());
        more.addAll(e.colors().more());
        return new EquippedEntry(id, new WornColors(color(), more));
    }

    private String more() {
        StringBuilder sb = new StringBuilder();
        for (Integer c : colors.more()) sb.append(text(c, true));
        return sb.toString();
    }

    private static String text(Integer color, boolean always) {
        return color != null ? ":" + String.format(Locale.ROOT, "%06x", color & 0xFFFFFF) : always ? ":-" : "";
    }

    private static Integer color(String hex) {
        return hex.equals("-") ? null : Integer.valueOf(hex, 16);
    }
}
