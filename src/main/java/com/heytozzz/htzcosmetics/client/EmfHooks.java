package com.heytozzz.htzcosmetics.client;

import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.client.render.PlayerPose;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import traben.entity_model_features.EMFAnimationApi;
import traben.entity_model_features.utils.EMFEntity;

import java.util.UUID;

/** The calls into Entity Model Features' API. Only loaded when EMF is installed (see {@link EmfCompat}). */
final class EmfHooks {
    private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
    private static boolean hook;

    private EmfHooks() {
    }

    static void install() throws Exception {
        EMFAnimationApi.registerPauseCondition(EmfHooks::playsEmote);
        try {
            hook = EMFAnimationApi.registerAnimationHook(new Hook());
        } catch (Throwable e) {
            hook = false; // older EMF without animation hooks: emotes still pause it
        }
    }

    static boolean hookActive() {
        return hook;
    }

    static boolean animates(EntityModel<?> model) {
        return EMFAnimationApi.isModelAnimatedByEMF(model);
    }

    private static Boolean playsEmote(EMFEntity entity) {
        UUID id = entity == null ? null : Accounts.of(entity.etf$getUuid());
        return id != null && Emotes.current(id) != null;
    }

    /** After EMF has animated a model: adds what the player's cosmetics do to the player's body. */
    private static final class Hook extends EMFAnimationApi.EMFAnimationHook {
        @Override
        public void onAnimationEnd(AnimationContext context, boolean firstPerson) {
            if (context.error() != null || context.activeState() == null) return;
            if (!(context.activeState().emfEntity() instanceof net.minecraft.world.entity.player.Player living)) return;
            if (Emotes.current(Accounts.of(living.getUUID())) != null) return; // EMF is paused: vanilla's step adds the emote
            PlayerPose pose = AnimationTracker.of(living).pose();
            if (!pose.any()) return;
            ModelPart root = context.animatingModelRoot();
            if (root == null) return;
            ModelPart[] parts = new ModelPart[PARTS.length];
            for (int i = 0; i < PARTS.length; i++) parts[i] = root.hasChild(PARTS[i]) ? root.getChild(PARTS[i]) : null;
            pose.applyToParts(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5]);
        }
    }
}
