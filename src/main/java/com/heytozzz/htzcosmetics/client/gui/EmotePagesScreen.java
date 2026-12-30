package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.Emotes;
import com.heytozzz.htzcosmetics.client.Presets;
import com.heytozzz.htzcosmetics.core.config.EmotePage;
import com.heytozzz.htzcosmetics.core.config.Outfit;
import com.heytozzz.htzcosmetics.core.config.ShareCode;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Saved pages of the emote wheel, like the saved sets of cosmetics: keep the page you see, put a saved one on it, and
 * copy or paste a page's code. Opened from the wheel and from the wardrobe.
 */
public final class EmotePagesScreen extends Screen {
    private record Region(int x, int y, int w, int h, Runnable action, String key) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int ROW_H = 62;
    private static final int NEW_PAGE = -2;

    private final Screen parent;
    private final IntConsumer onPage;
    private final List<Region> regions = new ArrayList<>();
    /** The page of the wheel that is saved and replaced. */
    private int page;
    private int scroll;
    /** Which saved page is being named, {@link #NEW_PAGE}, or -1. */
    private int naming = -1;
    private int confirmDelete = -1;
    private EditBox nameBox;
    private Supplier<GuiCompat.SkinInfo> skin;
    private PlayerModel wide;
    private PlayerModel slim;
    private Component notice;
    private long noticeUntil;
    /** The wheel before the last replaced page. */
    private List<String> before;
    private int beforePage;
    private int right, top; // where the wheel's page buttons are

    /** @param onPage told when another page of the wheel is chosen here */
    public EmotePagesScreen(Screen parent, int page, IntConsumer onPage) {
        super(Component.translatable("htzcosmetics.pages.button"));
        this.parent = parent;
        this.page = page;
        this.onPage = onPage;
    }

    @Override
    protected void init() {
        skin = GuiCompat.accountSkin(minecraft);
        wide = new PlayerModel(minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel(minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
        String typed = nameBox == null ? "" : nameBox.getValue();
        nameBox = new EditBox(font, 0, 0, 100, 14, Component.translatable("htzcosmetics.pages.name"));
        nameBox.setMaxLength(Outfit.MAX_NAME);
        nameBox.setValue(typed);
        nameBox.setVisible(naming != -1);
        addWidget(nameBox);
    }

    private void tell(Component text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 5000;
    }

    // ------------------------------------------------------------------ what the buttons do

    private void showPage(int to) {
        page = to;
        onPage.accept(to);
    }

    private void use(List<String> slots, Component done) {
        before = Emotes.page(page);
        beforePage = page;
        Emotes.setPage(page, slots);
        tell(done);
    }

    private void undo() {
        Emotes.setPage(beforePage, before);
        before = null;
        showPage(beforePage);
        notice = null;
    }

    private void copyCode() {
        minecraft.keyboardHandler.setClipboard(ShareCode.encodeEmotes(Emotes.page(page)));
        tell(Component.translatable("htzcosmetics.share.copied"));
    }

    private void pasteCode() {
        List<String> ids = new ArrayList<>();
        for (CosmeticDefinition def : CosmeticLibrary.get().available()) if (def.category().isEmote()) ids.add(def.id());
        ShareCode.Decoded code = ShareCode.decodeEmotes(minecraft.keyboardHandler.getClipboard(), ids);
        if (code == null) tell(Component.translatable("htzcosmetics.pages.no_code"));
        else if (new EmotePage("-", code.entries()).size() == 0) tell(Component.translatable("htzcosmetics.share.nothing"));
        else use(code.entries(), code.unknown() == 0 ? Component.translatable("htzcosmetics.pages.pasted", page + 1)
            : Component.translatable("htzcosmetics.share.worn_missing", code.unknown()));
    }

    private void startNaming(int index, String initial) {
        naming = index;
        confirmDelete = -1;
        nameBox.setValue(initial);
        nameBox.setVisible(true);
        setFocused(nameBox);
        nameBox.setFocused(true);
    }

    private void stopNaming() {
        naming = -1;
        nameBox.setVisible(false);
        nameBox.setFocused(false);
        if (getFocused() == nameBox) setFocused(null);
    }

    private void confirmName() {
        String text = nameBox.getValue();
        boolean created = naming == NEW_PAGE;
        if (!(created ? Presets.saveEmotePage(text, Emotes.page(page)) : Presets.renameEmotePage(naming, text))) return;
        if (created) {
            tell(Component.translatable("htzcosmetics.pages.saved", Outfit.cleanName(text)));
            scroll = Integer.MAX_VALUE; // show the new one at the bottom
        }
        stopNaming();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    //? if >=26.4 {
    /*public void extractRenderState(GuiGraphicsExtractor g) {
        int mx = g.mouseX();
        int my = g.mouseY();
        float partialTick = g.partialTicks();
    *///?} else {
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
    //?}
        //? if <1.21.6
        /*com.heytozzz.htzcosmetics.client.legacy.LegacyGui.background(this, g);*/
        regions.clear();
        List<EmotePage> pages = Presets.emotePages();
        List<String> now = Emotes.page(page);
        boolean empty = now.stream().allMatch(String::isEmpty);
        int w = Math.min(400, width - 12);
        int listH = Math.min(Math.max(ROW_H, height - 76), Math.max(1, pages.size()) * ROW_H);
        int h = 22 + 20 + 20 + listH + 6;
        int x = (width - w) / 2;
        int y = Math.max(2, (height - h) / 2);
        g.fill(x, y, x + w, y + h, CosmeticsScreen.PANEL);
        GuiCompat.outline(g, x, y, w, h, CosmeticsScreen.PANEL_EDGE);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CosmeticsScreen.CHIP);
        Component title = Component.translatable("htzcosmetics.pages.title", pages.size(), EmotePage.MAX_PAGES);
        g.drawString(font, title, x + 8, y + 6, CosmeticsScreen.TEXT, false);
        if (notice != null && System.currentTimeMillis() < noticeUntil) {
            int nx = x + 16 + font.width(title);
            CosmeticsScreen.marquee(g, font, notice.getString(), nx, y + 6, x + w - 20 - nx, CosmeticsScreen.ACCENT);
        }
        boolean closeHover = mx >= x + w - 16 && mx < x + w - 2 && my >= y + 2 && my < y + 18;
        g.drawString(font, "×", x + w - 13, y + 6, closeHover ? CosmeticsScreen.TEXT : CosmeticsScreen.TEXT_DIM, false);
        regions.add(new Region(x + w - 16, y + 2, 14, 16, this::onClose, "pages:close"));

        // Which page of the wheel: it is what is saved, and what a saved page replaces.
        right = x + w - 8;
        top = y + 25;
        EmoteRing.drawPages(g, font, right, top, page, mx, my);
        CosmeticsScreen.marquee(g, font, Component.translatable("htzcosmetics.pages.wheel_page", page + 1).getString(), x + 10,
            top + 3, w - 100, CosmeticsScreen.TEXT_DIM);

        int ty = y + 43;
        if (naming == NEW_PAGE) {
            drawNameField(g, x + 10, ty, w - 20, mx, my, partialTick);
        } else {
            boolean full = pages.size() >= EmotePage.MAX_PAGES;
            boolean can = !full && !empty;
            int bx = x + w - 10;
            bx -= chipWidth("htzcosmetics.share.paste");
            chip(g, bx, ty, "htzcosmetics.share.paste", CosmeticsScreen.TEXT, true, mx, my, this::pasteCode, "pages:paste");
            bx -= chipWidth("htzcosmetics.share.copy") + 4;
            chip(g, bx, ty, "htzcosmetics.share.copy", CosmeticsScreen.TEXT, !empty, mx, my, this::copyCode, "pages:copy");
            if (before != null) {
                bx -= chipWidth("htzcosmetics.pages.undo") + 4;
                chip(g, bx, ty, "htzcosmetics.pages.undo", CosmeticsScreen.ACCENT, true, mx, my, this::undo, "pages:undo");
            }
            String label = full ? "htzcosmetics.pages.full" : empty ? "htzcosmetics.pages.nothing" : "htzcosmetics.pages.save";
            int room = Math.min(chipWidth(label), bx - 4 - (x + 10));
            chip(g, x + 10, ty, room, label, CosmeticsScreen.ACCENT, can, mx, my, () -> startNaming(NEW_PAGE, ""), "pages:new");
        }

        int listTop = y + 62;
        int bottom = listTop + listH;
        int content = pages.size() * ROW_H;
        scroll = Math.max(0, Math.min(scroll, content - listH));
        if (pages.isEmpty()) {
            EmoteRing.paragraphs(g, font, Component.translatable("htzcosmetics.pages.empty").getString(), x + 10, listTop + 8, w - 20,
                CosmeticsScreen.TEXT_DIM);
        }
        int first = regions.size();
        float seconds = (System.currentTimeMillis() % 3_600_000L) / 1000.0F;
        List<OutfitsRenderState.Thumb> players = new ArrayList<>();
        g.enableScissor(x + 1, listTop, x + w - 1, bottom);
        for (int i = 0; i < pages.size(); i++) {
            int ry = listTop + i * ROW_H - scroll;
            if (ry + ROW_H >= listTop && ry <= bottom) drawRow(g, pages.get(i), i, now, x, ry, w, mx, my, partialTick, players);
        }
        if (!players.isEmpty()) {
            g.guiRenderState.submitPicturesInPictureState(OutfitsRenderState.of(players, seconds, x + 1, listTop, x + w - 1, bottom,
                g.scissorStack.peek()));
        }
        g.disableScissor();
        // Rows reach out of the list when it is scrolled: only what is seen can be clicked.
        for (int i = first; i < regions.size(); i++) {
            Region r = regions.get(i);
            int y0 = Math.max(r.y(), listTop);
            int y1 = Math.min(r.y() + r.h(), bottom);
            regions.set(i, new Region(r.x(), y0, r.w(), Math.max(0, y1 - y0), r.action(), r.key()));
        }
        if (content > listH) {
            int barH = Math.max(14, listH * listH / content);
            int barY = listTop + (listH - barH) * scroll / (content - listH);
            g.fill(x + w - 5, barY, x + w - 2, barY + barH, CosmeticsScreen.TEXT_FAINT);
        }
    }

    private void drawRow(GuiGraphics g, EmotePage saved, int i, List<String> now, int x, int y, int w, int mx, int my,
                         float partialTick, List<OutfitsRenderState.Thumb> players) {
        boolean used = saved.slots().equals(now);
        g.fill(x + 6, y, x + w - 8, y + ROW_H - 3, CosmeticsScreen.CARD);
        g.fill(x + 6, y, x + 8, y + ROW_H - 3, used ? CosmeticsScreen.WORN : CosmeticsScreen.PANEL_EDGE);
        int cy = y + 3;
        if (naming == i) {
            drawNameField(g, x + 12, cy, w - 26, mx, my, partialTick);
        } else {
            int bx = x + w - 11;
            boolean sure = confirmDelete == i;
            String del = sure ? "htzcosmetics.sets.delete_confirm" : "htzcosmetics.sets.delete";
            bx -= chipWidth(del);
            chip(g, bx, cy, del, 0xFFF08A8A, true, mx, my, () -> {
                if (confirmDelete == i) {
                    Presets.deleteEmotePage(i);
                    confirmDelete = -1;
                } else {
                    confirmDelete = i;
                }
            }, "pages:delete:" + i);
            bx -= chipWidth("htzcosmetics.sets.rename") + 3;
            chip(g, bx, cy, "htzcosmetics.sets.rename", CosmeticsScreen.TEXT_DIM, true, mx, my,
                () -> startNaming(i, saved.name()), "pages:rename:" + i);
            bx -= chipWidth("htzcosmetics.sets.update") + 3;
            if (chip(g, bx, cy, "htzcosmetics.sets.update", CosmeticsScreen.TEXT_DIM, !used, mx, my, () -> {
                if (Presets.updateEmotePage(i, Emotes.page(page))) tell(Component.translatable("htzcosmetics.pages.updated", saved.name()));
            }, "pages:update:" + i)) {
                g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.pages.update_tooltip", page + 1), mx, my);
            }
            bx -= chipWidth("htzcosmetics.pages.use") + 3;
            if (chip(g, bx, cy, "htzcosmetics.pages.use", used ? CosmeticsScreen.WORN : CosmeticsScreen.ACCENT, true, mx, my, () -> {
                if (!saved.slots().equals(Emotes.page(page))) {
                    use(saved.slots(), Component.translatable("htzcosmetics.pages.used", saved.name(), page + 1));
                }
            }, "pages:use:" + i)) {
                g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.pages.use_tooltip", page + 1), mx, my);
            }
            CosmeticsScreen.marquee(g, font, saved.name(), x + 12, cy + 3, bx - 4 - (x + 12),
                used ? CosmeticsScreen.WORN : CosmeticsScreen.TEXT);
        }
        // Its eight slots, in order.
        var own = skin.get();
        EmoteRing.Player player = new EmoteRing.Player(own.slim() ? slim : wide, own);
        String lang = minecraft.getLanguageManager().getSelected();
        int room = w - 24;
        int sy = y + 19;
        int sh = ROW_H - 24;
        for (int s = 0; s < saved.slots().size(); s++) {
            int sx = x + 12 + room * s / saved.slots().size();
            int sw = x + 12 + room * (s + 1) / saved.slots().size() - sx - 2;
            String id = saved.slots().get(s);
            CosmeticDefinition def = id.isEmpty() ? null : CosmeticLibrary.get().definition(id);
            g.fill(sx, sy, sx + sw, sy + sh, CosmeticsScreen.THUMB_BG);
            g.fill(sx, sy + sh - 1, sx + sw, sy + sh, def == null ? CosmeticsScreen.PANEL_EDGE : CosmeticsScreen.rarityColor(def.rarity()));
            g.drawString(font, Integer.toString(s + 1), sx + 2, sy + 2, CosmeticsScreen.TEXT_FAINT, false);
            if (def != null && CosmeticLibrary.get().baked(id) != null) {
                players.add(EmoteRing.thumb(player, def, sx + sw / 2.0F, sy + sh / 2.0F, Math.min(sw, sh), 25));
            } else if (!id.isEmpty()) {
                g.drawCenteredString(font, "?", sx + sw / 2, sy + sh / 2 - 4, CosmeticsScreen.TEXT_FAINT);
            }
            if (!id.isEmpty() && mx >= sx && mx < sx + sw && my >= sy && my < sy + sh) {
                g.setTooltipForNextFrame(font, def != null ? Component.literal(def.displayName(lang))
                    : Component.translatable("htzcosmetics.sets.missing_item", id), mx, my);
            }
        }
    }

    private int chipWidth(String label) {
        return font.width(Component.translatable(label)) + 10;
    }

    private boolean chip(GuiGraphics g, int x, int y, String label, int color, boolean enabled, int mx, int my, Runnable action,
                         String key) {
        return chip(g, x, y, chipWidth(label), label, color, enabled, mx, my, action, key);
    }

    /** @return whether it is pointed at */
    private boolean chip(GuiGraphics g, int x, int y, int w, String label, int color, boolean enabled, int mx, int my,
                         Runnable action, String key) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14;
        g.fill(x, y, x + w, y + 14, hover && enabled ? CosmeticsScreen.CHIP_ON : CosmeticsScreen.CHIP);
        CosmeticsScreen.marqueeCentered(g, font, Component.translatable(label).getString(), x + w / 2, y + 3, w - 6,
            enabled ? color : CosmeticsScreen.TEXT_FAINT);
        if (enabled) regions.add(new Region(x, y, w, 14, action, key));
        return hover;
    }

    private void drawNameField(GuiGraphics g, int x, int y, int w, int mx, int my, float partialTick) {
        int saveW = chipWidth("htzcosmetics.sets.name_save");
        int cancelW = chipWidth("htzcosmetics.sets.name_cancel");
        int boxW = w - saveW - cancelW - 8;
        nameBox.setX(x);
        nameBox.setY(y);
        nameBox.setWidth(boxW);
        //? if >=26.4 {
        /*nameBox.extractRenderState(g); // takes the mouse from g
        *///?} else if >=26.1 {
        /*nameBox.extractRenderState(g, mx, my, partialTick);
        *///?} else {
        nameBox.render(g, mx, my, partialTick);
        //?}
        if (nameBox.getValue().isEmpty()) {
            g.drawString(font, Component.translatable("htzcosmetics.pages.name"), x + 4, y + 3, CosmeticsScreen.TEXT_FAINT, false);
        }
        regions.add(new Region(x, y, boxW, 14, () -> setFocused(nameBox), "pages:name_field"));
        chip(g, x + boxW + 4, y, "htzcosmetics.sets.name_save", CosmeticsScreen.WORN, Outfit.cleanName(nameBox.getValue()) != null,
            mx, my, this::confirmName, "pages:name_save");
        chip(g, x + boxW + 8 + saveW, y, "htzcosmetics.sets.name_cancel", CosmeticsScreen.TEXT_DIM, true, mx, my, this::stopNaming,
            "pages:name_cancel");
    }

    @Override
    //? if >=26.4 {
    /*public void extractBackground(GuiGraphicsExtractor g) {
    *///?} else if <1.20.2 {
    /*public void renderBackground(GuiGraphics g) {
    *///?} else {
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    //?}
        g.fill(0, 0, width, height, minecraft.level == null ? CosmeticsScreen.BG : 0xB0000000);
    }

    // ------------------------------------------------------------------ input

    private boolean click(double mx, double my, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        int target = EmoteRing.pageAt(right, top, page, mx, my);
        if (target >= 0) {
            showPage(target);
            return true;
        }
        for (int i = regions.size() - 1; i >= 0; i--) {
            Region r = regions.get(i);
            if (!r.contains(mx, my)) continue;
            if (!r.key().startsWith("pages:delete:")) confirmDelete = -1;
            r.action().run();
            return true;
        }
        return false;
    }

    private boolean key(int code) {
        if (naming == -1) return false;
        if (code == InputConstants.KEY_ESCAPE) stopNaming();
        else if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) confirmName();
        else return false;
        return true;
    }

    //? if >=1.21.9 {
    /*@Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return click(event.x(), event.y(), event.button()) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        return key(event.key()) || super.keyPressed(event);
    }
    *///?} else {
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return click(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return key(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
    }
    //?}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll - (int) Math.round(scrollY * ROW_H / 2.0));
        return true;
    }

    /** Center (GUI coordinates) of the clickable area named {@code key}, or null; for the automated in-game test. */
    public int[] regionCenter(String key) {
        for (Region r : regions) if (key.equals(r.key())) return new int[]{r.x() + r.w() / 2, r.y() + r.h() / 2};
        return null;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
