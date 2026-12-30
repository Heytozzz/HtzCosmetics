package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.OwnCosmetics;
import com.heytozzz.htzcosmetics.client.render.BakedCosmetic;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.client.skin.Skins;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;
import com.heytozzz.htzcosmetics.core.skin.SkinLibrary;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Your saved skins: put one on your Minecraft account, add more (dropping PNG files on the window, or saving the one you
 * wear), and open the editor in the browser. Drawn like the wardrobe, which it is opened from.
 */
public final class SkinsScreen extends Screen {
    private record Region(int x, int y, int w, int h, Runnable action, String key) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int GAP = 4;
    private static final int M = 6;

    private final Screen parent;
    private final List<Region> regions = new ArrayList<>();
    private Supplier<GuiCompat.SkinInfo> own;
    private PlayerModel wide;
    private PlayerModel slim;
    /** Name of the skin being looked at, or null: the one you wear. */
    private String selected;
    private boolean confirmDelete;
    private boolean renaming;
    private EditBox nameBox;
    private int scroll;
    private float yaw = 25;
    private boolean dragging;
    private Component notice;
    private long noticeUntil;
    // Layout (computed in init)
    private int bodyY, bodyBottom, gridW, sideX, sideW, cols, cardW, cardH;

    public SkinsScreen(Screen parent) {
        super(Component.translatable("htzcosmetics.skins.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        bodyY = M + 24;
        bodyBottom = height - M;
        sideW = Math.max(120, Math.min(190, width / 3));
        sideX = width - M - sideW;
        gridW = sideX - GAP - M;
        cols = Math.max(1, (gridW - 6 - GAP) / (64 + GAP));
        cardW = (gridW - 6 - GAP - cols * GAP) / cols;
        cardH = Math.min(cardW * 5 / 4, 100) + 13;
        own = GuiCompat.accountSkin(minecraft);
        wide = new PlayerModel(minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel(minecraft.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
        nameBox = new EditBox(font, 0, 0, 100, 14, Component.translatable("htzcosmetics.skins.rename"));
        nameBox.setMaxLength(SkinLibrary.MAX_NAME);
        nameBox.setVisible(renaming);
        addWidget(nameBox);
        Skins.refresh();
    }

    private Skins.Saved selected() {
        for (Skins.Saved s : Skins.saved()) if (s.name().equals(selected)) return s;
        return null;
    }

    private void select(String name) {
        selected = name;
        confirmDelete = false;
        stopRenaming();
    }

    private void tell(Component text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 7000;
    }

    /** Files dropped on the game's window. */
    @Override
    public void onFilesDrop(List<Path> files) {
        Skins.add(files, this::tell);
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
        regions.clear();
        g.fill(0, 0, width, height, CosmeticsScreen.BG);
        drawTop(g, mx, my);
        drawCards(g, mx, my);
        drawSide(g, mx, my, partialTick);
    }

    @Override
    //? if >=26.4 {
    /*public void extractBackground(GuiGraphicsExtractor g) {
    *///?} else if <1.20.2 {
    /*public void renderBackground(GuiGraphics g) {
    *///?} else {
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    //?}
        // Drawn above, without blur.
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, CosmeticsScreen.PANEL);
        GuiCompat.outline(g, x, y, w, h, CosmeticsScreen.PANEL_EDGE);
    }

    /** @return whether it is pointed at */
    private boolean button(GuiGraphics g, int x, int y, int w, Component label, int color, boolean enabled, int mx, int my,
                           Runnable action, String key) {
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
        g.fill(x, y, x + w, y + 16, hover && enabled ? CosmeticsScreen.CHIP_ON : CosmeticsScreen.CHIP);
        GuiCompat.outline(g, x, y, w, 16, CosmeticsScreen.PANEL_EDGE);
        CosmeticsScreen.marqueeCentered(g, font, label.getString(), x + w / 2, y + 4, w - 6, enabled ? color : CosmeticsScreen.TEXT_FAINT);
        if (enabled) regions.add(new Region(x, y, w, 16, action, key));
        return hover;
    }

    private void drawTop(GuiGraphics g, int mx, int my) {
        panel(g, M, M, width - 2 * M, 22);
        button(g, M + 3, M + 3, 16, Component.literal("<"), CosmeticsScreen.TEXT, true, mx, my, this::onClose, "back");
        g.drawString(font, title, M + 26, M + 7, CosmeticsScreen.TEXT, false);
        int from = M + 26 + font.width(title) + 10;
        Component save = Component.translatable("htzcosmetics.skins.save_own");
        Component folder = Component.translatable("htzcosmetics.skins.folder");
        int room = width - M - 3 - from;
        int saveW = Math.min(font.width(save) + 12, room / 2 - 2);
        int folderW = Math.min(font.width(folder) + 12, room / 2 - 2);
        int x = width - M - 3 - folderW;
        button(g, x, M + 3, folderW, folder, CosmeticsScreen.TEXT_DIM, true, mx, my, Skins::openFolder, "skins:folder");
        button(g, x - 4 - saveW, M + 3, saveW, save, CosmeticsScreen.ACCENT, true, mx, my, () -> Skins.saveOwn(this::tell), "skins:save_own");
    }

    private void drawCards(GuiGraphics g, int mx, int my) {
        panel(g, M, bodyY, gridW, bodyBottom - bodyY);
        int hintY = bodyBottom - 13;
        CosmeticsScreen.marquee(g, font, Component.translatable("htzcosmetics.skins.hint").getString(), M + 6, hintY, gridW - 12,
            CosmeticsScreen.TEXT_FAINT);
        int top = bodyY + 1;
        int bottom = hintY - 4;
        List<Skins.Saved> saved = Skins.saved();
        int lines = (saved.size() + 1 + cols - 1) / cols;
        int content = GAP + lines * (cardH + GAP);
        scroll = Math.max(0, Math.min(scroll, content - (bottom - top)));
        List<ThumbnailsRenderState.PlayerThumb> players = new ArrayList<>();
        float seconds = (System.currentTimeMillis() % 3_600_000L) / 1000.0F;
        g.enableScissor(M + 1, top, M + gridW - 1, bottom);
        String worn = Skins.ownHash();
        for (int i = 0; i <= saved.size(); i++) {
            Skins.Saved s = i == 0 ? null : saved.get(i - 1);
            int x = M + GAP + i % cols * (cardW + GAP);
            int y = top + GAP + i / cols * (cardH + GAP) - scroll;
            if (y + cardH < top || y > bottom) continue;
            boolean hover = my >= top && my < bottom && mx >= x && mx < x + cardW && my >= y && my < y + cardH;
            boolean on = s == null ? selected() == null : s.name().equals(selected);
            g.fill(x, y, x + cardW, y + cardH, hover ? CosmeticsScreen.CARD_HOVER : CosmeticsScreen.CARD);
            g.fillGradient(x + 1, y + 1, x + cardW - 1, y + cardH - 13, CosmeticsScreen.THUMB_BG, 0xFF2B3244);
            boolean isWorn = s == null || s.entry().hash() != null && s.entry().hash().equals(worn);
            if (on) GuiCompat.outline(g, x, y, cardW, cardH, CosmeticsScreen.ACCENT);
            else if (isWorn) GuiCompat.outline(g, x, y, cardW, cardH, CosmeticsScreen.WORN);
            String name = s == null ? Component.translatable("htzcosmetics.skins.current").getString() : s.name();
            CosmeticsScreen.marquee(g, font, name, x + 4, y + cardH - 11, cardW - 8, isWorn ? CosmeticsScreen.WORN : CosmeticsScreen.TEXT);
            ResourceLocation texture = s == null ? own.get().texture() : s.texture();
            boolean thin = s == null ? own.get().slim() : s.slim();
            players.add(new ThumbnailsRenderState.PlayerThumb(thin ? slim : wide, texture, null, x + cardW / 2,
                y + (cardH - 13) / 2, Math.min(cardW * 3 / 2, (cardH - 13) * 11 / 10), hover ? seconds * 90 % 360 : 25));
            int y0 = Math.max(y, top);
            int y1 = Math.min(y + cardH, bottom);
            String pick = s == null ? null : s.name();
            if (y1 > y0) regions.add(new Region(x, y0, cardW, y1 - y0, () -> select(pick), "skin:" + (pick == null ? "" : pick)));
        }
        g.guiRenderState.submitPicturesInPictureState(ThumbnailsRenderState.of(List.of(), players, List.of(), seconds, M + 1, top,
            M + gridW - 1, bottom, g.scissorStack.peek()));
        g.disableScissor();
        if (content > bottom - top) {
            int barH = Math.max(14, (bottom - top) * (bottom - top) / content);
            int barY = top + (bottom - top - barH) * scroll / (content - (bottom - top));
            g.fill(M + gridW - 5, barY, M + gridW - 2, barY + barH, CosmeticsScreen.TEXT_FAINT);
        }
    }

    private void drawSide(GuiGraphics g, int mx, int my, float partialTick) {
        panel(g, sideX, bodyY, sideW, bodyBottom - bodyY);
        Skins.Saved s = selected();
        int x = sideX + 4;
        int w = sideW - 8;
        int statusY = bodyBottom - 13;
        int rows = s == null ? 1 : 3;
        int buttonsY = statusY - 4 - rows * 19;

        // The player with that skin and the worn cosmetics.
        List<CosmeticRenderUtil.Worn> worn = new ArrayList<>();
        for (String text : OwnCosmetics.entries()) {
            EquippedEntry e = EquippedEntry.parse(text);
            BakedCosmetic b = e == null ? null : CosmeticLibrary.get().baked(e.id());
            if (b != null) worn.add(new CosmeticRenderUtil.Worn(b, e.colors(), null, 0));
        }
        int top = bodyY + 16;
        g.fillGradient(sideX + 1, bodyY + 1, sideX + sideW - 1, buttonsY - 3, 0xFF161922, 0xFF2B3244);
        boolean thin = s == null ? own.get().slim() : s.slim();
        g.guiRenderState.submitPicturesInPictureState(PlayerPreviewRenderState.of(thin ? slim : wide,
            s == null ? own.get().texture() : s.texture(), worn, yaw, 0, (System.currentTimeMillis() % 3_600_000L) / 1000.0F,
            1, 0, 0, sideX + 2, top, sideX + sideW - 2, buttonsY - 4, g.scissorStack.peek()));
        if (renaming && s != null) {
            nameBox.setX(x);
            nameBox.setY(bodyY + 2);
            nameBox.setWidth(w);
            //? if >=26.4 {
            /*nameBox.extractRenderState(g); // takes the mouse from g
            *///?} else if >=26.1 {
            /*nameBox.extractRenderState(g, mx, my, partialTick);
            *///?} else {
            nameBox.render(g, mx, my, partialTick);
            //?}
        } else {
            CosmeticsScreen.marqueeCentered(g, font, s == null ? Component.translatable("htzcosmetics.skins.current").getString()
                : s.name(), x + w / 2, bodyY + 5, w, CosmeticsScreen.TEXT);
        }

        int y = buttonsY;
        Component edit = Component.translatable("htzcosmetics.skins.edit");
        int half = (w - 3) / 2;
        if (s == null) {
            editButton(g, x, y, w, edit, mx, my, null);
        } else {
            boolean isWorn = s.entry().hash() != null && s.entry().hash().equals(Skins.ownHash()) && s.slim() == own.get().slim();
            Component use = Component.translatable(Skins.isBusy() ? "htzcosmetics.skins.changing"
                : isWorn ? "htzcosmetics.skins.is_worn" : "htzcosmetics.skins.use");
            if (button(g, x, y, w, use, isWorn ? CosmeticsScreen.WORN : CosmeticsScreen.ACCENT, !Skins.isBusy() && !isWorn, mx, my,
                () -> Skins.wear(s, this::tell), "skins:use")) {
                g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.skins.use_tooltip"), mx, my);
            }
            y += 19;
            editButton(g, x, y, half, edit, mx, my, s);
            button(g, x + half + 3, y, w - half - 3, Component.translatable(s.slim() ? "htzcosmetics.skins.slim" : "htzcosmetics.skins.wide"),
                CosmeticsScreen.TEXT, true, mx, my, () -> Skins.setSlim(s, !s.slim()), "skins:arms");
            y += 19;
            button(g, x, y, half, Component.translatable(renaming ? "htzcosmetics.skins.rename_done" : "htzcosmetics.skins.rename"),
                renaming ? CosmeticsScreen.WORN : CosmeticsScreen.TEXT, true, mx, my, () -> {
                    if (renaming) confirmName();
                    else startRenaming(s);
                }, "skins:rename");
            button(g, x + half + 3, y, w - half - 3, Component.translatable(confirmDelete ? "htzcosmetics.skins.delete_confirm"
                : "htzcosmetics.skins.delete"), 0xFFF08A8A, true, mx, my, () -> {
                    if (confirmDelete) {
                        Skins.delete(s);
                        select(null);
                    } else {
                        confirmDelete = true;
                    }
                }, "skins:delete");
        }
        if (notice != null && System.currentTimeMillis() < noticeUntil) {
            CosmeticsScreen.marquee(g, font, notice.getString(), x, statusY, w, CosmeticsScreen.ACCENT);
        }
    }

    /** Opens the web editor with the skin in it; Mojang only has the picture of skins that were put on once. */
    private void editButton(GuiGraphics g, int x, int y, int w, Component label, int mx, int my, Skins.Saved s) {
        String hash = s == null ? Skins.ownHash() : s.entry().hash();
        if (button(g, x, y, w, label, CosmeticsScreen.TEXT, true, mx, my, () -> {
            Skins.openEditor(hash);
            if (hash != null || s == null) return;
            Skins.openFolder();
            tell(Component.translatable("htzcosmetics.skins.notice.drop_in_editor", s.name() + ".png"));
        }, "skins:edit")) {
            g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.skins.edit_tooltip"), mx, my);
        }
    }

    // ------------------------------------------------------------------ renaming

    private void startRenaming(Skins.Saved s) {
        renaming = true;
        nameBox.setValue(s.name());
        nameBox.setVisible(true);
        setFocused(nameBox);
        nameBox.setFocused(true);
    }

    private void stopRenaming() {
        renaming = false;
        nameBox.setVisible(false);
        nameBox.setFocused(false);
        if (getFocused() == nameBox) setFocused(null);
    }

    private void confirmName() {
        Skins.Saved s = selected();
        String name = SkinLibrary.cleanName(nameBox.getValue());
        if (s != null && name != null && !name.equals(s.name())) {
            Skins.rename(s, name, to -> {
                if (s.name().equals(selected)) selected = to;
            });
        }
        stopRenaming();
    }

    // ------------------------------------------------------------------ input

    //? if >=1.21.9 {
    /*@Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        return click(event.x(), event.y(), event.button()) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        return drag(dx) || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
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
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return drag(dx) || super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return key(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
    }
    //?}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, scroll - (int) Math.round(scrollY * (cardH + GAP) / 2.0));
        return true;
    }

    private boolean click(double mx, double my, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        for (int i = regions.size() - 1; i >= 0; i--) {
            Region r = regions.get(i);
            if (!r.contains(mx, my)) continue;
            if (!"skins:delete".equals(r.key())) confirmDelete = false;
            r.action().run();
            return true;
        }
        dragging = mx >= sideX && my > bodyY + 16;
        return dragging;
    }

    private boolean drag(double dx) {
        if (dragging) yaw = (float) ((yaw - dx * 2) % 360);
        return dragging;
    }

    private boolean key(int code) {
        if (!renaming) return false;
        if (code == InputConstants.KEY_ESCAPE) stopRenaming();
        else if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) confirmName();
        else return false;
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
