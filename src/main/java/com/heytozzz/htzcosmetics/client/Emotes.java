package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.client.render.BakedCosmetic;
import com.heytozzz.htzcosmetics.core.DoubleTap;
import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Emotes: which player plays which emote since when, the local player's emote wheel, and starting/stopping them.
 *
 * <p>Your own emote starts at once on your screen; then it is saved to the backend and nearby players are told with
 * the change signal, so they see it a moment later. An emote ends when the player moves (walks, jumps...),
 * when a "play once" emote reaches its end, or when stopped from the wheel or with a double tap of the sneak key.
 * Every client decides the first two by itself from what it sees, so they need no message (the end is still saved, so
 * late viewers do not replay old emotes).
 *
 * <p>Emotes with their own clips for moving ({@link AnimationClip#goesOnMoving}) go on while the player moves, changing
 * clip with what the player does. Others cannot see when those end, nor when any emote is stopped by its player, so
 * that is also signalled.
 */
public final class Emotes {
    /** An emote being played; {@code start} in {@link System#nanoTime()} units. */
    public record Playing(String id, long start) {
        public float seconds() {
            return (System.nanoTime() - start) / 1e9F;
        }
    }

    /** Moving right after starting does not stop the emote (the walk animation needs a moment to settle). */
    private static final float GRACE_SECONDS = 0.4F;
    /** At most one own emote start per this long (each one is a backend write). */
    private static final long MIN_START_GAP_MS = 1_000;
    /** A backend start time this close to the one already played is the same emote. */
    private static final long SAME_START_MS = 1_500;

    private static final Map<UUID, Playing> PLAYING = new ConcurrentHashMap<>();
    // Client thread only.
    private static final Map<UUID, Long> remoteStart = new ConcurrentHashMap<>();
    private static long lastOwnStart;
    private static boolean switchedCamera;
    private static final DoubleTap SNEAK_TAPS = new DoubleTap();

    private Emotes() {
    }

    /** The emote {@code player} plays now, or null. */
    public static Playing current(UUID player) {
        return PLAYING.get(player);
    }

    /** The emote's baked cosmetic and clip, or null if it is not (or no longer) a loaded emote. */
    public static AnimationClip clip(BakedCosmetic emote) {
        if (emote == null || !emote.definition().category().isEmote()) return null;
        for (AnimationClip c : emote.animations()) {
            if (c.trigger() == AnimationClip.Trigger.EMOTE) return c;
        }
        return null;
    }

    /** The clip {@code emote} plays while its player does {@code motion}, or null if it is not a loaded emote. */
    public static AnimationClip clip(BakedCosmetic emote, AnimationClip.Trigger motion) {
        if (!goesOnMoving(emote)) return clip(emote);
        return AnimationClip.emoteClip(emote.animations(), motion);
    }

    /** True if moving does not end this emote. */
    public static boolean goesOnMoving(BakedCosmetic emote) {
        return emote != null && emote.definition().category().isEmote() && AnimationClip.goesOnMoving(emote.animations());
    }

    /**
     * Time to show {@code clip} at in menus, where it repeats: a "play once" or "hold" clip waits a second at its end
     * (in the rest pose or on its last frame) before starting again.
     */
    public static float menuTime(AnimationClip clip, float seconds) {
        if (clip.loop() == AnimationClip.Loop.LOOP) return seconds % clip.length();
        float t = seconds % (clip.length() + 1.0F);
        if (t <= clip.length()) return t;
        return clip.loop() == AnimationClip.Loop.HOLD ? clip.length() : -1;
    }

    // ------------------------------------------------------------------ own emotes

    /** Client thread: plays one of your emotes (from the wheel or the command). @return false if it cannot play */
    public static boolean play(String id) {
        BakedCosmetic baked = CosmeticLibrary.get().baked(id);
        if (clip(baked) == null) return false;
        long now = System.currentTimeMillis();
        if (now - lastOwnStart < MIN_START_GAP_MS) return false;
        lastOwnStart = now;
        UUID self = ClientState.self();
        PLAYING.put(self, new Playing(id, System.nanoTime()));
        Minecraft mc = Minecraft.getInstance();
        if (ClientState.config().emoteThirdPerson && mc.options.getCameraType().isFirstPerson()) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            switchedCamera = true;
        }
        OwnCosmetics.sendEmote(id, true);
        return true;
    }

    /** Client thread: stops your emote (if any). */
    public static void stopOwn() {
        stop(ClientState.self(), true);
    }

    /** @param tell true if others cannot see by themselves that it ended */
    private static void stop(UUID player, boolean tell) {
        Playing stopped = PLAYING.remove(player);
        if (stopped == null || !player.equals(ClientState.self())) return;
        Minecraft mc = Minecraft.getInstance();
        if (switchedCamera && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        switchedCamera = false;
        OwnCosmetics.sendEmote(null, tell || goesOnMoving(CosmeticLibrary.get().baked(stopped.id())));
    }

    // ------------------------------------------------------------------ other players

    /**
     * Client thread: the backend says {@code player} started {@code id} (null = none) {@code agoMs} ago. Already
     * played starts are ignored, so a later lookup (e.g. for new cosmetics) does not replay the emote.
     */
    public static void remote(UUID player, String id, long agoMs) {
        if (player.equals(ClientState.self())) return;
        if (id == null) {
            remoteStart.remove(player);
            PLAYING.remove(player);
            return;
        }
        long startedAt = System.currentTimeMillis() - agoMs;
        Long known = remoteStart.get(player);
        if (known != null && Math.abs(known - startedAt) < SAME_START_MS) return;
        remoteStart.put(player, startedAt);
        PLAYING.put(player, new Playing(id, System.nanoTime() - agoMs * 1_000_000L));
    }

    /** Forgets a player who left. */
    public static void forget(UUID player) {
        remoteStart.remove(player);
        PLAYING.remove(player);
    }

    /** Forgets everyone except {@code keep}. */
    public static void clearAllExcept(UUID keep) {
        remoteStart.keySet().removeIf(u -> !u.equals(keep));
        PLAYING.keySet().removeIf(u -> !u.equals(keep));
    }

    /**
     * Client thread, every tick: ends emotes whose player moved or whose "play once" clip is over. Done here (not
     * while drawing) so it also happens when the player is not drawn, e.g. your own emote in first person.
     */
    public static void tick(Minecraft mc) {
        if (sneakTappedTwice(mc)) stopOwn();
        if (PLAYING.isEmpty()) return;
        if (mc.level == null) {
            if (PLAYING.containsKey(ClientState.self())) stopOwn();
            PLAYING.clear();
            return;
        }
        for (Map.Entry<UUID, Playing> e : List.copyOf(PLAYING.entrySet())) {
            Playing p = e.getValue();
            BakedCosmetic emote = CosmeticLibrary.get().baked(p.id());
            AnimationClip clip = clip(emote);
            float seconds = p.seconds();
            boolean over = clip == null || clip.sampleTime(seconds) < 0;
            if (!over && seconds > GRACE_SECONDS) {
                AbstractClientPlayer player = findPlayer(mc, e.getKey());
                if (player != null) {
                    over = goesOnMoving(emote) ? !player.isAlive() || player.isSleeping()
                        : !AnimationTracker.still(player, player.walkAnimation.speed());
                }
            }
            if (over) stop(e.getKey(), false);
        }
    }

    /** True when the sneak key has just been tapped twice (and let go) during your emote; holding it does not count. */
    private static boolean sneakTappedTwice(Minecraft mc) {
        boolean down = mc.options.keyShift.isDown();
        if (mc.screen != null || !PLAYING.containsKey(ClientState.self())) {
            SNEAK_TAPS.reset(down);
            return false;
        }
        long now = System.currentTimeMillis();
        return mc.options.toggleCrouch().get() ? SNEAK_TAPS.updateToggle(down, now) : SNEAK_TAPS.update(down, now);
    }

    private static AbstractClientPlayer findPlayer(Minecraft mc, UUID id) {
        for (AbstractClientPlayer p : mc.level.players()) {
            if (Accounts.of(p.getUUID()).equals(id)) return p;
        }
        return null;
    }

    // ------------------------------------------------------------------ the wheel

    /** The emote id in each wheel slot ("" = empty), page after page; {@link Limits#EMOTE_WHEEL} entries. */
    public static List<String> wheel() {
        List<String> slots = new ArrayList<>(ClientState.config().emoteWheel);
        while (slots.size() < Limits.EMOTE_WHEEL) slots.add("");
        return slots;
    }

    /** The slot holding {@code id}, or -1. */
    public static int slotOf(String id) {
        return wheel().indexOf(id);
    }

    /** How a slot is named to the player: page and number, e.g. "2-5". */
    public static String slotLabel(int slot) {
        return (slot / Limits.EMOTE_SLOTS + 1) + "-" + (slot % Limits.EMOTE_SLOTS + 1);
    }

    /** Puts {@code def} in {@code slot} (moving it if it was in another slot); null removes the slot's emote. */
    public static void assign(int slot, CosmeticDefinition def) {
        if (slot < 0 || slot >= Limits.EMOTE_WHEEL) return;
        List<String> slots = wheel();
        if (def != null) {
            if (!def.category().isEmote()) return;
            int old = slots.indexOf(def.id());
            if (old >= 0) slots.set(old, "");
        }
        slots.set(slot, def == null ? "" : def.id());
        ClientState.config().emoteWheel = slots;
        ClientState.saveConfig();
    }

    /** Removes {@code id} from the wheel (saved pages may have put it on several). */
    public static void unassign(String id) {
        for (int slot = slotOf(id); slot >= 0; slot = slotOf(id)) assign(slot, null);
    }

    /** The emote ids on one page of the wheel ("" = empty). */
    public static List<String> page(int page) {
        return List.copyOf(wheel().subList(page * Limits.EMOTE_SLOTS, (page + 1) * Limits.EMOTE_SLOTS));
    }

    /** Replaces a whole page of the wheel; the other pages stay as they are. */
    public static void setPage(int page, List<String> ids) {
        if (page < 0 || page >= Limits.EMOTE_PAGES) return;
        List<String> slots = wheel();
        for (int i = 0; i < Limits.EMOTE_SLOTS; i++) slots.set(page * Limits.EMOTE_SLOTS + i, i < ids.size() ? ids.get(i) : "");
        ClientState.config().emoteWheel = slots;
        ClientState.saveConfig();
    }
}
