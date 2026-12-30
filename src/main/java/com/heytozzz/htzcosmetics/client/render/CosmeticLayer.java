package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.EquippedCosmetics;
import com.heytozzz.htzcosmetics.client.PlayerUuidAccess;
import com.heytozzz.htzcosmetics.client.Presets;
import com.heytozzz.htzcosmetics.core.config.ClientConfig;
import com.heytozzz.htzcosmetics.core.config.HideChoice;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.PlayerRenderState;
//? if >=1.21.9 {
/*import net.minecraft.client.renderer.SubmitNodeCollector;
*///?} else {
import net.minecraft.client.renderer.MultiBufferSource;
//?}

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Player render layer that draws equipped cosmetics attached to the posed body parts.
 * Runs every frame: only map lookups and drawing, never I/O or parsing.
 *
 * <p>Since 1.21.9 layers SUBMIT their geometry and Minecraft draws it later. Baked cosmetic parts are shared by all
 * players, so the animation pose is applied inside the deferred draw callback, right before each cosmetic is drawn.
 */
//? if >=1.21.2 {
public final class CosmeticLayer extends RenderLayer<PlayerRenderState, PlayerModel> {
    public CosmeticLayer(RenderLayerParent<PlayerRenderState, PlayerModel> parent) {
        super(parent);
    }
//?} else {
/*public final class CosmeticLayer extends RenderLayer<net.minecraft.client.player.AbstractClientPlayer,
    PlayerModel<net.minecraft.client.player.AbstractClientPlayer>> {
    public CosmeticLayer(RenderLayerParent<net.minecraft.client.player.AbstractClientPlayer,
        PlayerModel<net.minecraft.client.player.AbstractClientPlayer>> parent) {
        super(parent);
    }
*///?}

    //? if >=1.21.9 {
    /*@Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int packedLight, PlayerRenderState state,
                       float yRot, float xRot) {
        forEachCosmetic(pose, state, packedLight, (p, type, body) -> collector.submitCustomGeometry(p, type, (entry, vertices) -> {
            PoseStack drawPose = new PoseStack();
            drawPose.last().set(entry);
            body.accept(drawPose, vertices);
        }));
    }
    *///?} else if <1.21.2 {
    /*@Override
    public void render(PoseStack pose, MultiBufferSource buffers, int packedLight,
                       net.minecraft.client.player.AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float yRot, float xRot) {
        PlayerRenderState state = PlayerRenderState.drawing(player);
        if (state != null) forEachCosmetic(pose, state, packedLight, (p, type, body) -> body.accept(p, buffers.getBuffer(type)));
    }
    *///?} else {
    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int packedLight, PlayerRenderState state,
                       float yRot, float xRot) {
        forEachCosmetic(pose, state, packedLight, (p, type, body) -> body.accept(p, buffers.getBuffer(type)));
    }
    //?}

    private void forEachCosmetic(PoseStack pose, PlayerRenderState state, int light, CosmeticRenderUtil.GeometrySink sink) {
        if (state.isInvisible || state.isSpectator) return;
        PlayerUuidAccess access = (PlayerUuidAccess) state;
        UUID uuid = access.htzcosmetics$getUuid();
        if (uuid == null) return;
        CosmeticRenderUtil.Worn emote = access.htzcosmetics$getEmote(); // an emote's props
        List<String> ids = visibleByOptions(uuid) ? EquippedCosmetics.get(uuid) : List.of();
        if (ids.isEmpty() && emote == null) return;

        PlayerModel model = getParentModel();
        //? if >=1.21.2 {
        int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
        //?} else
        /*int overlay = LivingEntityRenderer.getOverlayCoords(state.player, 0.0F);*/
        float seconds = state.ageInTicks / 20.0F;
        AnimationClip.Trigger motion = access.htzcosmetics$getMotion();
        AnimationTracker tracker = access.htzcosmetics$getTracker();
        CosmeticRenderUtil.AnchorPoser poser = CosmeticRenderUtil.onModel(model);
        boolean slim = CosmeticRenderUtil.slimArms(model);
        List<CosmeticRenderUtil.Worn> worn = new ArrayList<>(ids.size());
        for (String id : ids) {
            BakedCosmetic cosmetic = CosmeticLibrary.get().baked(id);
            if (cosmetic == null) continue; // not loaded yet, or rejected by validation
            if (cosmetic.definition().category().isEmote()) continue; // emotes are played, not worn
            worn.add(CosmeticRenderUtil.Worn.playing(cosmetic, EquippedCosmetics.colors(uuid, id), id, motion, tracker,
                seconds));
        }
        if (emote != null) worn.add(emote);
        // The player's middle (the waist, 12 model pixels below the neck), for placing glows just behind the player.
        AuraGlow.playerCenter = menuDepth > 0 ? null
            : pose.last().pose().transformPosition(0, 12.0F / 16.0F, 0, new org.joml.Vector3f());
        CosmeticRenderUtil.drawWorn(worn, pose, poser, sink, seconds, light, overlay, slim, menuDepth > 0);
        AuraGlow.playerCenter = null;
    }

    /** How deep we are inside a menu's entity drawing (render thread only). */
    private static int menuDepth;

    /** A menu starts drawing an entity (the inventory's player...): glows must face the screen. */
    public static void enterMenu() {
        menuDepth++;
    }

    public static void leaveMenu() {
        if (menuDepth > 0) menuDepth--;
    }

    /**
     * True if this player wears (and the viewer sees) a cosmetic that hides the elytra, or plays an emote with props
     * that does.
     */
    public static boolean hidesElytra(PlayerRenderState state) {
        return hides(state, false);
    }

    /** Same for the player's own cape. */
    public static boolean hidesCape(PlayerRenderState state) {
        return hides(state, true);
    }

    private static boolean hides(PlayerRenderState state, boolean cape) {
        if (state.isInvisible || state.isSpectator) return false;
        PlayerUuidAccess access = (PlayerUuidAccess) state;
        CosmeticRenderUtil.Worn emote = access.htzcosmetics$getEmote(); // null when its props are not drawn
        UUID uuid = access.htzcosmetics$getUuid();
        if (emote != null && hides(uuid, emote.cosmetic().definition(), cape)) return true;
        if (uuid == null || !visibleByOptions(uuid)) return false;
        for (String id : EquippedCosmetics.get(uuid)) {
            BakedCosmetic cosmetic = CosmeticLibrary.get().baked(id);
            if (cosmetic == null || cosmetic.definition().category().isEmote()) continue; // emotes are played, not worn
            if (hides(uuid, cosmetic.definition(), cape)) return true;
        }
        return false;
    }

    /** As the cosmetic was published or, for your own, as you chose in the wardrobe. */
    private static boolean hides(UUID uuid, CosmeticDefinition def, boolean cape) {
        HideChoice choice = HideChoice.isFor(def) && ClientState.self().equals(uuid) ? Presets.hideChoice(def.id()) : HideChoice.NONE;
        return cape ? choice.hidesCape(def) : choice.hidesElytra(def);
    }

    /** Player options: hide others, hide own, and own cosmetics in first person (for first-person body mods). */
    static boolean visibleByOptions(UUID uuid) {
        ClientConfig config = ClientState.config();
        if (!uuid.equals(ClientState.self())) return config.showOthers;
        if (!config.showOwn) return false;
        Minecraft mc = Minecraft.getInstance();
        boolean inGameFirstPerson = mc.options.getCameraType().isFirstPerson() && mc.screen == null;
        return !inGameFirstPerson || config.showOwnFirstPerson;
    }
}
