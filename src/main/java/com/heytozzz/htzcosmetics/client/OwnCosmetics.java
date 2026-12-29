package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.core.config.ArmorPieces;
import com.heytozzz.htzcosmetics.core.config.Outfit;
import com.heytozzz.htzcosmetics.core.config.RandomOutfit;
import com.heytozzz.htzcosmetics.core.config.SetPlan;

import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticSet;
import com.heytozzz.htzcosmetics.core.net.AuthClient;
import com.heytozzz.htzcosmetics.core.net.BackendClient;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;
import com.heytozzz.htzcosmetics.core.net.SecureHttp;
import com.heytozzz.htzcosmetics.core.net.WornColors;
import net.minecraft.client.Minecraft;
import com.heytozzz.htzcosmetics.mixin.UserApiAccessor;
import net.minecraft.client.multiplayer.AccountProfileKeyPairManager;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.world.entity.player.ProfileKeyPair;
import net.minecraft.world.entity.player.ProfilePublicKey;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * The local player's own cosmetics: equip/unequip, then save to the backend (debounced) and signal nearby players.
 *
 * <p>Saving needs a login, done lazily with the player's Mojang-signed certificate. Accounts without one
 * (offline/dev accounts, some restricted accounts) keep their selection locally only.
 */
public final class OwnCosmetics {
    public enum Status { IDLE, SAVING, SAVED, LOCAL_ONLY, ERROR }

    private static final long SAVE_DELAY_MS = 1_500;
    private static final long RETRY_DELAY_MS = 3_000;
    /** Without a certificate the selection stays local; try again this often (Mojang may have been down). */
    private static final long CERTIFICATE_RETRY_MS = 120_000;

    private static volatile Status status = Status.IDLE;
    // Client thread only.
    private static boolean dirty;
    private static long saveAt;
    private static boolean saving;
    /** What was worn before each of the last changes, newest last. */
    private static final java.util.ArrayDeque<List<String>> undo = new java.util.ArrayDeque<>();
    private static final int MAX_UNDO = 30;
    /** Colour changes of one cosmetic closer together than this are one change (dragging on the colour wheel). */
    private static final long SAME_CHANGE_MS = 1_500;
    private static String lastColored;
    private static long lastColoredAt;
    // Network thread only.
    private static AuthClient.Session session;
    private static AuthClient auth;

    private OwnCosmetics() {
    }

    public static Status status() {
        return status;
    }

    /** Client thread, at startup: show the last known selection, then ask the backend for the saved one. */
    public static void init(SecureHttp http, BackendClient backend, AuthClient authClient) {
        auth = authClient;
        UUID self = ClientState.self();
        EquippedCosmetics.set(self, ClientState.config().equipped);
        ClientState.NETWORK.execute(() -> {
            try {
                BackendClient.Batch batch = backend.fetchBatch(List.of(self));
                List<String> found = batch.players().getOrDefault(self, List.of());
                List<String> saved = batch.accentsKnown() ? found : withLocalAccents(found);
                Minecraft.getInstance().execute(() -> {
                    if (dirty || saving) return; // the player already changed something: keep that
                    EquippedCosmetics.set(self, saved);
                    ClientState.config().equipped = new ArrayList<>(saved);
                    // An older backend knows nothing about armour: keep the local choice then.
                    if (batch.armorKnown()) ClientState.config().hiddenArmor = batch.hideArmor().getOrDefault(self, 0);
                    ClientState.saveConfig();
                });
            } catch (Exception e) {
                HtzCosmetics.LOGGER.debug("Could not load saved cosmetics: {}", e.toString());
            }
        });
    }

    /** An older backend does not keep the secondary colours: takes them from the ones last worn on this computer. */
    private static List<String> withLocalAccents(List<String> entries) {
        java.util.Map<String, String> local = new java.util.HashMap<>();
        for (String text : List.copyOf(ClientState.config().equipped)) {
            EquippedEntry e = EquippedEntry.parse(text);
            if (e != null && e.accents() != null) local.put(e.id(), e.accents());
        }
        return entries.stream().map(EquippedEntry::parse).map(e -> e.withAccents(local.get(e.id())).format()).toList();
    }

    /** Puts a cosmetic on instead of the others of its type (the locked ones stay). */
    public static boolean equip(CosmeticDefinition def) {
        return wear(preview(def, false));
    }

    /** Puts a cosmetic on beside the others of its type. @return false if nothing more can be worn */
    public static boolean add(CosmeticDefinition def) {
        return wear(preview(def, true));
    }

    /** What would be worn after {@link #add} or {@link #equip}. */
    public static List<String> preview(CosmeticDefinition def, boolean add) {
        java.util.Set<String> locked = Presets.locked();
        return EquippedCosmetics.with(entries(), def, id -> add || locked.contains(id));
    }

    private static boolean wear(List<String> entries) {
        if (entries.size() > BackendClient.MAX_EQUIPPED) return false;
        List<String> before = entries();
        EquippedCosmetics.set(ClientState.self(), entries);
        changed(before);
        return true;
    }

    /** Changes the colour of a worn cosmetic (null = its default colour). */
    public static void setColor(String id, Integer color) {
        applyColor(List.of(id), color);
    }

    /** Changes a colour of a worn cosmetic: part 0 is the main one, 1 and up the secondary ones ({@code null} = as published). */
    public static void setColor(String id, int part, Integer color) {
        applyColor(List.of(id), part, color);
    }

    /** What you wear, as {@code "id"} or {@code "id:rrggbb"}. */
    public static List<String> entries() {
        return EquippedCosmetics.entries(ClientState.self());
    }

    /** What is worn changed from {@code before}: remembers that for {@link #undo} and saves. */
    private static void changed(List<String> before) {
        lastColored = null;
        if (!before.equals(entries())) {
            undo.addLast(before);
            if (undo.size() > MAX_UNDO) undo.removeFirst();
        }
        markDirty(SAVE_DELAY_MS);
    }

    public static boolean canUndo() {
        return !undo.isEmpty();
    }

    /** Wears again what was worn before the last change (cosmetics or colours). */
    public static void undo() {
        List<String> before = undo.pollLast();
        if (before == null) return;
        lastColored = null;
        EquippedCosmetics.set(ClientState.self(), before);
        markDirty(SAVE_DELAY_MS);
    }

    /** Wears a random outfit, keeping the worn cosmetics in {@code locked}. */
    public static void wearRandom(java.util.Set<String> locked) {
        List<String> before = entries();
        List<String> kept = new ArrayList<>();
        for (String text : before) {
            EquippedEntry e = EquippedEntry.parse(text);
            if (e != null && locked.contains(e.id())) kept.add(text);
        }
        EquippedCosmetics.set(ClientState.self(), RandomOutfit.pick(CosmeticLibrary.get().available(), kept,
            java.util.concurrent.ThreadLocalRandom.current()));
        changed(before);
    }

    /** The colour chosen for a worn cosmetic, or null for its default. */
    public static Integer color(String id) {
        return colors(id).main();
    }

    /** Every colour chosen for a worn cosmetic. */
    public static WornColors colors(String id) {
        return EquippedCosmetics.colors(ClientState.self(), id);
    }

    /**
     * Wears a whole saved set at once (one save to the backend, not one per cosmetic): cosmetics that are no longer
     * published are skipped, colours only where allowed.
     *
     * @return how many of the set's cosmetics were left out
     */
    public static int wear(Outfit outfit) {
        List<String> before = entries();
        List<String> entries = outfit.resolve(CosmeticLibrary.get()::definition);
        EquippedCosmetics.set(ClientState.self(), entries);
        changed(before);
        return outfit.items().size() - entries.size();
    }

    /** What wearing {@code set} changes now. */
    public static SetPlan plan(CosmeticSet set, java.util.Set<String> locked) {
        return SetPlan.of(set, entries(), locked, CosmeticLibrary.get()::definition);
    }

    /** Puts on the pieces of a set that are not worn yet (one change, one save). @return false if that is too much */
    public static boolean wear(SetPlan plan, boolean replaceLocked) {
        return wear(preview(plan, replaceLocked));
    }

    /** What would be worn after {@link #wear(SetPlan, boolean)}. */
    public static List<String> preview(SetPlan plan, boolean replaceLocked) {
        return plan.apply(entries(), replaceLocked, CosmeticLibrary.get()::definition);
    }

    /** Takes off several cosmetics at once. */
    public static void unequip(java.util.Collection<String> ids) {
        List<String> before = entries();
        for (String id : ids) EquippedCosmetics.unequip(ClientState.self(), id);
        changed(before);
    }

    /** The set to suggest after putting on {@code id}, or null. */
    public static CosmeticSet suggestSet(String id, java.util.Set<String> locked) {
        return SetPlan.suggest(id, CosmeticLibrary.get().sets(), entries(), locked, CosmeticLibrary.get()::definition);
    }

    /**
     * Gives {@code rgb} to each of {@code ids} that is worn and allows that colour (one save for all of them).
     *
     * @param rgb null = each one's default colour
     * @return how many cosmetics changed colour
     */
    public static int applyColor(List<String> ids, Integer rgb) {
        return applyColor(ids, 0, rgb);
    }

    private static int applyColor(List<String> ids, int part, Integer rgb) {
        List<String> before = entries();
        int applied = 0;
        for (String id : ids) {
            CosmeticDefinition def = CosmeticLibrary.get().definition(id);
            if (def == null || def.tint() == null || rgb != null && !def.tint().allows(rgb) || part > 0 && !def.tint().free() || !isEquipped(id)) continue;
            if (EquippedCosmetics.setColor(ClientState.self(), id, part, rgb)) applied++;
        }
        if (applied > 0) {
            String key = part + ":" + String.join(",", ids); // dragging on the colour wheel is one change
            long now = System.currentTimeMillis();
            if (key.equals(lastColored) && now - lastColoredAt < SAME_CHANGE_MS) markDirty(SAVE_DELAY_MS);
            else changed(before);
            lastColored = key;
            lastColoredAt = now;
        }
        return applied;
    }

    /**
     * Which pieces of your own armour are hidden ({@link ArmorPieces} mask), for you and for other players with the
     * mod (saved like your cosmetics).
     */
    public static void setHiddenArmor(int mask) {
        int clean = mask & ArmorPieces.ALL;
        if (ClientState.config().hiddenArmor == clean) return;
        ClientState.config().hiddenArmor = clean;
        ClientState.saveConfig();
        markDirty(SAVE_DELAY_MS);
    }

    /** Hides or shows one piece ({@link ArmorPieces#HEAD} etc.). */
    public static void toggleArmorPiece(int piece) {
        setHiddenArmor(hiddenArmor() ^ piece);
    }

    public static int hiddenArmor() {
        return ClientState.config().hiddenArmor;
    }

    public static boolean unequip(String id) {
        List<String> before = entries();
        boolean removed = EquippedCosmetics.unequip(ClientState.self(), id);
        if (removed) changed(before);
        return removed;
    }

    public static void unequipAll() {
        List<String> before = entries();
        EquippedCosmetics.clear(ClientState.self());
        changed(before);
    }

    public static boolean isEquipped(String id) {
        return EquippedCosmetics.get(ClientState.self()).contains(id);
    }

    private static void markDirty(long delayMs) {
        dirty = true;
        saveAt = System.currentTimeMillis() + delayMs;
        status = Status.SAVING;
    }

    /** Client thread, every tick. */
    public static void tick() {
        ChangeSignal.tick();
        if (!dirty || saving || System.currentTimeMillis() < saveAt) return;
        dirty = false;
        saving = true;
        List<String> ids = List.copyOf(EquippedCosmetics.entries(ClientState.self())); // "id" or "id:rrggbb"
        ClientState.config().equipped = new ArrayList<>(ids);
        ClientState.saveConfig();
        int hideArmor = ClientState.config().hiddenArmor;
        UUID self = ClientState.self();
        BackendClient backend = ClientBootstrap.backend();
        ClientState.NETWORK.execute(() -> {
            Status result = save(backend, self, ids, hideArmor);
            Minecraft.getInstance().execute(() -> {
                saving = false;
                if (dirty) return; // changed again meanwhile: the next save covers it
                status = result;
                if (result == Status.SAVED) ChangeSignal.send();
                if (result == Status.ERROR) markDirty(RETRY_DELAY_MS * 10);
                if (result == Status.LOCAL_ONLY) {
                    // Keep showing "local only", but try again later without bothering the player.
                    dirty = true;
                    saveAt = System.currentTimeMillis() + CERTIFICATE_RETRY_MS;
                }
            });
        });
    }

    /**
     * Client thread: tells the backend which emote you play now (null = none), then nearby players with the change
     * signal. Accounts without a certificate keep their emotes on their own screen.
     *
     * @param tell false when nearby players notice by themselves (an emote that ended because you moved)
     */
    public static void sendEmote(String id, boolean tell) {
        BackendClient backend = ClientBootstrap.backend();
        if (backend == null || auth == null || status == Status.LOCAL_ONLY) return;
        UUID self = ClientState.self();
        ClientState.NETWORK.execute(() -> {
            if (send(self, token -> backend.putEmote(token, id)) == Status.SAVED && tell) {
                Minecraft.getInstance().execute(ChangeSignal::send);
            }
        });
    }

    /** Network thread: tells the backend which skin you put on, then nearby players. */
    public static boolean sendSkin(String hash, boolean slim) {
        BackendClient backend = ClientBootstrap.backend();
        if (backend == null || auth == null || status == Status.LOCAL_ONLY) return false;
        boolean saved = send(ClientState.self(), token -> backend.putSkin(token, hash, slim)) == Status.SAVED;
        if (saved) Minecraft.getInstance().execute(ChangeSignal::send);
        return saved;
    }

    /** Network thread. */
    private static Status save(BackendClient backend, UUID self, List<String> ids, int hideArmor) {
        return send(self, token -> {
            try {
                backend.putEquipped(token, ids, hideArmor);
            } catch (SecureHttp.HttpStatusException e) {
                // A backend from before several per type refuses long lists: save what it takes.
                if (e.status() != 400 || ids.size() <= BackendClient.MAX_EQUIPPED_BEFORE) throw e;
                backend.putEquipped(token, ids.subList(0, BackendClient.MAX_EQUIPPED_BEFORE), hideArmor);
            }
        });
    }

    @FunctionalInterface
    private interface Call {
        void run(String token) throws Exception;
    }

    /** Network thread: runs {@code call} with a login token, logging in first (or again) when needed. */
    private static Status send(UUID self, Call call) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (session == null || !session.validFor(System.currentTimeMillis(), 60_000)) {
                    Optional<AuthClient.Certificate> cert = certificate();
                    if (cert.isEmpty()) return Status.LOCAL_ONLY;
                    session = auth.login(self, cert.get());
                }
                call.run(session.token());
                return Status.SAVED;
            } catch (SecureHttp.HttpStatusException e) {
                if (e.status() == 401) {
                    session = null; // expired or revoked: log in again once
                    continue;
                }
                if (e.status() == 429) {
                    sleepQuietly(RETRY_DELAY_MS);
                    continue;
                }
                HtzCosmetics.LOGGER.warn("Could not save cosmetics: {}", e.getMessage());
                return Status.ERROR;
            } catch (Exception e) {
                HtzCosmetics.LOGGER.warn("Could not save cosmetics: {}", e.toString());
                return Status.ERROR;
            }
        }
        return Status.ERROR;
    }

    /**
     * The Mojang-signed player certificate (the one Minecraft uses for chat), if this account can get one.
     *
     * <p>First from Minecraft's own certificate manager. If that has none (Mojang was briefly unavailable, it did
     * not answer in time, or another mod replaced the manager), ask Mojang again with a fresh manager of the same
     * vanilla class, through Minecraft's own account service: the access token is handled by Minecraft and Mojang's
     * library, never by this mod. The certificate is only used to prove to our backend who the player is; it is not
     * used for chat.
     */
    private static Optional<AuthClient.Certificate> certificate() {
        Minecraft mc = Minecraft.getInstance();
        Optional<ProfileKeyPair> pair = fetch("Minecraft's certificate manager", mc.getProfileKeyPairManager());
        if (pair.isEmpty()) {
            try {
                var service = ((UserApiAccessor) mc).htzcosmetics$userApiService();
                pair = fetch("a fresh certificate request",
                    new AccountProfileKeyPairManager(service, ClientState.self(), mc.gameDirectory.toPath()));
            } catch (Exception e) {
                HtzCosmetics.LOGGER.warn("Could not request a Mojang certificate: {}", e.toString());
            }
        }
        if (pair.isEmpty()) {
            HtzCosmetics.LOGGER.warn("No Mojang player certificate: your cosmetics are saved on this computer only, "
                + "so other players cannot see them yet. Retrying in {} s. (Offline/cracked accounts never get one.)",
                CERTIFICATE_RETRY_MS / 1000);
            return Optional.empty();
        }
        ProfilePublicKey.Data data = pair.get().publicKey().data();
        return Optional.of(new AuthClient.Certificate(data.key(), pair.get().privateKey(),
            data.expiresAt().toEpochMilli(), data.keySignature()));
    }

    private static Optional<ProfileKeyPair> fetch(String from, ProfileKeyPairManager manager) {
        try {
            Optional<ProfileKeyPair> pair = manager.prepareKeyPair().get(30, TimeUnit.SECONDS);
            if (pair.isEmpty()) HtzCosmetics.LOGGER.info("No Mojang certificate from {}", from);
            return pair;
        } catch (Exception e) {
            HtzCosmetics.LOGGER.info("No Mojang certificate from {}: {}", from, e.toString());
            return Optional.empty();
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
