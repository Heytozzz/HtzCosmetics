package com.heytozzz.htzcosmetics.core.config;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareCodeTest {
    private static final List<String> IDS = List.of("top_hat", "wings", "halo");

    @Test
    void roundTrip() {
        List<String> worn = List.of("top_hat:3070ff", "wings", "halo:000000");
        String code = ShareCode.encode(worn);
        assertTrue(code.length() < 40, code);
        assertEquals(new ShareCode.Decoded(worn, 0), ShareCode.decode("  " + code + "\n", IDS));
        assertEquals(new ShareCode.Decoded(List.of("wings"), 2), ShareCode.decode(code, List.of("wings")));
    }

    @Test
    void aFullOutfitFitsInAChatMessage() {
        List<String> worn = new ArrayList<>();
        for (int i = 0; i < 24; i++) worn.add("cosmetic_" + i + ":00ff0" + i % 10);
        String code = ShareCode.encode(worn);
        assertTrue(code.length() <= 256, "" + code.length());
        List<String> ids = worn.stream().map(e -> e.substring(0, e.indexOf(':'))).toList();
        assertEquals(worn, ShareCode.decode(code, ids).entries());
    }

    @Test
    void secondaryColours() {
        List<String> worn = List.of("top_hat:3070ff:-:ff0000", "wings:-:010203", "halo", "halo2:ffffff");
        String code = ShareCode.encode(worn);
        List<String> ids = List.of("top_hat", "wings", "halo", "halo2");
        assertTrue(code.startsWith("HTZ2-"), code);
        assertEquals(new ShareCode.Decoded(worn, 0), ShareCode.decode(code, ids));
        assertEquals(new ShareCode.Decoded(List.of("halo"), 3), ShareCode.decode(code, List.of("halo")));
        assertNull(ShareCode.decode("HTZ1-" + code.substring(5), ids));
        List<String> full = new ArrayList<>();
        for (int i = 0; i < 24; i++) full.add("c" + i + ":00ff00:00ff00:00ff00:00ff00");
        assertEquals(full, ShareCode.decode(ShareCode.encode(full), full.stream().map(e -> e.substring(0, e.indexOf(':'))).toList()).entries());
    }

    @Test
    void emotePages() {
        List<String> page = List.of("wave", "", "", "dance", "", "", "", "sit");
        String code = ShareCode.encodeEmotes(page);
        assertEquals(new ShareCode.Decoded(page, 0), ShareCode.decodeEmotes(" " + code, List.of("sit", "wave", "dance")));
        assertEquals(new ShareCode.Decoded(List.of("wave", "", "", "", "", "", "", ""), 2), ShareCode.decodeEmotes(code, List.of("wave")));
        assertNull(ShareCode.decodeEmotes(ShareCode.encode(List.of("top_hat")), IDS));
        assertNull(ShareCode.decode(code, IDS));
        assertNull(ShareCode.decodeEmotes(code.substring(0, 20), IDS));
    }

    @Test
    void anythingElseIsRefused() {
        String code = ShareCode.encode(List.of("top_hat:3070ff", "wings"));
        char other = code.charAt(9) == 'A' ? 'B' : 'A';
        for (String bad : new String[]{null, "", "hello", "HTZ1-", "HTZ1-!!!!", code.substring(0, code.length() - 2), "HTZ2-" + code.substring(5),
            code.substring(0, 9) + other + code.substring(10), "HTZ1-" + "A".repeat(5000)}) {
            assertNull(ShareCode.decode(bad, IDS), bad);
        }
    }
}
