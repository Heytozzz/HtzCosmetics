package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.Emotes;
import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The emote wheel: a ring cut in eight, each part with your player doing that emote in the colour of its rarity. The
 * part you point at lights up and comes out, and the middle shows that emote big, with its name. Click it, or press
 * its number, to play it; the middle stops the emote you are playing. The wheel has several pages (mouse wheel, arrow
 * keys or the buttons at the top), and a switch for the emotes' objects. The game keeps running.
 */
public final class EmoteWheelScreen extends Screen {
    private static final int HOTBAR = 23; // the wheel stays above it
    private static final int BAR_Y = 6;
    private static final int SAVED_Y = BAR_Y + EmoteRing.BAR_H + 4;

    private static int page; // stays on the last one used

    private int hovered = -2; // slot on this page index, -1 = middle (stop), -2 = nothing
    private final EmoteRing ring = new EmoteRing();
    private java.util.function.Supplier<GuiCompat.SkinInfo> skin;
    private net.minecraft.client.model.PlayerModel wideModel;
    private net.minecraft.client.model.PlayerModel slimModel;

    public EmoteWheelScreen() {
        super(Component.translatable("htzcosmetics.wheel.title"));
    }

    @Override
    protected void init() {
        ring.place(width, height - HOTBAR);
        // The same player model and skin as the wardrobe's preview.
        skin = GuiCompat.accountSkin(minecraft);
        var models = minecraft.getEntityModels();
        wideModel = new net.minecraft.client.model.PlayerModel(
            models.bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER), false);
        slimModel = new net.minecraft.client.model.PlayerModel(
            models.bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER_SLIM), true);
    }

    /** Centre of a slot on screen (-1 = the middle), for the game test. */
    public int[] slotPosition(int slot) {
        return ring.slotPosition(slot);
    }

    /** The emotes on page {@code page} of the wheel (null = empty). */
    static List<CosmeticDefinition> slots(int page) {
        List<String> wheel = Emotes.wheel();
        List<CosmeticDefinition> slots = new ArrayList<>();
        for (int i = 0; i < Limits.EMOTE_SLOTS; i++) {
            String id = wheel.get(page * Limits.EMOTE_SLOTS + i);
            slots.add(id.isEmpty() ? null : CosmeticLibrary.get().definition(id));
        }
        return slots;
    }

    @Override
    //? if >=26.4 {
    /*public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
    *///?} else {
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    //?}
        //? if <1.21.6
        /*com.heytozzz.htzcosmetics.client.legacy.LegacyGui.background(this, g);*/
        hovered = onBar(mouseX, mouseY) ? -2 : ring.slotAt(mouseX, mouseY);
        String lang = Minecraft.getInstance().getLanguageManager().getSelected();
        var playerSkin = skin == null ? null : skin.get();
        List<CosmeticDefinition> slots = slots(page);

        // The middle: the emote pointed at; on the middle itself, the one you are playing (to stop it) or yourself.
        Emotes.Playing playing = Emotes.current(ClientState.self());
        CosmeticDefinition shown = hovered >= 0 ? slots.get(hovered)
            : playing != null ? CosmeticLibrary.get().definition(playing.id()) : null;
        int accent = hovered == -1 ? CosmeticsScreen.ACCENT
            : shown == null ? CosmeticsScreen.PANEL_EDGE : CosmeticsScreen.rarityColor(shown.rarity());
        ring.draw(g, slots, hovered, -1, shown, accent, hovered >= 0 && shown == null,
            playerSkin == null ? null : new EmoteRing.Player(playerSkin.slim() ? slimModel : wideModel, playerSkin),
            width, height, font);
        if (hovered >= 0 && shown == null) {
            ring.drawText(g, font, Component.translatable("htzcosmetics.wheel.empty_slot").getString(),
                CosmeticsScreen.TEXT_FAINT);
        } else if (hovered >= 0) {
            ring.drawTexts(g, font, shown.displayName(lang), CosmeticsScreen.TEXT,
                CosmeticsScreen.rarityName(shown.rarity()).getString(), CosmeticsScreen.rarityColor(shown.rarity()));
        } else {
            ring.drawTexts(g, font,
                Component.translatable(playing != null ? "htzcosmetics.wheel.stop" : "htzcosmetics.wheel.close").getString(),
                hovered == -1 ? CosmeticsScreen.TEXT : CosmeticsScreen.TEXT_DIM, null, 0);
        }

        // Around it: the emotes' objects on or off, the pages, and what the mouse and the keys do.
        EmoteRing.button(g, font, propsLabel(), 8, BAR_Y,
            onProps(mouseX, mouseY) ? CosmeticsScreen.ACCENT : CosmeticsScreen.TEXT);
        EmoteRing.drawPages(g, font, width - 8, BAR_Y, page, mouseX, mouseY);
        EmoteRing.button(g, font, savedLabel(), width - 8 - EmoteRing.buttonWidth(font, savedLabel()), SAVED_Y,
            onSaved(mouseX, mouseY) ? CosmeticsScreen.ACCENT : CosmeticsScreen.TEXT);
        int room = ring.left() - 12;
        if (room >= 50) {
            Component hint = Emotes.wheel().stream().allMatch(String::isEmpty)
                ? Component.translatable("htzcosmetics.wheel.no_emotes")
                : Component.translatable("htzcosmetics.wheel.hint", minecraft.options.keyShift.getTranslatedKeyMessage());
            EmoteRing.paragraphs(g, font, hint.getString(), 8, BAR_Y + EmoteRing.BAR_H + 8, room, CosmeticsScreen.TEXT_DIM);
        }
    }

    @Override
    //? if >=26.4 {
    /*public void extractBackground(GuiGraphicsExtractor g) {
    *///?} else if <1.20.2 {
    /*public void renderBackground(GuiGraphics g) {
    *///?} else {
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    //?}
        g.fill(0, 0, width, height, 0x70000000); // keep the world visible: no blur
    }

    private static String propsLabel() {
        return Component.translatable("htzcosmetics.wheel.props",
            Component.translatable(ClientState.config().showEmoteProps ? "options.on" : "options.off")).getString();
    }

    private boolean onProps(double mx, double my) {
        return mx >= 8 && mx < 8 + EmoteRing.buttonWidth(font, propsLabel()) && my >= BAR_Y && my < BAR_Y + EmoteRing.BAR_H;
    }

    private static String savedLabel() {
        return Component.translatable("htzcosmetics.pages.button").getString();
    }

    private boolean onSaved(double mx, double my) {
        return mx >= width - 8 - EmoteRing.buttonWidth(font, savedLabel()) && mx < width - 8 && my >= SAVED_Y
            && my < SAVED_Y + EmoteRing.BAR_H;
    }

    /** Opens the saved pages, to keep this one or put another here. */
    public void openSavedPages() {
        minecraft.setScreen(new EmotePagesScreen(this, page, to -> page = to));
    }

    private boolean onBar(double mx, double my) {
        return onProps(mx, my) || onSaved(mx, my) || EmoteRing.pageAt(width - 8, BAR_Y, page, mx, my) >= 0;
    }

    /** Shows another page ({@code by} pages further; after the last comes the first). */
    public void turnPage(int by) {
        page = Math.floorMod(page + by, Limits.EMOTE_PAGES);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) turnPage(scrollY < 0 ? 1 : -1);
        return true;
    }

    /** Plays the emote in {@code slot} of this page (-1 stops yours) and closes the wheel. */
    public void choose(int slot) {
        if (slot == -1) {
            Emotes.stopOwn();
        } else if (slot >= 0 && slot < Limits.EMOTE_SLOTS) {
            String id = Emotes.wheel().get(page * Limits.EMOTE_SLOTS + slot);
            if (id.isEmpty()) return; // empty slot: keep the wheel open
            Emotes.play(id);
        }
        onClose();
    }

    private boolean onClick(double mx, double my, int button) {
        if (button != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
        int target = EmoteRing.pageAt(width - 8, BAR_Y, page, mx, my);
        if (target >= 0) {
            page = target;
        } else if (onSaved(mx, my)) {
            openSavedPages();
        } else if (onProps(mx, my)) {
            ClientState.config().showEmoteProps = !ClientState.config().showEmoteProps;
            ClientState.saveConfig();
        } else {
            choose(ring.slotAt(mx, my));
        }
        return true;
    }

    private boolean onKey(int keyCode) {
        // Named constant: key numbers differ between versions (26.3 uses SDL numbering).
        int number = keyCode - com.mojang.blaze3d.platform.InputConstants.KEY_1; // 1..8
        if (number >= 0 && number < Limits.EMOTE_SLOTS) {
            choose(number);
            return true;
        }
        if (keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT
            || keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT) {
            turnPage(keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT ? -1 : 1);
            return true;
        }
        if (keyCode == KeyBindings.emoteWheelKey.getAsInt()) { // the wheel key closes it again
            onClose();
            return true;
        }
        return false;
    }

    //? if >=1.21.9 {
    /*@Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (onClick(event.x(), event.y(), event.button())) return true;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (onKey(event.key())) return true;
        return super.keyPressed(event);
    }
    *///?} else {
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (onClick(mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (onKey(keyCode)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    //?}

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
