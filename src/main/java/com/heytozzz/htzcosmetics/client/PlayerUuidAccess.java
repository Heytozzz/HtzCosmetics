package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;

import java.util.UUID;

/**
 * Added to the player render state by a mixin, so the render layer knows whose cosmetics to draw, what the player is
 * doing (which animation plays) and when each cosmetic's current animation started.
 */
public interface PlayerUuidAccess {
    /** The UUID of the player's account ({@link Accounts}). */
    UUID htzcosmetics$getUuid();

    void htzcosmetics$setUuid(UUID uuid);

    AnimationClip.Trigger htzcosmetics$getMotion();

    void htzcosmetics$setMotion(AnimationClip.Trigger motion);

    AnimationTracker htzcosmetics$getTracker();

    void htzcosmetics$setTracker(AnimationTracker tracker);

    /** The emote the player plays, when it has props to draw (else null). */
    CosmeticRenderUtil.Worn htzcosmetics$getEmote();

    void htzcosmetics$setEmote(CosmeticRenderUtil.Worn emote);
}
