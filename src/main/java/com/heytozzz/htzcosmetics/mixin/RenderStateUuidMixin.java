package com.heytozzz.htzcosmetics.mixin;

import com.heytozzz.htzcosmetics.client.PlayerUuidAccess;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.UUID;

@Mixin(PlayerRenderState.class)
public class RenderStateUuidMixin implements PlayerUuidAccess {
    @Unique
    private UUID htzcosmetics$uuid;
    @Unique
    private AnimationClip.Trigger htzcosmetics$motion = AnimationClip.Trigger.IDLE;
    @Unique
    private AnimationTracker htzcosmetics$tracker;
    @Unique
    private CosmeticRenderUtil.Worn htzcosmetics$emote;

    @Override
    public CosmeticRenderUtil.Worn htzcosmetics$getEmote() {
        return htzcosmetics$emote;
    }

    @Override
    public void htzcosmetics$setEmote(CosmeticRenderUtil.Worn emote) {
        this.htzcosmetics$emote = emote;
    }

    @Override
    public UUID htzcosmetics$getUuid() {
        return htzcosmetics$uuid;
    }

    @Override
    public void htzcosmetics$setUuid(UUID uuid) {
        this.htzcosmetics$uuid = uuid;
    }

    @Override
    public AnimationClip.Trigger htzcosmetics$getMotion() {
        return htzcosmetics$motion;
    }

    @Override
    public void htzcosmetics$setMotion(AnimationClip.Trigger motion) {
        this.htzcosmetics$motion = motion;
    }

    @Override
    public AnimationTracker htzcosmetics$getTracker() {
        return htzcosmetics$tracker;
    }

    @Override
    public void htzcosmetics$setTracker(AnimationTracker tracker) {
        this.htzcosmetics$tracker = tracker;
    }
}
