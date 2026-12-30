package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.manifest.Aura;
import com.heytozzz.htzcosmetics.core.manifest.Glow;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.heytozzz.htzcosmetics.mixin.ModelPartAccessor;
import com.heytozzz.htzcosmetics.core.net.WornColors;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Draws cosmetics: on players in the world, on the wardrobe preview and on menu thumbnails.
 *
 * <p>Glow: an emissive cosmetic is drawn at full brightness with an emissive render type (shader packs such as
 * Complementary also give it their own bloom). Bloom is drawn as a few slightly bigger copies of the model in the
 * glow colour, see-through and without depth writes, so it works without shaders too. Auras draw a smooth glow
 * behind each body part ({@link AuraGlow}), like the vanilla glowing effect but never through walls.
 */
public final class CosmeticRenderUtil {
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath(HtzCosmetics.MOD_ID, "textures/misc/white.png");
    /**
     * Brightness of each bloom layer, from the innermost (strongest) outwards. Layers add up (front and back faces
     * too), so these stay low: at "bloom": 1 the brightest spot reaches about the glow colour, not white.
     */
    /** Strength of each cube's halo: neighbouring cubes overlap, so less than a single box's. */
    private static final float CUBE_BLOOM = 0.7F;
    private static final float[] HALF = new float[3]; // render thread only
    /** The aura's fill is drawn on both sides of each box, so each side gets half. */
    private static final float FILL_FACTOR = 0.3F;
    private static final int FULL_BRIGHT = LightTexture.FULL_BRIGHT;
    private static final int SILHOUETTE = 0xFF2A2D3A;
    private static RenderType additive;
    private static final ResourceLocation GLOW_SOFT = ResourceLocation.fromNamespaceAndPath(HtzCosmetics.MOD_ID, "textures/misc/glow_soft.png");
    private static final ResourceLocation GLOW_RIM = ResourceLocation.fromNamespaceAndPath(HtzCosmetics.MOD_ID, "textures/misc/glow_rim.png");
    private static RenderType glowSoft;
    private static RenderType glowRim;

    private CosmeticRenderUtil() {
    }

    /**
     * Where geometry goes: drawn now or submitted for later, depending on the Minecraft version.
     * The {@code body} may run later, so it poses the model itself right before drawing.
     */
    @FunctionalInterface
    public interface GeometrySink {
        void draw(PoseStack pose, RenderType type, BiConsumer<PoseStack, VertexConsumer> body);
    }

    /** Moves {@code pose} onto a body part; returns false if that part is hidden (then nothing is drawn on it). */
    @FunctionalInterface
    public interface AnchorPoser {
        boolean apply(PoseStack pose, Anchor anchor);
    }

    /** The body part of {@code model} a cosmetic is attached to. */
    public static ModelPart anchorPart(PlayerModel model, Anchor anchor) {
        return switch (anchor) {
            case HEAD -> model.head;
            case BODY -> model.body;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_LEG -> model.leftLeg;
            case RIGHT_LEG -> model.rightLeg;
            case ROOT -> model.body; // only its visibility counts: a fixed piece follows the model root
        };
    }

    /** Follows the posed parts of {@code model}, including what animation mods do to them. */
    public static AnchorPoser onModel(PlayerModel model) {
        return (pose, anchor) -> {
            ModelPart part = anchorPart(model, anchor);
            if (!part.visible) return false;
            if (anchor.fixed()) root(model).translateAndRotate(pose); // the player as a whole, not its parts
            else AnchorTransform.apply(pose, root(model), part);
            return true;
        };
    }

    /** True if the model has slim (3 pixel) arms; animation mods that hide the vanilla box count as wide. */
    public static boolean slimArms(PlayerModel model) {
        // Asked from the model itself: animation mods (Fresh Animations...) may replace the arm's boxes.
        return ((com.heytozzz.htzcosmetics.mixin.PlayerModelAccessor) (Object) model).htzcosmetics$slim();
    }

    /**
     * Draws one cosmetic: its pieces (each on its own body part), its glow, and its aura.
     *
     * @param seconds    clock for the glow's pulse and colour cycle
     * @param clip       animation to pose the model with (null = rest pose)
     * @param clipTime   seconds into {@code clip}; negative = rest pose (a "once" clip that has ended)
     * @param gui        true in menus (orthographic view), false in the world
     * @param silhouette draw a plain body under an aura (thumbnails, where no player is drawn)
     */
    private static void draw(BakedCosmetic c, WornColors color, PoseStack pose, AnchorPoser poser, GeometrySink sink,
                            float seconds, AnimationClip clip, float clipTime, int light, int overlay, boolean slim,
                            boolean gui, boolean silhouette) {
        if (c.definition().category().isEmote()
            && !com.heytozzz.htzcosmetics.client.ClientState.config().showEmoteProps) return; // only the player moves
        Glow glow = TintCache.glow(c, color);
        if (c.main() != null) {
            drawModel(c, TintCache.texture(c, color), glow, pose, poser, sink, seconds, clip, clipTime, light, overlay,
                gui);
        }
        if (c.aura() != null && glow != null) {
            drawAura(c.aura().forArms(slim), c.definition().aura(), glow, pose, poser, sink, seconds, gui, silhouette);
        }
    }

    /**
     * One worn cosmetic, the colour its wearer chose (null = default) and its animation: {@code clip} at
     * {@code clipTime} seconds (see {@link #draw}).
     */
    public record Worn(BakedCosmetic cosmetic, WornColors color, AnimationClip clip, float clipTime) {
        /** In a menu: the idle clip (an emote's own clip), repeating on the menu clock so it can always be seen. */
        public static Worn preview(BakedCosmetic cosmetic, WornColors color, float seconds) {
            if (cosmetic.definition().category().isEmote()) {
                AnimationClip clip = com.heytozzz.htzcosmetics.client.Emotes.clip(cosmetic);
                return new Worn(cosmetic, color, clip, clip == null ? -1 : com.heytozzz.htzcosmetics.client.Emotes.menuTime(clip, seconds));
            }
            AnimationClip clip = CosmeticAnimator.choose(cosmetic, AnimationClip.Trigger.IDLE);
            return new Worn(cosmetic, color, clip, clip == null ? 0 : seconds % clip.length());
        }

        /** In the world: the clip for what the player does, timed by the player's own tracker. */
        public static Worn playing(BakedCosmetic cosmetic, WornColors color, String id, AnimationClip.Trigger motion,
                                   AnimationTracker tracker, float now) {
            AnimationClip clip = CosmeticAnimator.choose(cosmetic, motion);
            if (clip == null) {
                if (tracker != null) tracker.elapsed(id, null, now); // so the next clip starts from its first frame
                return new Worn(cosmetic, color, null, 0);
            }
            float elapsed = tracker == null ? now : tracker.elapsed(id, clip, now);
            return new Worn(cosmetic, color, clip, clip.sampleTime(elapsed));
        }
    }

    /**
     * Draws everything one player wears. An aura also glows around the other worn cosmetics (hats, wings...), so
     * the whole outfit shines, not only the body.
     */
    public static void drawWorn(List<Worn> worn, PoseStack pose, AnchorPoser poser, GeometrySink sink, float seconds,
                                int light, int overlay, boolean slim, boolean gui) {
        for (Worn w : worn) {
            draw(w.cosmetic(), w.color(), pose, poser, sink, seconds, w.clip(), w.clipTime(), light, overlay, slim, gui,
                false);
        }
        for (Worn aura : worn) {
            if (aura.cosmetic().aura() == null) continue;
            Glow glow = TintCache.glow(aura.cosmetic(), aura.color());
            if (glow == null) continue;
            for (Worn other : worn) {
                // Not around the aura's own model (orbs, rings...): its glow already comes from the aura's "glow".
                if (other != aura && other.cosmetic().main() != null) {
                    glowAround(other, aura.cosmetic().definition().aura(), glow, pose, poser, sink, seconds, gui);
                }
            }
        }
        drawLate();
    }

    /** The aura's glow panels behind each top-level bone of another cosmetic, following its animation. */
    private static void glowAround(Worn worn, Aura aura, Glow glow, PoseStack pose, AnchorPoser poser,
                                   GeometrySink sink, float seconds, boolean gui) {
        BakedCosmetic c = worn.cosmetic();
        int bloom = glowColor(glow, seconds, glow.bloom() * CUBE_BLOOM);
        int rim = glowColor(glow, seconds, aura.outlineStrength() * CUBE_BLOOM);
        float bloomWidth = (float) glow.radius() / 16.0F;
        float rimWidth = (float) aura.outline() / 16.0F;
        for (CosmeticBaker.Piece piece : c.main().pieces()) {
            if (piece.glows().isEmpty()) continue;
            pose.pushPose();
            if (poser.apply(pose, piece.anchor())) {
                if (glow.bloom() > 0) {
                    drawCubeGlows(c, worn.clip(), worn.clipTime(), piece, pose, sink, GLOW_SOFT, bloomWidth, bloom, true, gui);
                }
                if (aura.outline() > 0 && aura.outlineStrength() > 0) {
                    drawCubeGlows(c, worn.clip(), worn.clipTime(), piece, pose, sink, GLOW_RIM, rimWidth, rim, true, gui);
                }
            }
            pose.popPose();
        }
    }

    /**
     * A soft glow around every cube of {@code piece} (or, where the texture has see-through pixels, around the
     * visible ones), faded with a round texture. Posed inside the (possibly deferred)
     * draw, like the model: the bone parts are shared.
     *
     * @param behind false: frames around each face of the cube, which follow its real shape (the cosmetic's own
     *               glow); true: a panel facing the camera behind each cube, which never covers what is next to it
     *               (an aura's glow around clothing that lies on the body)
     */
    private static void drawCubeGlows(BakedCosmetic c, AnimationClip clip, float clipTime, CosmeticBaker.Piece piece,
                                      PoseStack pose, GeometrySink sink, ResourceLocation texture, float width, int color,
                                      boolean behind, boolean gui) {
        List<CosmeticBaker.CubeGlow> glows = piece.glows();
        ModelPart[] bones = c.main().bones();
        glow(sink, pose, texture, gui, (p, vertices) -> {
            CosmeticAnimator.pose(c, clip, clipTime);
            for (CosmeticBaker.CubeGlow g : glows) {
                p.pushPose();
                for (int b : g.chain()) bones[b].translateAndRotate(p);
                if (g.faces() != null) { // see-through pixels: the glow follows the visible ones
                    if (behind) AuraGlow.write(p.last(), vertices, g, width, gui, color);
                    else for (FaceGlow face : g.faces()) face.write(p.last(), vertices, width, color);
                    p.popPose();
                    continue;
                }
                p.translate(g.center()[0] / 16.0F, g.center()[1] / 16.0F, g.center()[2] / 16.0F);
                HALF[0] = g.half()[0] / 16.0F;
                HALF[1] = g.half()[1] / 16.0F;
                HALF[2] = g.half()[2] / 16.0F;
                if (behind) AuraGlow.write(p.last(), vertices, HALF, width, gui, color);
                else BoxGlow.write(p.last(), vertices, HALF, width, color);
                p.popPose();
            }
        });
    }

    private static void drawModel(BakedCosmetic c, ResourceLocation texture, Glow glow, PoseStack pose,
                                  AnchorPoser poser, GeometrySink sink, float seconds, AnimationClip clip,
                                  float clipTime, int light, int overlay, boolean gui) {
        boolean emissive = glow != null && glow.emissive();
        RenderType type = emissive ? emissive(texture) : c.translucent() ? translucent(texture) : cutout(texture);
        int mainLight = emissive ? FULL_BRIGHT : light;
        List<CosmeticBaker.Piece> pieces = c.main().pieces();
        for (int i = 0; i < pieces.size(); i++) {
            CosmeticBaker.Piece piece = pieces.get(i);
            pose.pushPose();
            if (poser.apply(pose, piece.anchor())) {
                ModelPart root = piece.root();
                List<CosmeticBaker.FaceQuads> faces = piece.faces();
                ModelPart[] bones = c.main().bones();
                BiConsumer<PoseStack, VertexConsumer> body = (p, vertices) -> {
                    CosmeticAnimator.pose(c, clip, clipTime);
                    root.render(p, vertices, mainLight, overlay);
                    for (CosmeticBaker.FaceQuads f : faces) drawFaces(f, bones, p, vertices, mainLight, overlay);
                };
                if (emissive) drawEmissive(sink, pose, type, c.translucent(), gui, body);
                else sink.draw(pose, type, body);
                if (glow != null && glow.bloom() > 0) {
                    drawCubeGlows(c, clip, clipTime, piece, pose, sink, GLOW_SOFT, (float) glow.radius() / 16.0F,
                        glowColor(glow, seconds, glow.bloom() * CUBE_BLOOM), false, gui);
                }
            }
            pose.popPose();
        }
    }

    /** Writes one corner; {@code color} is ARGB. */
    static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, int color, float u,
                       float v, int overlay, int light, float nx, float ny, float nz) {
        //? if >=1.21 {
        vertices.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(overlay).setLight(light)
            .setNormal(pose, nx, ny, nz);
        //?} else {
        /*vertices.vertex(pose.pose(), x, y, z).color(color).uv(u, v).overlayCoords(overlay).uv2(light)
            .normal(pose.normal(), nx, ny, nz).endVertex();
        *///?}
    }

    /** Applies {@code m} to the pose, normals included. */
    static void transform(PoseStack pose, org.joml.Matrix4f m) {
        //? if >=1.20.5 {
        pose.mulPose(m);
        //?} else {
        /*pose.mulPoseMatrix(m);
        pose.last().normal().mul(m.normal(new org.joml.Matrix3f()));
        *///?}
    }

    /** The part that holds the whole player: vanilla never moves it, animation packs may. */
    private static ModelPart root(PlayerModel model) {
        //? if >=1.21.2 {
        return model.root();
        //?} else
        /*return NO_ROOT;*/
    }

    //? if <1.21.2
    /*private static final ModelPart NO_ROOT = new ModelPart(List.of(), Map.of());*/

    /** Draws per-face-UV cubes (see {@link CosmeticBaker.FaceQuads}) at their animated bone. */
    private static void drawFaces(CosmeticBaker.FaceQuads f, ModelPart[] bones, PoseStack p, VertexConsumer vertices,
                                  int light, int overlay) {
        p.pushPose();
        for (int b : f.chain()) {
            if (!bones[b].visible) {
                p.popPose();
                return;
            }
            bones[b].translateAndRotate(p);
        }
        PoseStack.Pose pose = p.last();
        float[] d = f.data();
        for (int i = 0; i + CosmeticBaker.FaceQuads.FACE_FLOATS <= d.length; i += CosmeticBaker.FaceQuads.FACE_FLOATS) {
            float nx = d[i + 20];
            float ny = d[i + 21];
            float nz = d[i + 22];
            for (int k = 0; k < 4; k++) {
                int o = i + k * 5;
                vertex(vertices, pose, d[o], d[o + 1], d[o + 2], -1, d[o + 3], d[o + 4], overlay, light, nx, ny, nz);
            }
        }
        p.popPose();
    }

    private static void drawAura(Map<Anchor, AuraModel.Shells> shells, Aura aura, Glow glow, PoseStack pose,
                                 AnchorPoser poser, GeometrySink sink, float seconds, boolean gui, boolean silhouette) {
        int fill = glowColor(glow, seconds, aura.fill() * FILL_FACTOR);
        int bloom = glowColor(glow, seconds, glow.bloom());
        int rim = glowColor(glow, seconds, aura.outlineStrength());
        float bloomWidth = (float) glow.radius() / 16.0F;
        float rimWidth = (float) aura.outline() / 16.0F;
        for (Anchor anchor : Anchor.values()) {
            AuraModel.Shells s = shells.get(anchor);
            if (s == null) continue; // the fixed anchor has no body shell
            pose.pushPose();
            if (poser.apply(pose, anchor)) {
                AuraModel.Box b = s.box();
                pose.translate(b.cx() / 16.0F, b.cy() / 16.0F, b.cz() / 16.0F);
                if (silhouette) drawPart(sink, pose, cutout(WHITE), s.base(), SILHOUETTE);
                if (aura.fill() > 0 && !ShadowPass.active()) drawPart(sink, pose, additive(), s.fill(), fill);
                float[] half = s.half();
                // Smooth glow behind the part: the wide bloom, then the brighter edge on top of it.
                if (glow.bloom() > 0) {
                    glow(sink, pose, GLOW_SOFT, gui, (p, v) -> AuraGlow.write(p.last(), v, half, bloomWidth, gui, bloom));
                }
                if (aura.outline() > 0 && aura.outlineStrength() > 0) {
                    glow(sink, pose, GLOW_RIM, gui, (p, v) -> AuraGlow.write(p.last(), v, half, rimWidth, gui, rim));
                }
            }
            pose.popPose();
        }
    }

    private static void drawPart(GeometrySink sink, PoseStack pose, RenderType type, ModelPart part, int color) {
        //? if >=1.21 {
        sink.draw(pose, type, (p, vertices) -> part.render(p, vertices, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color));
        //?} else {
        /*sink.draw(pose, type, (p, vertices) -> part.render(p, vertices, FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
            (color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F, (color >>> 24) / 255.0F));
        *///?}
    }

    /** Glow colour at {@code seconds}, with the breathing pulse and {@code strength} as its opacity. */
    private static int glowColor(Glow glow, float seconds, double strength) {
        double f = Math.max(0, Math.min(1, strength * glow.pulseAt(seconds)));
        return (int) Math.round(f * 255) << 24 | glow.colorAt(seconds);
    }

    /** Draws the cosmetic alone with its idle animation at {@code seconds}, pieces laid out like on a player. */
    public static void drawIdle(BakedCosmetic c, WornColors color, PoseStack pose, GeometrySink sink, float seconds,
                                int light, int overlay) {
        var anchor = c.definition().anchor();
        Worn w = Worn.preview(c, color, seconds);
        draw(c, color, pose, (p, part) -> {
            float[] o = CosmeticBaker.restOffset(part, anchor);
            p.translate(o[0] / 16.0F, o[1] / 16.0F, o[2] / 16.0F);
            return true;
        }, sink, seconds, w.clip(), w.clipTime(), light, overlay, false, true, true);
        drawLate();
    }

    /** Draws everything worn on the body parts of a posed {@code model} in a menu (idle animation, looping). */
    public static void drawOnModel(PlayerModel model, List<Worn> worn, PoseStack pose, GeometrySink sink,
                                   float seconds, int light, int overlay) {
        List<Worn> previews = new java.util.ArrayList<>(worn.size());
        for (Worn w : worn) previews.add(Worn.preview(w.cosmetic(), w.color(), seconds));
        drawWorn(previews, pose, onModel(model), sink, seconds, light, overlay, slimArms(model), true);
    }

    /** Entity render type with smooth transparency (skins, translucent cosmetics). */
    public static RenderType translucent(ResourceLocation texture) {
        //? if >=1.21.11 {
        /*return net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucent(texture);
        *///?} else {
        return RenderType.entityTranslucent(texture);
        //?}
    }

    /** Entity render type with on/off transparency, both faces drawn. */
    public static RenderType cutout(ResourceLocation texture) {
        //? if >=26.1 {
        /*return net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(texture);
        *///?} else if >=1.21.11 {
        /*return net.minecraft.client.renderer.rendertype.RenderTypes.entityCutoutNoCull(texture);
        *///?} else {
        return RenderType.entityCutoutNoCull(texture);
        //?}
    }

    /** Full brightness, recognised as emissive by shader packs. */
    private static RenderType emissive(ResourceLocation texture) {
        //? if >=1.21.11 {
        /*RenderType type = net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(texture);
        *///?} else {
        RenderType type = RenderType.entityTranslucentEmissive(texture);
        //?}
        //? if >=1.21.9 {
        /*EMISSIVE.add(type);
        *///?}
        return type;
    }

    //? if >=1.21.9 {
    /*private static final java.util.Set<RenderType> EMISSIVE = new java.util.HashSet<>(); // render thread only

    // Where to submit geometry of this type. Emissive cosmetics write no depth, and Minecraft draws the see-through
    // types of one order in a random order (a hash map that changes on every start), so their own glow or an aura
    // could be painted over them. One order later, they are always drawn on top of the glows.
    public static net.minecraft.client.renderer.OrderedSubmitNodeCollector inOrder(
            net.minecraft.client.renderer.SubmitNodeCollector collector, RenderType type) {
        return EMISSIVE.contains(type) ? collector.order(1) : collector;
    }
    *///?}

    /**
     * See-through light at full brightness for bloom and aura light. It must NOT write depth: these layers surround
     * other geometry (the cosmetic, clothing, the body), and with depth writes whatever happened to be drawn after
     * them would be hidden inside.
     */
    private static RenderType additive() {
        if (additive == null) {
            //? if >=1.21.11 {
            /*additive = net.minecraft.client.renderer.rendertype.RenderTypes.eyes(WHITE);
            *///?} else if <1.21.2 {
            /*additive = com.heytozzz.htzcosmetics.client.legacy.LegacyRenderTypes.glow(WHITE);
            *///?} else {
            additive = RenderType.eyes(WHITE);
            //?}
        }
        return additive;
    }

    /** See-through, full brightness, no depth writes, textured with a soft glow (for the aura's glow panels). */
    /**
     * Draws a glow: right away in menus, or (in the world) kept by {@link GlowQueue} and drawn after see-through
     * blocks. Either way it is worked out now, at the current pose.
     */
    private static void glow(GeometrySink sink, PoseStack pose, ResourceLocation texture, boolean gui,
                             BiConsumer<PoseStack, GlowQueue.Out> body) {
        if (ShadowPass.active()) return;
        if (gui || glowsRightAway) {
            sink.draw(pose, glowPanel(texture), (p, v) -> body.accept(p, GlowQueue.Out.of(v)));
            return;
        }
        PoseStack p = new PoseStack();
        p.last().pose().set(pose.last().pose());
        p.last().normal().set(pose.last().normal());
        body.accept(p, GlowQueue.capture(texture));
    }

    private static boolean glowsRightAway;

    /** Emissive models of what is being drawn now: they wait until its glows are drawn (render thread only). */
    private static final List<Runnable> LATE = new java.util.ArrayList<>();

    /**
     * Draws an emissive model on top of the glows. It writes no depth, so a glow drawn after it would be painted
     * over it. In the world, where glows may wait for the see-through blocks, it is drawn now (so it shows behind
     * water) and once more after them; a see-through model is not repeated, it would become more solid.
     */
    private static void drawEmissive(GeometrySink sink, PoseStack pose, RenderType type, boolean translucent, boolean gui,
                                     BiConsumer<PoseStack, VertexConsumer> body) {
        PoseStack p = new PoseStack();
        p.last().pose().set(pose.last().pose());
        p.last().normal().set(pose.last().normal());
        LATE.add(() -> sink.draw(p, type, body));
        if (!gui && !glowsRightAway && !translucent && !ShadowPass.active()) GlowQueue.after(p, type, body);
    }

    private static void drawLate() {
        for (Runnable r : LATE) r.run();
        LATE.clear();
    }

    /** For loaders without an event after see-through blocks: world glows are drawn with the player. */
    public static void drawGlowsRightAway() {
        glowsRightAway = true;
    }

    /** Called once per frame after see-through blocks: draws the glows kept by {@link GlowQueue}. */
    public static void flushGlows(GeometrySink sink) {
        GlowQueue.flush(CosmeticRenderUtil::glowPanel, sink);
    }

    private static RenderType glowPanel(ResourceLocation texture) {
        boolean soft = texture == GLOW_SOFT;
        RenderType cached = soft ? glowSoft : glowRim;
        if (cached == null) {
            //? if >=1.21.11 {
            /*cached = net.minecraft.client.renderer.rendertype.RenderTypes.eyes(texture);
            *///?} else if <1.21.2 {
            /*cached = com.heytozzz.htzcosmetics.client.legacy.LegacyRenderTypes.glow(texture);
            *///?} else {
            cached = RenderType.eyes(texture);
            //?}
            if (soft) glowSoft = cached;
            else glowRim = cached;
        }
        return cached;
    }
}
