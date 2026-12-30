package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.core.config.ArmorPieces;
//? if >=1.21.2 {
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
//?}

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which armour pieces each player chose to hide ({@link ArmorPieces} mask). Each player decides only for themselves:
 * your choice comes from your options, everyone else's from the backend. Players without the mod still see the
 * armour (the server and their game know nothing of this).
 *
 * <p>Hiding happens while the render state is filled: the hidden slots are emptied there, so armour, trims and the
 * cape's chestplate offset all behave as if those pieces were not worn. Elytra (anything that glides) stay visible.
 */
public final class ArmorVisibility {
    private static final Map<UUID, Integer> HIDDEN = new ConcurrentHashMap<>();

    private ArmorVisibility() {
    }

    /** From the backend: which pieces {@code player} (not the local player) hides (0 = none). */
    public static void setRemote(UUID player, int mask) {
        int clean = mask & ArmorPieces.ALL;
        if (clean == 0) HIDDEN.remove(player);
        else HIDDEN.put(player, clean);
    }

    public static void forget(UUID player) {
        HIDDEN.remove(player);
    }

    /** Forgets everyone except {@code keep} (e.g. when leaving a server). */
    public static void clearAllExcept(UUID keep) {
        HIDDEN.keySet().removeIf(u -> !u.equals(keep));
    }

    /** The pieces of {@code player}'s armour that should not be drawn on this screen. */
    public static int hidden(UUID player) {
        if (player == null) return 0;
        if (player.equals(ClientState.self())) return ClientState.config().hiddenArmor & ArmorPieces.ALL;
        return ClientState.config().alwaysShowArmor ? 0 : HIDDEN.getOrDefault(player, 0);
    }

    //? if >=1.21.2 {
    /** Render thread, after the player's render state was filled: empties the slots of hidden pieces. */
    public static void apply(UUID player, HumanoidRenderState state) {
        int mask = hidden(player);
        if (mask == 0) return;
        if ((mask & ArmorPieces.HEAD) != 0) state.headEquipment = ItemStack.EMPTY;
        if ((mask & ArmorPieces.CHEST) != 0 && !state.chestEquipment.has(DataComponents.GLIDER)) {
            state.chestEquipment = ItemStack.EMPTY; // elytra stay
        }
        if ((mask & ArmorPieces.LEGS) != 0) state.legsEquipment = ItemStack.EMPTY;
        if ((mask & ArmorPieces.FEET) != 0) state.feetEquipment = ItemStack.EMPTY;
    }
    //?}
}
