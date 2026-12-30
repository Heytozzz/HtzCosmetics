package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.render.BakedCosmetic;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;

import java.util.ArrayList;
import java.util.List;

/**
 * One page of the emote wheel, drawn as a ring cut in eight around a disc: used to play emotes
 * ({@link EmoteWheelScreen}) and to put them in the wheel (the wardrobe). Each part shows your player doing its emote,
 * in the colour of its rarity; the part pointed at lights up and comes out.
 */
final class EmoteRing {
    /** How far the part pointed at comes out, compared with the ring's radius. */
    private static final float POP = 0.04F;
    private static final int DARK = 0xFF171A22;
    private static final int BAR = 0xC0171A22;
    static final int BAR_H = 14;
    private static final int PAGES_W = 16 * 2 + 14 + 8 * (Limits.EMOTE_PAGES - 1);

    /** The player to draw. */
    record Player(PlayerModel model, GuiCompat.SkinInfo skin) {
    }

    private final float[] lit = new float[Limits.EMOTE_SLOTS]; // 0..1, how far each part has come out
    private long lastFrame;
    private WheelShapes shapes;
    private float centerX;
    private float centerY;

    /** Puts the ring in the middle of a {@code width} x {@code height} area at the top left, as big as fits. */
    void place(int width, int height) {
        // Leaving room for the part that comes out.
        float room = Math.min(height / 2.0F, width / 2.0F) - 1;
        shapes = WheelShapes.of(Math.max(60, Math.min(190, room / (1 + POP))));
        centerX = width / 2.0F;
        centerY = Math.max(0, height) / 2.0F;
    }

    /** Free space at the left of the ring. */
    int left() {
        return Math.round(centerX - shapes.outer);
    }

    private static double angle(int slot) {
        return Math.toRadians(-90 + 360.0 * slot / Limits.EMOTE_SLOTS);
    }

    /** The slot in the direction of (mx, my) from the middle, at any distance; -1 = the middle. */
    int slotAt(double mx, double my) {
        double dx = mx - centerX;
        double dy = my - centerY;
        if (Math.hypot(dx, dy) < (shapes.disc + shapes.inner) / 2) return -1;
        double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90 + 180.0 / Limits.EMOTE_SLOTS;
        angle = ((angle % 360) + 360) % 360;
        return (int) (angle / (360.0 / Limits.EMOTE_SLOTS));
    }

    /** True if (mx, my) is on the ring or its middle, not outside. */
    boolean contains(double mx, double my) {
        return Math.hypot(mx - centerX, my - centerY) <= shapes.outer * (1 + POP);
    }

    /** Centre of a slot on screen (-1 = the middle). */
    int[] slotPosition(int slot) {
        double r = slot < 0 ? 0 : (shapes.inner + shapes.outer) / 2;
        return new int[]{(int) Math.round(centerX + Math.cos(angle(slot)) * r),
            (int) Math.round(centerY + Math.sin(angle(slot)) * r)};
    }

    static int alpha(int color, float alpha) {
        return Math.round(255 * Math.max(0, Math.min(1, alpha))) << 24 | color & 0xFFFFFF;
    }

    /**
     * Draws the ring and its middle, without the middle's texts.
     *
     * @param slots    the emote of each slot (null = empty)
     * @param hovered  the slot pointed at, or below 0
     * @param marked   a slot with a golden edge, or below 0
     * @param inMiddle the emote of the player in the middle; null = standing
     * @param accent   colour of the middle's edge
     * @param empty    true to leave the middle without a player
     */
    void draw(GuiGraphics g, List<CosmeticDefinition> slots, int hovered, int marked, CosmeticDefinition inMiddle,
              int accent, boolean empty, Player player, int width, int height, Font font) {
        long now = System.nanoTime();
        float step = lastFrame == 0 ? 0 : 1 - (float) Math.exp(-(now - lastFrame) / 1e9 * 16);
        lastFrame = now;
        float seconds = (System.currentTimeMillis() % 3_600_000L) / 1000.0F;
        List<OutfitsRenderState.Thumb> players = new ArrayList<>();
        float radius = shapes.outer;

        for (int i = 0; i < Limits.EMOTE_SLOTS; i++) {
            lit[i] += ((i == hovered ? 1 : 0) - lit[i]) * step;
            CosmeticDefinition def = slots.get(i);
            float on = def == null ? lit[i] * 0.3F : lit[i];
            int color = def == null ? CosmeticsScreen.TEXT_FAINT : CosmeticsScreen.rarityColor(def.rarity());
            float x = centerX + (float) Math.cos(angle(i)) * on * radius * POP;
            float y = centerY + (float) Math.sin(angle(i)) * on * radius * POP;
            shapes.sector(g, i, x, y, alpha(CosmeticsScreen.mix(DARK, color, 0.05F + 0.2F * on), 0.88F),
                alpha(color, 0.16F + 0.34F * on),
                i == marked ? CosmeticsScreen.ACCENT : alpha(color, 0.55F + 0.45F * on));
            if (def != null && player != null && CosmeticLibrary.get().baked(def.id()) != null) {
                float r = radius * 0.7F;
                players.add(thumb(player, def, x + (float) Math.cos(angle(i)) * r, y + (float) Math.sin(angle(i)) * r,
                    radius * (0.38F + 0.04F * on), 25 + (i == hovered ? (float) Math.sin(seconds * 2) * 35 : 0)));
            }
        }
        shapes.middle(g, centerX, centerY, alpha(DARK, 0.92F),
            inMiddle == null ? 0 : alpha(CosmeticsScreen.rarityColor(inMiddle.rarity()), 0.4F), accent);
        if (player != null && !empty) {
            players.add(thumb(player, inMiddle, centerX, centerY - shapes.disc * 0.24F, shapes.disc * 1.15F,
                25 + (float) Math.sin(seconds * 0.8) * 20));
        }
        if (!players.isEmpty()) {
            g.nextStratum();
            g.guiRenderState.submitPicturesInPictureState(OutfitsRenderState.of(players, seconds, 0, 0, width, height,
                g.scissorStack.peek()));
            g.nextStratum();
        }
        for (int i = 0; i < Limits.EMOTE_SLOTS; i++) { // over the players
            double corner = angle(i) - Math.toRadians(15);
            double out = radius * (0.91 + lit[i] * POP);
            g.drawString(font, Integer.toString(i + 1), (int) Math.round(centerX + Math.cos(corner) * out) - 3,
                (int) Math.round(centerY + Math.sin(corner) * out) - 4,
                alpha(CosmeticsScreen.TEXT, 0.55F + 0.45F * lit[i]), true);
        }
    }

    /** The player doing {@code def} (null = standing), with the body centred at (x, y). */
    static OutfitsRenderState.Thumb thumb(Player player, CosmeticDefinition def, float x, float y, float size,
                                                  float yaw) {
        BakedCosmetic emote = def == null ? null : CosmeticLibrary.get().baked(def.id());
        EmoteFraming framing = EmoteFraming.of(emote, player.model());
        float pixel = size * framing.zoom() * 0.8F / 34; // GUI pixels per model pixel
        return new OutfitsRenderState.Thumb(player.model(), player.skin().texture(),
            emote == null ? List.of() : List.of(new CosmeticRenderUtil.Worn(emote, null, null, 0)), Math.round(x),
            Math.round(y - (framing.down() + OutfitsRenderer.MIDDLE_DOWN) * pixel), Math.round(OutfitsRenderer.SHOWN * pixel), yaw);
    }

    /** The two lines under the player in the middle; {@code second} may be null. */
    void drawTexts(GuiGraphics g, Font font, String first, int firstColor, String second, int secondColor) {
        int y = Math.round(centerY + shapes.disc * 0.36F);
        line(g, font, first, second == null ? y + 5 : y, firstColor);
        if (second != null) line(g, font, second, y + 11, secondColor);
    }

    /** One line in the middle of the disc. */
    void drawText(GuiGraphics g, Font font, String text, int color) {
        line(g, font, text, Math.round(centerY) - 4, color);
    }

    /** A line in the disc, made smaller if it is too long for the disc at that height. */
    private void line(GuiGraphics g, Font font, String text, int y, int color) {
        double far = Math.max(Math.abs(y - centerY), Math.abs(y + 8 - centerY));
        float room = 2 * (float) Math.sqrt(Math.max(0, shapes.disc * shapes.disc - far * far)) - 5;
        float size = Math.min(1, room / font.width(text));
        var pose = g.pose();
        pose.pushMatrix();
        //? if >=1.21.6 {
        pose.translate(centerX, y + 4);
        pose.scale(size, size);
        //?} else {
        /*pose.translate(centerX, y + 4, 0);
        pose.scale(size, size, 1);
        *///?}
        g.drawString(font, text, -font.width(text) / 2, -4, color, true);
        pose.popMatrix();
    }

    /** A plus sign in an empty slot. */
    void drawPlus(GuiGraphics g, int slot, int color) {
        int[] c = slotPosition(slot);
        g.fill(c[0] - 4, c[1] - 1, c[0] + 5, c[1] + 1, color);
        g.fill(c[0] - 1, c[1] - 5, c[0] + 1, c[1] - 1, color);
        g.fill(c[0] - 1, c[1] + 1, c[0] + 1, c[1] + 5, color);
    }

    // ------------------------------------------------------------------ around the ring

    /** Text in lines of at most {@code room} pixels; a new line of the text leaves a gap. @return y below it */
    static int paragraphs(GuiGraphics g, Font font, String text, int x, int y, int room, int color) {
        for (String paragraph : text.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                if (!line.isEmpty() && font.width(line + " " + word) > room) {
                    g.drawString(font, line.toString(), x, y, color, true);
                    y += 10;
                    line.setLength(0);
                }
                line.append(line.isEmpty() ? "" : " ").append(word);
            }
            g.drawString(font, line.toString(), x, y, color, true);
            y += 14;
        }
        return y;
    }

    /** A button with round ends, {@link #buttonWidth} wide and {@link #BAR_H} high. */
    static void button(GuiGraphics g, Font font, String text, int x, int y, int color) {
        pill(g, x, y, buttonWidth(font, text), BAR_H, BAR);
        g.drawString(font, text, x + 7, y + 3, color, false);
    }

    static int buttonWidth(Font font, String text) {
        return font.width(text) + 14;
    }

    /** Pages of the wheel: "<", a dot per page (long = the current one) and ">", ending at {@code right}. */
    static void drawPages(GuiGraphics g, Font font, int right, int y, int page, double mx, double my) {
        int x = right - PAGES_W;
        int pointed = partAt(right, y, page, mx, my);
        pill(g, x, y, PAGES_W, BAR_H, BAR);
        g.drawString(font, "<", x + 6, y + 3, pointed == 0 ? CosmeticsScreen.ACCENT : CosmeticsScreen.TEXT, false);
        x += 16;
        for (int i = 0; i < Limits.EMOTE_PAGES; i++) {
            int w = i == page ? 14 : 8;
            pill(g, x + 2, y + 5, w - 4, 4,
                pointed == i + 1 ? CosmeticsScreen.ACCENT : i == page ? CosmeticsScreen.TEXT : 0x80FFFFFF);
            x += w;
        }
        g.drawString(font, ">", x + 6, y + 3,
            pointed == Limits.EMOTE_PAGES + 1 ? CosmeticsScreen.ACCENT : CosmeticsScreen.TEXT, false);
    }

    /** The page that a click at (mx, my) on {@link #drawPages} goes to, or -1 if it is not there. */
    static int pageAt(int right, int y, int page, double mx, double my) {
        int part = partAt(right, y, page, mx, my);
        if (part == 0) return Math.floorMod(page - 1, Limits.EMOTE_PAGES);
        if (part == Limits.EMOTE_PAGES + 1) return Math.floorMod(page + 1, Limits.EMOTE_PAGES);
        return part < 0 ? -1 : part - 1;
    }

    /** 0 = "<", 1.. = the dots, then ">"; -1 = outside. */
    private static int partAt(int right, int y, int page, double mx, double my) {
        double x = mx - (right - PAGES_W);
        if (x < 0 || x >= PAGES_W || my < y || my >= y + BAR_H) return -1;
        if (x < 16) return 0;
        x -= 16;
        for (int i = 0; i < Limits.EMOTE_PAGES; i++) {
            int w = i == page ? 14 : 8;
            if (x < w) return i + 1;
            x -= w;
        }
        return Limits.EMOTE_PAGES + 1;
    }

    /** A rectangle with round ends. */
    private static void pill(GuiGraphics g, int x, int y, int w, int h, int color) {
        float r = h / 2.0F;
        for (int row = 0; row < h; row++) {
            float d = row + 0.5F - r;
            int inset = Math.round(r - (float) Math.sqrt(r * r - d * d));
            g.fill(x + inset, y + row, x + w - inset, y + row + 1, color);
        }
    }
}
