package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.core.net.AccountNames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Which Minecraft account each player in the world is. Everything the mod knows about a player (cosmetics, emotes, hidden
 * armour, skin) is kept by the UUID of their account. On normal servers that is the player's own UUID; servers in offline
 * mode invent another one from the name, so there the account is looked up by name ({@link AccountNames}).
 */
public final class Accounts {
    /** Account by the UUID the server gave, only for players of offline servers whose account was found. */
    private static final Map<UUID, UUID> FOUND = new ConcurrentHashMap<>();
    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean();
    private static volatile AccountNames names;

    private Accounts() {
    }

    static void init(String userAgent) {
        names = new AccountNames(userAgent);
    }

    /** The account behind a UUID of this server; the same UUID if it is an account already or nothing is known. */
    public static UUID of(UUID player) {
        if (player == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && player.equals(mc.player.getUUID())) return ClientState.self();
        return FOUND.getOrDefault(player, player);
    }

    /**
     * Client thread: the account of another player, or null if they have none or it is not known (yet).
     *
     * @param unknown receives the names of players in offline mode whose account is not known yet
     */
    static UUID find(AbstractClientPlayer player, Collection<String> unknown) {
        UUID id = player.getUUID();
        if (id.version() == 4) return id;
        UUID account = FOUND.get(id);
        if (account != null) return account;
        AccountNames lookup = names;
        String name = player.getScoreboardName(); // the profile's name
        if (lookup == null || !AccountNames.isOffline(id, name)) return null; // an NPC
        account = lookup.get(name);
        if (account == null) {
            unknown.add(name);
            return null;
        }
        if (account.equals(ClientState.self())) return null; // your own cosmetics are only yours
        FOUND.put(id, account);
        return account;
    }

    /** Client thread: asks for some of the names in the background; those left over get their turn in a later call. */
    static void lookUp(Collection<String> unknown) {
        AccountNames lookup = names;
        if (lookup == null || unknown.isEmpty()) return;
        long now = System.currentTimeMillis();
        List<String> due = lookup.due(unknown, now);
        if (due.isEmpty() || !IN_FLIGHT.compareAndSet(false, true)) return;
        ClientState.NETWORK.execute(() -> {
            try {
                lookup.fetch(due, now);
            } catch (Exception e) {
                HtzCosmetics.LOGGER.debug("Could not look up the accounts of players: {}", e.toString());
            } finally {
                IN_FLIGHT.set(false);
            }
        });
    }

    /** Leaving a server. */
    static void clear() {
        FOUND.clear();
    }
}
