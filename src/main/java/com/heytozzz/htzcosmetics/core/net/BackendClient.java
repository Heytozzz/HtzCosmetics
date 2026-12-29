package com.heytozzz.htzcosmetics.core.net;

import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;
import com.heytozzz.htzcosmetics.core.skin.SkinChange;
import com.heytozzz.htzcosmetics.core.skin.SkinTextures;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Talks to the HtzCosmetics backend. All responses are untrusted and strictly validated. */
public final class BackendClient {
    public static final int MAX_BATCH = 100;
    /** Most cosmetics worn at once (keep equal to the backend). */
    public static final int MAX_EQUIPPED = 24;
    /** The same up to version 0.1.0 of the mod, when only one per type could be worn. */
    public static final int MAX_EQUIPPED_BEFORE = 10;
    private static final int MAX_RESPONSE_BYTES = 256 * 1024;
    private static final java.util.regex.Pattern EMOTE_ID = java.util.regex.Pattern.compile("[a-z0-9_]{1,32}");

    private final SecureHttp http;
    private final URI base;

    public BackendClient(SecureHttp http, URI base) {
        this.http = http;
        this.base = base;
    }

    public static String undashed(UUID uuid) {
        return uuid.toString().replace("-", "");
    }

    /**
     * @return cosmetic ids per player; players with nothing equipped are absent
     */
    public Map<UUID, List<String>> fetchEquipped(Collection<UUID> players) throws IOException, ValidationException {
        return fetchBatch(players).players();
    }

    /**
     * A batch lookup: what each player wears, and who hides their armour.
     *
     * @param hideArmor  hidden armour pieces ({@link com.heytozzz.htzcosmetics.core.config.ArmorPieces} mask) of the
     *                   players who hide any
     * @param armorKnown false when the backend is older than armour hiding (then {@code hideArmor} is always empty and
     *                   says nothing about anyone)
     * @param accentsKnown false when the backend is older than secondary colours (then nobody seems to have any)
     * @param skins      players who changed their skin in the last days
     */
    public record Batch(Map<UUID, List<String>> players, Map<UUID, Integer> hideArmor, boolean armorKnown,
                        boolean accentsKnown, Map<UUID, SkinChange> skins) {
    }

    public Batch fetchBatch(Collection<UUID> players) throws IOException, ValidationException {
        return fetch(players, false, null);
    }

    /**
     * What one player wears and the emote they play, if any.
     *
     * @param emote      the emote id, or null
     * @param emoteAgoMs how long ago the emote started
     * @param skin       the skin they put on with the mod lately, or null
     */
    public record Fresh(List<String> ids, String emote, long emoteAgoMs, int hideArmor, boolean armorKnown, SkinChange skin) {
    }

    /** Bypasses the backend's 60 s cache for one player (used after a change signal; rate-limited by the backend). */
    public Fresh fetchEquippedFresh(UUID player) throws IOException, ValidationException {
        Fresh[] emote = {null};
        Batch batch = fetch(List.of(player), true, emote);
        Fresh e = emote[0];
        return new Fresh(batch.players().getOrDefault(player, List.of()), e == null ? null : e.emote(),
            e == null ? 0 : e.emoteAgoMs(), batch.hideArmor().getOrDefault(player, 0), batch.armorKnown(),
            batch.skins().get(player));
    }

    /** Says which emote the caller plays now ({@code null} = none; needs a login token). */
    public void putEmote(String token, String id) throws IOException {
        if (id != null && !EMOTE_ID.matcher(id).matches()) throw new IllegalArgumentException("bad emote id");
        String body = id == null ? "{\"id\":null}" : "{\"id\":\"" + id + "\"}";
        http.send("PUT", base.resolve("v1/me/emote"), body.getBytes(StandardCharsets.US_ASCII), token, 4096);
    }

    /** Says which skin the caller just put on, so players who already see them get it too (needs a login token). */
    public void putSkin(String token, String hash, boolean slim) throws IOException {
        if (!SkinTextures.HASH.matcher(hash).matches()) throw new IllegalArgumentException("bad texture name");
        String body = "{\"hash\":\"" + hash + "\",\"slim\":" + slim + "}";
        http.send("PUT", base.resolve("v1/me/skin"), body.getBytes(StandardCharsets.US_ASCII), token, 4096);
    }

    /** Saves the caller's own selection, with armour shown (needs a login token). */
    public void putEquipped(String token, List<String> ids) throws IOException {
        putEquipped(token, ids, 0);
    }

    /**
     * Saves the caller's own selection and whether their armour is hidden (needs a login token). Backends older than
     * armour hiding ignore {@code hideArmor}.
     */
    public void putEquipped(String token, List<String> ids, int hideArmor) throws IOException {
        if (!com.heytozzz.htzcosmetics.core.config.ArmorPieces.valid(hideArmor)) {
            throw new IllegalArgumentException("bad armour mask");
        }
        if (ids.size() > MAX_EQUIPPED) throw new IllegalArgumentException("too many ids");
        StringBuilder body = new StringBuilder("{\"ids\":[");
        StringBuilder accents = new StringBuilder(); // apart, so older versions of the mod still see the rest
        for (int i = 0; i < ids.size(); i++) {
            EquippedEntry e = EquippedEntry.parse(ids.get(i));
            if (e == null) throw new IllegalArgumentException("bad id");
            body.append(i == 0 ? "" : ",").append('"').append(e.base()).append('"');
            if (e.accents() != null) accents.append(accents.isEmpty() ? "" : ",").append('"').append(e.accents()).append('"');
        }
        if (!accents.isEmpty()) body.append("],\"accents\":[").append(accents);
        body.append("],\"hideArmor\":").append(hideArmor).append('}');
        http.send("PUT", base.resolve("v1/me/equipped"), body.toString().getBytes(StandardCharsets.US_ASCII), token, 4096);
    }

    /**
     * The secondary colours of one player's cosmetics by cosmetic id, which newer backends list apart:
     * {@code {"accents": {"<uuid>": ["top_hat:-:ff0000"]}}}.
     */
    private static Map<String, String> accents(Map<String, Object> root, String player) throws ValidationException {
        Map<String, String> out = new HashMap<>();
        if (!Json.has(root, "accents")) return out;
        Map<String, Object> all = Json.object(root, "accents");
        if (!Json.has(all, player)) return out;
        for (Object v : Json.array(all, player, MAX_EQUIPPED)) {
            String text = Json.asString(v, "accents", EquippedEntry.MAX_LENGTH);
            EquippedEntry e = EquippedEntry.parse(text);
            if (e != null) out.put(e.id(), text);
        }
        return out;
    }

    /** @param emoteOut if not null, receives the emote of the (single) requested player from a fresh lookup */
    private Batch fetch(Collection<UUID> players, boolean fresh, Fresh[] emoteOut)
        throws IOException, ValidationException {
        if (players.isEmpty() || players.size() > MAX_BATCH) throw new IllegalArgumentException("1.." + MAX_BATCH + " players");
        // Sorted so identical lookups share the backend's edge cache.
        Map<String, UUID> requested = new TreeMap<>();
        for (UUID u : players) requested.put(undashed(u), u);

        String query = "v1/equipped?u=" + String.join(",", requested.keySet()) + (fresh ? "&fresh=1" : "");
        byte[] body = http.get(base.resolve(query), MAX_RESPONSE_BYTES);
        Map<String, Object> root = Json.asObject(StrictJsonParser.parse(body, MAX_RESPONSE_BYTES), "response");
        Map<String, Object> playersObj = Json.object(root, "players");

        Map<UUID, List<String>> result = new HashMap<>();
        for (Map.Entry<String, Object> e : playersObj.entrySet()) {
            UUID uuid = requested.get(e.getKey());
            if (uuid == null) continue; // never accept data for players we did not ask about
            Map<String, String> accents = accents(root, e.getKey());
            List<String> ids = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Object v : Json.asArray(e.getValue(), "ids")) {
                // "id" or "id:rrggbb"; anything else is dropped, and each cosmetic counts once.
                EquippedEntry entry = EquippedEntry.parse(Json.asString(v, "id", EquippedEntry.MAX_LENGTH));
                if (entry != null && ids.size() < MAX_EQUIPPED && seen.add(entry.id())) {
                    ids.add(entry.withAccents(accents.get(entry.id())).format());
                }
            }
            result.put(uuid, List.copyOf(ids));
        }
        // Newer backends list the armour pieces players hide: {"hideArmor": {"<uuid>": 1..15}}.
        Map<UUID, Integer> hideArmor = new HashMap<>();
        boolean armorKnown = Json.has(root, "hideArmor");
        if (armorKnown) {
            for (Map.Entry<String, Object> e : Json.object(root, "hideArmor").entrySet()) {
                UUID uuid = requested.get(e.getKey());
                int mask = (int) Json.asInteger(e.getValue(), "armour pieces", 0,
                    com.heytozzz.htzcosmetics.core.config.ArmorPieces.ALL);
                if (uuid != null && mask != 0) hideArmor.put(uuid, mask); // only players we asked about
            }
        }
        // Newer backends add the emote each player plays: {"emotes": {"<uuid>": {"id": "wave", "ago": 1200}}}.
        if (emoteOut != null && Json.has(root, "emotes")) {
            for (Map.Entry<String, Object> e : Json.object(root, "emotes").entrySet()) {
                if (!requested.containsKey(e.getKey())) continue;
                Map<String, Object> emote = Json.asObject(e.getValue(), "emote");
                String id = Json.string(emote, "id", 32);
                if (!EMOTE_ID.matcher(id).matches()) continue;
                long ago = Json.integer(emote, "ago", 0, 24L * 3600 * 1000);
                emoteOut[0] = new Fresh(List.of(), id, ago, 0, false, null);
            }
        }
        // And the skins put on with the mod lately: {"skins": {"<uuid>": {"hash": "...", "slim": false, "at": 1798000000000}}}.
        Map<UUID, SkinChange> skins = new HashMap<>();
        if (Json.has(root, "skins")) {
            for (Map.Entry<String, Object> e : Json.object(root, "skins").entrySet()) {
                UUID uuid = requested.get(e.getKey());
                Map<String, Object> skin = Json.asObject(e.getValue(), "skin");
                String hash = Json.string(skin, "hash", 64);
                if (uuid == null || !SkinTextures.HASH.matcher(hash).matches()) continue;
                skins.put(uuid, new SkinChange(hash, Json.boolOr(skin, "slim", false), Json.integer(skin, "at", 0, 1L << 50)));
            }
        }
        return new Batch(result, Map.copyOf(hideArmor), armorKnown, Json.has(root, "accents"), Map.copyOf(skins));
    }
}
