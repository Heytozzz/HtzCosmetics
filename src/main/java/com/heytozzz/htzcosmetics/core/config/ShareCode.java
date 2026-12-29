package com.heytozzz.htzcosmetics.core.config;

import com.heytozzz.htzcosmetics.core.crypto.Hashes;
import com.heytozzz.htzcosmetics.core.net.BackendClient;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;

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
 * It names cosmetics of the published list only, so a code can never bring anything else into the game.
 */
public final class ShareCode {
    private static final String PREFIX = "HTZ1-";
    private static final int COLORED = 0x80000000;
    private static final int CHECK_BYTES = 2;
    private static final int MAX_LENGTH = 400;

    private ShareCode() {
    }

    /** @param entries worn cosmetics; the ones this version of the mod does not know count as {@code unknown} */
    public record Decoded(List<String> entries, int unknown) {
    }

    /** The code for {@code "id"} / {@code "id:rrggbb"} entries. */
    public static String encode(List<String> entries) {
        ByteBuffer out = ByteBuffer.allocate(entries.size() * 7);
        for (String text : entries) {
            EquippedEntry e = EquippedEntry.parse(text);
            if (e == null) continue;
            out.putInt(e.color() == null ? key(e.id()) : key(e.id()) | COLORED);
            if (e.color() != null) out.put((byte) (e.color() >> 16)).put((byte) (e.color() >> 8)).put(e.color().byteValue());
        }
        byte[] body = Arrays.copyOf(out.array(), out.position());
        byte[] all = Arrays.copyOf(body, body.length + CHECK_BYTES);
        System.arraycopy(Hashes.sha256(body), 0, all, body.length, CHECK_BYTES);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(all);
    }

    /**
     * @param text what the player pasted (spaces around it are fine)
     * @param ids  every published cosmetic
     * @return null if it is not a whole code
     */
    public static Decoded decode(String text, Collection<String> ids) {
        String code = text == null ? "" : text.trim();
        if (!code.startsWith(PREFIX) || code.length() > MAX_LENGTH) return null;
        byte[] all;
        try {
            all = Base64.getUrlDecoder().decode(code.substring(PREFIX.length()));
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (all.length <= CHECK_BYTES) return null;
        byte[] body = Arrays.copyOf(all, all.length - CHECK_BYTES);
        byte[] check = Arrays.copyOf(Hashes.sha256(body), CHECK_BYTES);
        if (!Arrays.equals(check, Arrays.copyOfRange(all, body.length, all.length))) return null;

        Map<Integer, String> byKey = new HashMap<>();
        for (String id : ids) byKey.putIfAbsent(key(id), id);
        List<String> entries = new ArrayList<>();
        int unknown = 0;
        ByteBuffer in = ByteBuffer.wrap(body);
        while (in.remaining() >= 4) {
            int key = in.getInt();
            Integer color = null;
            if ((key & COLORED) != 0) {
                if (in.remaining() < 3) return null;
                color = (in.get() & 255) << 16 | (in.get() & 255) << 8 | in.get() & 255;
            }
            String id = byKey.get(key & ~COLORED);
            if (id == null) unknown++;
            else if (entries.size() < BackendClient.MAX_EQUIPPED) entries.add(new EquippedEntry(id, color).format());
        }
        return in.hasRemaining() ? null : new Decoded(entries, unknown);
    }

    private static int key(String id) {
        return ByteBuffer.wrap(Hashes.sha256(id.getBytes(StandardCharsets.US_ASCII))).getInt() & ~COLORED;
    }
}
