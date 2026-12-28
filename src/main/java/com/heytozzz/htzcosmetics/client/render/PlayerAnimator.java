package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.Emotes;
import com.heytozzz.htzcosmetics.client.EquippedCosmetics;
import com.heytozzz.htzcosmetics.client.PlayerUuidAccess;
import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import net.minecraft.world.entity.LivingEntity;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Fills a player's render state with what animations do to the player this frame: the emote they play (with its
 * props) and the player tracks of their cosmetics' current clips. Called once per player per frame, when the render
 * state is made; drawing then only reads it.
 */
public final class PlayerAnimator {
    private PlayerAnimator() {
    }

    public static void extract(LivingEntity player, PlayerRenderState state) {
        PlayerUuidAccess access = (PlayerUuidAccess) state;
        UUID uuid = player.getUUID();
        AnimationClip.Trigger motion = AnimationTracker.motion(player, state.walkAnimationSpeed);
        AnimationTracker tracker = AnimationTracker.of(player);
        access.htzcosmetics$setUuid(uuid);
        access.htzcosmetics$setMotion(motion);
        access.htzcosmetics$setTracker(tracker);
        access.htzcosmetics$setEmote(null);

        PlayerPose pose = tracker.pose();
        pose.clear();
        if (state.isInvisible || state.isSpectator) return;
        float now = state.ageInTicks / 20.0F;

        Emotes.Playing playing = Emotes.current(uuid);
        if (playing != null && (uuid.equals(ClientState.self()) || ClientState.config().showEmotes)) {
            BakedCosmetic emote = CosmeticLibrary.get().baked(playing.id());
            AnimationClip clip = Emotes.clip(emote, motion);
            if (clip != null) {
                float time = tracker.playEmote(player, playing, clip, Emotes.goesOnMoving(emote), now);
                if (emote.main() != null && ClientState.config().showEmoteProps) {
                    access.htzcosmetics$setEmote(new CosmeticRenderUtil.Worn(emote, null, clip, time));
                }
            }
        }

        if (!CosmeticLayer.visibleByOptions(uuid)) return;
        List<String> ids = EquippedCosmetics.get(uuid);
        if (ids.isEmpty()) return;
        EnumSet<Category> seen = EnumSet.noneOf(Category.class);
        for (String id : ids) {
            BakedCosmetic cosmetic = CosmeticLibrary.get().baked(id);
            if (cosmetic == null || !seen.add(cosmetic.definition().category())) continue; // one per category
            if (cosmetic.definition().category().isEmote()) continue;
            AnimationClip clip = CosmeticAnimator.choose(cosmetic, motion);
            if (clip == null || clip.player().isEmpty()) continue;
            // Same clock as the layer that draws the cosmetic, so the player and the cosmetic move together.
            pose.add(clip, clip.sampleTime(tracker.elapsed(id, clip, now)), false);
        }
    }
}
