package com.heytozzz.htzcosmetics.client.legacy;

import com.heytozzz.htzcosmetics.client.Accounts;
import com.heytozzz.htzcosmetics.client.ArmorVisibility;
import com.heytozzz.htzcosmetics.client.PlayerUuidAccess;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.client.render.PlayerAnimator;
import com.heytozzz.htzcosmetics.core.config.ArmorPieces;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

/**
 * What the mod needs to know about a player while it is being drawn. Filled when Minecraft starts drawing the player and
 * forgotten when it ends, so drawing only the player's hand (first person) finds none. Render thread only.
 */
public final class PlayerRenderState implements PlayerUuidAccess {
    private static final Deque<PlayerRenderState> DRAWING = new ArrayDeque<>();

    public final AbstractClientPlayer player;
    public final boolean isInvisible;
    public final boolean isSpectator;
    public final float ageInTicks;
    public final float walkAnimationSpeed;
    private final int hiddenArmor;
    private UUID uuid;
    private AnimationClip.Trigger motion = AnimationClip.Trigger.IDLE;
    private AnimationTracker tracker;
    private CosmeticRenderUtil.Worn emote;

    private PlayerRenderState(AbstractClientPlayer player, float partialTick) {
        this.player = player;
        isInvisible = player.isInvisible();
        isSpectator = player.isSpectator();
        ageInTicks = player.tickCount + partialTick;
        walkAnimationSpeed = player.isPassenger() ? 0 : Math.min(1, player.walkAnimation.speed(partialTick));
        hiddenArmor = ArmorVisibility.hidden(Accounts.of(player.getUUID()));
    }

    public static void begin(AbstractClientPlayer player, float partialTick) {
        PlayerRenderState state = new PlayerRenderState(player, partialTick);
        PlayerAnimator.extract(player, state);
        DRAWING.push(state);
    }

    public static void end() {
        DRAWING.poll();
    }

    /** The state of {@code entity}, or null if it is not a player being drawn now. */
    public static PlayerRenderState drawing(Entity entity) {
        PlayerRenderState state = DRAWING.peek();
        return state != null && state.player == entity ? state : null;
    }

    /** True if the player hides the armour in {@code slot}. */
    public boolean hidesArmor(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> (hiddenArmor & ArmorPieces.HEAD) != 0;
            case CHEST -> (hiddenArmor & ArmorPieces.CHEST) != 0;
            case LEGS -> (hiddenArmor & ArmorPieces.LEGS) != 0;
            case FEET -> (hiddenArmor & ArmorPieces.FEET) != 0;
            default -> false;
        };
    }

    @Override
    public UUID htzcosmetics$getUuid() {
        return uuid;
    }

    @Override
    public void htzcosmetics$setUuid(UUID uuid) {
        this.uuid = uuid;
    }

    @Override
    public AnimationClip.Trigger htzcosmetics$getMotion() {
        return motion;
    }

    @Override
    public void htzcosmetics$setMotion(AnimationClip.Trigger motion) {
        this.motion = motion;
    }

    @Override
    public AnimationTracker htzcosmetics$getTracker() {
        return tracker;
    }

    @Override
    public void htzcosmetics$setTracker(AnimationTracker tracker) {
        this.tracker = tracker;
    }

    @Override
    public CosmeticRenderUtil.Worn htzcosmetics$getEmote() {
        return emote;
    }

    @Override
    public void htzcosmetics$setEmote(CosmeticRenderUtil.Worn emote) {
        this.emote = emote;
    }
}
