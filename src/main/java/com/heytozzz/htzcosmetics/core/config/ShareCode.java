package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.crypto.Hashes;
import com.heytozzz.htzcosmetics.core.model.TintZones;
import com.heytozzz.htzcosmetics.core.net.BackendClient;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;
import com.heytozzz.htzcosmetics.core.net.WornColors;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A short text with what a player wears, to send to a friend: {@code HTZ1-...}. Each cosmetic takes 4 bytes (31 bits of
 * its id's SHA-256, and one that says a colour follows) plus 3 for the colour; the last 2 bytes catch typing mistakes.
 * With secondary colours it is {@code HTZ2-...}: each cosmetic has one more byte that says which of them follow. A page of the
 * emote wheel is {@code HTZE-...}: 4 bytes for each slot, 0 = empty. It names cosmetics of the published list only, so a code can never bring anything else into the game.
 */
public final class ShareCode {
    private static final String PREFIX = "HTZ1-";
    private static final String PREFIX_MORE = "HTZ2-";
    private static final String PREFIX_EMOTES = "HTZE-";
    private static final int COLORED = 0x80000000;
    private static final int CHECK_BYTES = 2;
    private static final int MAX_LENGTH = 600;

    private ShareCode() {
    }

    /** @param entries worn cosmetics; the ones this version of the mod does not know count as {@code unknown} */
    public record Decoded(List<String> entries, int unknown) {
    }

    /** The code for worn cosmetics ({@link EquippedEntry} texts). */
    public static String encode(List<String> entries) {
        List<EquippedEntry> list = new ArrayList<>();
        boolean more = false;
        for (String text : entries) {
            EquippedEntry e = EquippedEntry.parse(text);
            if (e == null) continue;
            list.add(e);
            more |= !e.colors().more().isEmpty();
        }
        ByteBuffer out = ByteBuffer.allocate(list.size() * (4 + 3 + 1 + 3 * TintZones.MAX));
        for (EquippedEntry e : list) {
            out.putInt(e.color() == null ? key(e.id()) : key(e.id()) | COLORED);
            if (e.color() != null) putColor(out, e.color());
            if (!more) continue;
            int which = 0;
            for (int i = 1; i <= TintZones.MAX; i++) if (e.colors().get(i) != null) which |= 1 << i - 1;
            out.put((byte) which);
            for (int i = 1; i <= TintZones.MAX; i++) if (e.colors().get(i) != null) putColor(out, e.colors().get(i));
        }
        return seal(more ? PREFIX_MORE : PREFIX, Arrays.copyOf(out.array(), out.position()));
    }

    /**
     * @param text what the player pasted (spaces around it are fine)
     * @param ids  every published cosmetic
     * @return null if it is not a whole code
     */
    public static Decoded decode(String text, Collection<String> ids) {
        boolean more = text != null && text.trim().startsWith(PREFIX_MORE);
        byte[] body = open(more ? PREFIX_MORE : PREFIX, text);
        if (body == null) return null;
        Map<Integer, String> byKey = keys(ids);
        List<String> entries = new ArrayList<>();
        int unknown = 0;
        ByteBuffer in = ByteBuffer.wrap(body);
        try {
            while (in.hasRemaining()) {
                int key = in.getInt();
                WornColors colors = new WornColors((key & COLORED) != 0 ? Integer.valueOf(color(in)) : null, List.of());
                int which = more ? in.get() : 0;
                for (int i = 1; i <= TintZones.MAX; i++) if ((which & 1 << i - 1) != 0) colors = colors.with(i, color(in));
                String id = byKey.get(key & ~COLORED);
                if (id == null) unknown++;
                else if (entries.size() < BackendClient.MAX_EQUIPPED) entries.add(new EquippedEntry(id, colors).format());
            }
        } catch (BufferUnderflowException e) {
            return null;
        }
        return new Decoded(entries, unknown);
    }

    /** The code for a page of the emote wheel. */
    public static String encodeEmotes(List<String> slots) {
        ByteBuffer out = ByteBuffer.allocate(4 * Limits.EMOTE_SLOTS);
        for (int i = 0; i < Limits.EMOTE_SLOTS; i++) {
            String id = i < slots.size() ? slots.get(i) : "";
            out.putInt(id.isEmpty() ? 0 : key(id));
        }
        return seal(PREFIX_EMOTES, out.array());
    }

    /**
     * @param ids every published emote
     * @return the emote of each slot ("" = empty, or not known by this version), or null if it is not a whole code
     */
    public static Decoded decodeEmotes(String text, Collection<String> ids) {
        byte[] body = open(PREFIX_EMOTES, text);
        if (body == null || body.length != 4 * Limits.EMOTE_SLOTS) return null;
        Map<Integer, String> byKey = keys(ids);
        List<String> slots = new ArrayList<>();
        int unknown = 0;
        ByteBuffer in = ByteBuffer.wrap(body);
        while (in.hasRemaining()) {
            int key = in.getInt();
            String id = key == 0 ? "" : byKey.get(key);
            if (id == null) unknown++;
            slots.add(id == null ? "" : id);
        }
        return new Decoded(slots, unknown);
    }

    private static String seal(String prefix, byte[] body) {
        byte[] all = Arrays.copyOf(body, body.length + CHECK_BYTES);
        System.arraycopy(check(prefix, body), 0, all, body.length, CHECK_BYTES);
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(all);
    }

    /** What is inside a code, or null if it is not a whole one of this kind. */
    private static byte[] open(String prefix, String text) {
        String code = text == null ? "" : text.trim();
        if (!code.startsWith(prefix) || code.length() > MAX_LENGTH) return null;
        byte[] all;
        try {
            all = Base64.getUrlDecoder().decode(code.substring(prefix.length()));
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (all.length <= CHECK_BYTES) return null;
        byte[] body = Arrays.copyOf(all, all.length - CHECK_BYTES);
        return Arrays.equals(check(prefix, body), Arrays.copyOfRange(all, body.length, all.length)) ? body : null;
    }

    /** The first kind counts only what is inside; the later ones their beginning too, so one never passes for another. */
    private static byte[] check(String prefix, byte[] body) {
        byte[] kind = prefix.equals(PREFIX) ? new byte[0] : prefix.getBytes(StandardCharsets.US_ASCII);
        byte[] both = Arrays.copyOf(kind, kind.length + body.length);
        System.arraycopy(body, 0, both, kind.length, body.length);
        return Arrays.copyOf(Hashes.sha256(both), CHECK_BYTES);
    }

    private static void putColor(ByteBuffer out, int rgb) {
        out.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb);
    }

    private static int color(ByteBuffer in) {
        return (in.get() & 255) << 16 | (in.get() & 255) << 8 | in.get() & 255;
    }

    private static Map<Integer, String> keys(Collection<String> ids) {
        Map<Integer, String> byKey = new HashMap<>();
        for (String id : ids) byKey.putIfAbsent(key(id), id);
        return byKey;
    }

    private static int key(String id) {
        return ByteBuffer.wrap(Hashes.sha256(id.getBytes(StandardCharsets.US_ASCII))).getInt() & ~COLORED;
    }
}
