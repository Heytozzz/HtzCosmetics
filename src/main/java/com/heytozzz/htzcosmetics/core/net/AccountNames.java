package com.heytozzz.htzcosmetics.core.net;

import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Finds the Minecraft account behind a player's name, for servers in offline mode. Those give everyone a UUID made from
 * the name, which says nothing to our backend: it knows players by the UUID of their account.
 *
 * <p>An offline server does not check who uses a name, so whoever joins with somebody else's is shown with that account's
 * cosmetics. They can only be looked at: changing them needs the account's own certificate ({@link AuthClient}).
 *
 * <p>Asks Mojang's public name service, without any token. Answers are kept until the game closes.
 */
public final class AccountNames {
    /** Most names in one request (Mojang's limit). */
    public static final int MAX_BATCH = 10;
    static final long NO_ACCOUNT_TTL_MS = 30 * 60_000;
    static final long ERROR_BACKOFF_MS = 60_000;
    /** Far more than anyone meets; keeps a server that invents players from filling the memory. */
    static final int MAX_KNOWN = 5_000;
    private static final URI MOJANG = URI.create("https://api.minecraftservices.com/");
    private static final String PATH = "minecraft/profile/lookup/bulk/byname";
    private static final int MAX_ANSWER_BYTES = 16 * 1024;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,16}");
    private static final Pattern ID = Pattern.compile("[0-9a-f]{32}");

    /** @param account null if no account has the name */
    private record Answer(UUID account, long at) {
    }

    private final SecureHttp http;
    private final URI base;
    private final Map<String, Answer> known = new ConcurrentHashMap<>();
    private volatile long backoffUntil;

    public AccountNames(String userAgent) {
        this(new SecureHttp(Set.of(MOJANG.getHost()), true, userAgent), MOJANG);
    }

    AccountNames(SecureHttp http, URI base) {
        this.http = http;
        this.base = base;
    }

    /** True if {@code id} is the UUID that servers in offline mode make for {@code name} (NPCs have others). */
    public static boolean isOffline(UUID id, String name) {
        return id.version() == 3 && NAME.matcher(name).matches()
            && id.equals(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)));
    }

    /** The account with this name, or null if there is none or it is not known yet. */
    public UUID get(String name) {
        Answer a = known.get(key(name));
        return a == null ? null : a.account();
    }

    /** Which of {@code names} to ask for now: at most one request's worth, and none for a while after an error. */
    public List<String> due(Collection<String> names, long nowMs) {
        List<String> due = new ArrayList<>();
        if (nowMs < backoffUntil) return due;
        for (String name : names) {
            if (due.size() == MAX_BATCH) break;
            Answer a = known.get(key(name));
            if (a == null || a.account() == null && nowMs - a.at() > NO_ACCOUNT_TTL_MS) due.add(name);
        }
        return due;
    }

    /** Asks Mojang for up to {@link #MAX_BATCH} names and remembers the answer. Blocking. */
    public void fetch(List<String> names, long nowMs) throws IOException, ValidationException {
        if (names.isEmpty() || names.size() > MAX_BATCH) throw new IllegalArgumentException("1.." + MAX_BATCH + " names");
        for (String name : names) if (!NAME.matcher(name).matches()) throw new IllegalArgumentException("bad name");
        Map<String, UUID> found;
        try {
            byte[] body = ("[\"" + String.join("\",\"", names) + "\"]").getBytes(StandardCharsets.US_ASCII);
            found = parse(http.send("POST", base.resolve(PATH), body, null, MAX_ANSWER_BYTES));
        } catch (IOException | ValidationException | RuntimeException e) {
            backoffUntil = nowMs + ERROR_BACKOFF_MS;
            throw e;
        }
        if (known.size() + names.size() > MAX_KNOWN) known.clear();
        for (String name : names) known.put(key(name), new Answer(found.get(key(name)), nowMs)); // only names we asked for
    }

    private static Map<String, UUID> parse(byte[] answer) throws ValidationException {
        Map<String, UUID> out = new HashMap<>();
        for (Object o : Json.asArray(StrictJsonParser.parse(answer, MAX_ANSWER_BYTES), "profiles")) {
            Map<String, Object> profile = Json.asObject(o, "profile");
            String id = Json.string(profile, "id", 32);
            if (!ID.matcher(id).matches()) throw new ValidationException("bad account id");
            out.put(key(Json.string(profile, "name", 16)),
                new UUID(Long.parseUnsignedLong(id.substring(0, 16), 16), Long.parseUnsignedLong(id.substring(16), 16)));
        }
        return out;
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
