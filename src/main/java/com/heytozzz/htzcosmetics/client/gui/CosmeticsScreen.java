package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.Emotes;
import com.heytozzz.htzcosmetics.client.EquippedCosmetics;
import com.heytozzz.htzcosmetics.client.NewCosmetics;
import com.heytozzz.htzcosmetics.client.OwnCosmetics;
import com.heytozzz.htzcosmetics.client.Presets;
import com.heytozzz.htzcosmetics.client.render.BakedCosmetic;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.client.render.TintCache;
import com.heytozzz.htzcosmetics.client.skin.Skins;
import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.config.ArmorPieces;
import com.heytozzz.htzcosmetics.core.config.ClientConfig;
import com.heytozzz.htzcosmetics.core.config.HideChoice;
import com.heytozzz.htzcosmetics.core.config.Outfit;
import com.heytozzz.htzcosmetics.core.config.SetPlan;
import com.heytozzz.htzcosmetics.core.config.ShareCode;
import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticSet;
import com.heytozzz.htzcosmetics.core.manifest.Rarity;
import com.heytozzz.htzcosmetics.core.net.BackendClient;
import com.heytozzz.htzcosmetics.core.net.EquippedEntry;
import com.heytozzz.htzcosmetics.core.skin.SkinImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Wardrobe screen: categories on the left, search / rarity / sort on top, cosmetic cards with live 3D thumbnails in
 * the middle, and a rotatable player preview on the right with an "Equipped" window.
 *
 * <p>The cards are one long list: the favourites, the sets, then every category. The list on the left marks the group being
 * looked at, and clicking one there scrolls to it. Pointing at a card tries the cosmetic on in the preview.
 *
 * <p>Everything except the search box is drawn and hit-tested here (see {@link #regions}), so the version-specific
 * input methods of Minecraft stay in a handful of small overrides.
 */
public final class CosmeticsScreen extends Screen {
    // Palette (ARGB)
    static final int BG = 0xE0101217;
    static final int PANEL = 0xFF1C1F27;
    static final int PANEL_EDGE = 0xFF2B2F3A;
    static final int CARD = 0xFF222632;
    static final int CARD_HOVER = 0xFF2A2F3D;
    static final int THUMB_BG = 0xFF181B22;
    static final int TEXT = 0xFFE6E8EE;
    static final int TEXT_DIM = 0xFF9AA0AD;
    static final int TEXT_FAINT = 0xFF5F6573;
    static final int ACCENT = 0xFFF2C94C;
    static final int WORN = 0xFF5FD068;
    static final int NEW = 0xFFD9534F;
    static final int CHIP = 0xFF2A2E39;
    static final int CHIP_ON = 0xFF3A3F4D;

    private enum Sort { NAME_ASC, NAME_DESC, RARITY_DESC, RARITY_ASC }

    private enum PreviewMode { FREE, FRONT, BACK, SPIN }

    /**
     * A clickable rectangle; {@code key} names it for the automated in-game test (may be null), {@code alt} runs on a
     * right click (may be null).
     */
    private record Region(int x, int y, int w, int h, Runnable action, String key, Runnable alt) {
        Region(int x, int y, int w, int h, Runnable action) {
            this(x, y, w, h, action, null, null);
        }

        Region(int x, int y, int w, int h, Runnable action, String key) {
            this(x, y, w, h, action, key, null);
        }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** The list as it was when the wardrobe was last closed, so opening it again continues there (until the game closes). */
    private record ListView(Shelf shelf, Rarity rarity, Sort sort, String query, int scroll) {
    }

    /** What a group of cards holds: a category or ({@code category} null) the sets or the favourites. */
    private record Shelf(Category category, boolean sets) {
        static final Shelf FAVORITES = new Shelf(null, false);
        static final Shelf SETS = new Shelf(null, true);

        Shelf(Category category) {
            this(category, false);
        }

        String key() {
            return sets ? "SETS" : category == null ? "FAVORITES" : category.name();
        }

        Component title() {
            return sets ? Component.translatable("htzcosmetics.category.sets")
                : category == null ? Component.translatable("htzcosmetics.category.favorites") : categoryName(category);
        }

        String[] icon() {
            return sets ? Icons.HANGER : category == null ? Icons.STAR : Icons.of(category);
        }
    }

    /** The cards of one shelf; {@code y} and {@code height} (title included) are in the scrolled content. */
    private record Group(Shelf shelf, List<CosmeticDefinition> items, List<CosmeticSet> sets, int y, int height) {
        int size() {
            return items.size() + sets.size();
        }
    }

    private static ListView lastView = new ListView(null, null, Sort.NAME_ASC, "", 0);

    private final Screen parent;
    private final List<Region> regions = new ArrayList<>();
    /** Group being looked at: follows the scroll (see {@link #updateShelf}); null while nothing is listed. */
    private Shelf shelf = lastView.shelf();
    /**
     * Group jumped to: stays the current one until the list is scrolled by hand, even when it is too close to the
     * end of the list to reach the top. Null = the scroll decides.
     */
    private Shelf jumped = lastView.shelf();
    private Rarity rarity = lastView.rarity();       // null = all
    private Sort sort = lastView.sort();
    private String query = lastView.query();
    /** How far the card grid is scrolled down, in GUI pixels. Glides towards {@link #scrollTarget}. */
    private float scroll = lastView.scroll();
    private int scrollTarget = lastView.scroll();
    private static final int SCROLLBAR_W = 4;
    /** Space between cards. */
    private static final int GAP = 4;
    /** Height of a group's title, above its cards. */
    private static final int GROUP_TITLE = 16;
    /** The groups listed in this frame, top to bottom. */
    private List<Group> groups = List.of();
    // Scroll bar of the last frame (barThumbH 0 = none) and where its handle was grabbed.
    private int barY, barH, barThumbY, barThumbH;
    private boolean draggingBar;
    private double barGrab;
    private EditBox search;
    private boolean equippedWindow;
    private int equippedScroll;
    /** Id of the cosmetic whose colour window is open, or null. */
    private String colorFor;
    /** Which of its colours: 0 = the main one, 1 and up = the secondary ones. */
    private int colorPart;
    /** The set all of whose worn pieces ({@link #colorTargets}) that window colours, or null. */
    private CosmeticSet colorSet;
    private List<String> colorTargets = List.of();
    /** The colour window shows your skin, to take a colour from it. */
    private boolean skinPicker;
    private boolean pickOuter = true;
    // Colour wheel state (hue 0-1, saturation 0-1, brightness 0-1) and which part is being dragged.
    private float wheelHue;
    private float wheelSat;
    private float wheelVal = 1.0F;
    private boolean draggingWheel;
    private boolean draggingValue;
    private int wheelX;
    private int wheelY;
    private int valueX;
    private static final int WHEEL_R = 30;
    private String highlightId;
    /** "Sets" window: saved sets of cosmetics. */
    private boolean setsWindow;
    private int setsScroll;
    /** Set whose name is being typed: an index, {@link #NEW_SET} for a new set, or -1. */
    private int naming = -1;
    private static final int NEW_SET = -2;
    /** Set whose "Delete" was clicked once (a second click deletes it), or -1. */
    private int confirmDelete = -1;
    private EditBox nameBox;
    /** "Apply a colour" window: the colour to apply and the worn cosmetics ticked to receive it. */
    private boolean applyWindow;
    private int applyScroll;
    /** "Armour" window: which pieces of your own armour to hide. */
    private boolean armorWindow;
    /** Cosmetic whose "cape and elytra" window is open, or null. */
    private String hideFor;
    private Integer applyColor;
    private final java.util.Set<String> applyTicked = new java.util.HashSet<>();
    /** Short message shown instead of the save status (e.g. after wearing a set). */
    private Component notice;
    private long noticeUntil;
    private float lastPartialTick;
    /** Height of the preview's lower part (view buttons, Equipped, Sets, armour, status). */
    private static final int FOOTER = 92;
    /** Emote whose "choose a wheel slot" window is open, or null. */
    private String slotFor;
    /** Page of the emote wheel shown in that window. */
    private int slotPage;
    private EmoteRing slotRing; // made when the window opens
    /** Emote the preview plays: the one pointed at or, while looking at the Emotes category, the last one. */
    private String previewEmote;
    private boolean emotePointedAt;
    /** Cosmetic being pointed at in the list: the preview tries it on. */
    private CosmeticDefinition tryOn;
    /** The "+" of that cosmetic is: it is tried on together with what is worn of its type. */
    private boolean tryOnBeside;
    /** Set being pointed at in the list: the preview tries it on. */
    private CosmeticSet tryOnSet;
    /** Id of the set the banner under the list is about, or null. */
    private String offeredSet;
    /** Sets whose banner was closed: not suggested again until the wardrobe is opened again. */
    private final java.util.Set<String> declinedSets = new java.util.HashSet<>();
    // The banner's place in this frame (height 0 = none).
    private int bannerY, bannerH;
    /** New cosmetics shown since the wardrobe was opened: they keep their tag until it closes. */
    private final java.util.Set<String> shownNew = new java.util.HashSet<>();
    private long highlightUntil;
    private PreviewMode previewMode = PreviewMode.FRONT;
    private float yaw;
    /** Forward/backward tilt of the preview in degrees (vertical drag). */
    private float pitch;
    private static final float MAX_PITCH = 80.0F;
    // Preview without a world: the account's skin on a plain player model.
    private java.util.function.Supplier<GuiCompat.SkinInfo> skin;
    private net.minecraft.client.model.PlayerModel wideModel;
    private net.minecraft.client.model.PlayerModel slimModel;
    private boolean draggingPreview;
    private boolean panningPreview;
    private static final float MAX_ZOOM = 6.0F;
    private float zoom = 1.0F;
    private int categoryStep = 17;
    private float panX;
    private float panY;
    private long lastFrameNanos;

    // Layout (computed in init)
    private int topY, bodyY, bodyBottom, leftX, leftW, gridX, gridW, previewX, previewW;
    private int cols, cardW, cardH;

    public CosmeticsScreen(Screen parent) {
        super(Component.translatable("htzcosmetics.screen.title"));
        this.parent = parent;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        int m = 6;
        topY = m;
        bodyY = topY + 24;
        bodyBottom = height - m;
        leftX = m;
        leftW = 84;
        previewW = Math.max(104, Math.min(170, width / 4));
        previewX = width - m - previewW;
        gridX = leftX + leftW + 4;
        gridW = previewX - 4 - gridX;

        layoutCards();

        {
            // The preview always draws the account's skin with the worn cosmetics on a plain player model
            // (works the same in every Minecraft version, with or without a world).
            skin = GuiCompat.accountSkin(minecraft);
            Skins.ownPixels(); // ready by the time the eyedropper is opened
            var models = minecraft.getEntityModels();
            wideModel = new net.minecraft.client.model.PlayerModel(
                models.bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER), false);
            slimModel = new net.minecraft.client.model.PlayerModel(
                models.bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER_SLIM), true);
        }

        search = new EditBox(font, gridX + 76, topY + 3, 92, 16, Component.translatable("htzcosmetics.screen.search"));
        search.setHint(Component.translatable("htzcosmetics.screen.search"));
        search.setValue(query);
        search.setResponder(text -> {
            query = text.toLowerCase(Locale.ROOT).trim();
            scrollToTop();
        });
        addRenderableWidget(search);

        // Name of a saved set: drawn by the Sets window itself (on top of it), so only added for input here.
        nameBox = new EditBox(font, 0, 0, 120, 14, Component.translatable("htzcosmetics.sets.name"));
        nameBox.setMaxLength(Outfit.MAX_NAME);
        nameBox.setVisible(naming != -1);
        addWidget(nameBox);
    }

    /** Works out the size of the cards from the chosen card size and the room there is. */
    private void layoutCards() {
        int oldCols = cols;
        int oldCardH = cardH;
        int minCard = switch (ClientState.config().cardSize) {
            case 0 -> 44;
            case 2 -> 92;
            default -> 64;
        };
        int usable = gridW - SCROLLBAR_W - 2; // room for the scroll bar
        cols = Math.max(1, (usable - GAP) / (minCard + GAP));
        cardW = (usable - GAP - cols * GAP) / cols;
        cardH = cardW + (smallCards() ? 14 : 22);
        // The cards moved: the same scroll would now be another place, so go back to the same group.
        if (oldCols != 0 && (oldCols != cols || oldCardH != cardH) && shelf != null) {
            jumpTo(shelf);
            scroll = scrollTarget;
        }
    }

    /** Too small for the rarity's name and for texts in the corners. */
    private boolean smallCards() {
        return cardW < 60;
    }

    private String lang() {
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }

    private List<CosmeticDefinition> filtered() {
        String lang = lang();
        List<CosmeticDefinition> out = new ArrayList<>();
        for (CosmeticDefinition def : CosmeticLibrary.get().available()) {
            if (rarity != null && def.rarity() != rarity) continue;
            if (!query.isEmpty() && !def.displayName(lang).toLowerCase(Locale.ROOT).contains(query)
                && !def.id().contains(query)) continue;
            out.add(def);
        }
        Comparator<CosmeticDefinition> byName = Comparator.comparing(d -> d.displayName(lang).toLowerCase(Locale.ROOT));
        switch (sort) {
            case NAME_ASC -> out.sort(byName);
            case NAME_DESC -> out.sort(byName.reversed());
            case RARITY_DESC -> out.sort(Comparator.comparing(CosmeticDefinition::rarity).reversed().thenComparing(byName));
            case RARITY_ASC -> out.sort(Comparator.comparing(CosmeticDefinition::rarity).thenComparing(byName));
        }
        return out;
    }

    /** The listed cosmetics by shelf, in the order of the list on the left. Shelves without any are left out. */
    private List<Group> groups() {
        List<CosmeticDefinition> favorites = new ArrayList<>();
        java.util.EnumMap<Category, List<CosmeticDefinition>> byCategory = new java.util.EnumMap<>(Category.class);
        for (CosmeticDefinition def : filtered()) {
            if (Presets.isFavoriteCosmetic(def.id())) favorites.add(def);
            byCategory.computeIfAbsent(def.category(), c -> new ArrayList<>()).add(def);
        }
        List<Group> out = new ArrayList<>();
        int y = 0;
        List<CosmeticSet> sets = listedSets();
        if (!favorites.isEmpty()) {
            out.add(cardGroup(Shelf.FAVORITES, favorites, y));
            y += out.get(0).height();
        }
        if (!sets.isEmpty()) {
            int perLine = setsPerLine();
            int h = GROUP_TITLE + (sets.size() + perLine - 1) / perLine * (cardH + GAP) + GAP;
            out.add(new Group(Shelf.SETS, List.of(), sets, y, h));
            y += h;
        }
        for (var entry : byCategory.entrySet()) {
            Group group = cardGroup(new Shelf(entry.getKey()), entry.getValue(), y);
            out.add(group);
            y += group.height();
        }
        return out;
    }

    private Group cardGroup(Shelf in, List<CosmeticDefinition> items, int y) {
        int lines = (items.size() + cols - 1) / cols;
        return new Group(in, items, List.of(), y, GROUP_TITLE + lines * (cardH + GAP) + GAP);
    }

    /** A set's card is two cards wide: the player wearing it, and its pieces. */
    private int setsPerLine() {
        return Math.max(1, cols / 2);
    }

    private int setCardW() {
        int perLine = setsPerLine();
        return (cols * (cardW + GAP) - perLine * GAP) / perLine;
    }

    /** The sets with at least two published pieces, by the search (the set's name or a piece's) and the rarity. */
    private List<CosmeticSet> listedSets() {
        List<CosmeticSet> out = new ArrayList<>();
        for (CosmeticSet set : CosmeticLibrary.get().sets()) {
            List<CosmeticDefinition> pieces = pieces(set);
            if (pieces.stream().map(CosmeticDefinition::category).distinct().count() < 2) continue;
            if (rarity != null && pieces.stream().noneMatch(d -> d.rarity() == rarity)) continue;
            if (!query.isEmpty() && !set.displayName(lang()).toLowerCase(Locale.ROOT).contains(query)
                && pieces.stream().noneMatch(d -> d.displayName(lang()).toLowerCase(Locale.ROOT).contains(query))) continue;
            out.add(set);
        }
        return out;
    }

    /** The published pieces of a set. */
    private static List<CosmeticDefinition> pieces(CosmeticSet set) {
        List<CosmeticDefinition> out = new ArrayList<>();
        for (String id : set.pieces()) {
            CosmeticDefinition def = CosmeticLibrary.get().definition(id);
            if (def != null && !def.category().isEmote()) out.add(def);
        }
        return out;
    }

    private static Group group(List<Group> groups, Shelf shelf) {
        for (Group group : groups) {
            if (group.shelf().equals(shelf)) return group;
        }
        return null;
    }

    /** Height of all the groups, in GUI pixels. */
    private static int contentHeight(List<Group> groups) {
        if (groups.isEmpty()) return 0;
        Group last = groups.get(groups.size() - 1);
        return last.y() + last.height();
    }

    private int maxScroll(List<Group> groups) {
        return Math.max(0, contentHeight(groups) - (bodyBottom - bodyY - 2));
    }

    /** Moves the list towards its target and works out which group is being looked at. */
    private void updateScroll(float dt) {
        // While the cosmetics are still loading there is nothing to scroll: keep the remembered position.
        if (CosmeticLibrary.get().available().isEmpty()) return;
        int max = maxScroll(groups);
        scrollTarget = Math.max(0, Math.min(scrollTarget, max));
        scroll = Math.max(0, Math.min(scroll, max));
        scroll += (scrollTarget - scroll) * (1 - (float) Math.exp(-dt * 18));
        if (Math.abs(scrollTarget - scroll) < 0.5F) scroll = scrollTarget;
        updateShelf(max);
    }

    private void updateShelf(int max) {
        if (jumped != null && group(groups, jumped) != null) {
            shelf = jumped;
            return;
        }
        // The current group is the one crossing a line near the top of the list. Over the last screenful that line
        // slides down to the bottom, so the last groups, which cannot reach the top, get their turn too.
        int view = bodyBottom - bodyY - 2;
        int offset = cardH / 2;
        float line = scroll + offset;
        int slide = Math.min(view, max);
        if (slide > 0 && scroll > max - slide) line += (view - offset - 1) * (1 - (max - scroll) / slide);
        shelf = null;
        for (Group group : groups) {
            if (shelf == null || group.y() <= line) shelf = group.shelf();
        }
    }

    /** Scrolled by hand: from here on the scroll decides the current group. */
    private void scrollTo(double y) {
        jumped = null;
        scrollTarget = (int) Math.round(Math.max(0, Math.min(maxScroll(groups), y)));
    }

    /** The list changed (search, filter): shows it from the start. */
    private void scrollToTop() {
        jumped = null;
        scrollTarget = 0;
        scroll = 0;
    }

    /** Glides to a group. */
    private void jumpTo(Shelf to) {
        Group group = group(groups(), to);
        if (group == null) return;
        jumped = to;
        shelf = to;
        scrollTarget = group.y();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    //? if >=26.4 {
    /*public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
    *///?} else {
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    //?}
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0 ? 0 : Math.min(0.1F, (now - lastFrameNanos) / 1e9F);
        lastFrameNanos = now;
        if (previewMode == PreviewMode.SPIN) yaw = (yaw + dt * 50) % 360;

        regions.clear();
        lastPartialTick = partialTick;
        groups = groups();
        updateScroll(dt);
        g.fill(0, 0, width, height, BG);
        boolean modal = modalOpen();
        int mx = modal ? -1 : mouseX;
        int my = modal ? -1 : mouseY;

        drawTopBar(g, mx, my);
        drawCategories(g, mx, my);
        drawGrid(g, mx, my);
        drawPreview(g, mx, my);
        //? if >=26.4 {
        /*search.extractRenderState(g);
        *///?} else {
        search.render(g, mouseX, mouseY, partialTick);
        //?}

        if (modal) {
            regions.clear(); // only the window is clickable while it is open
            g.nextStratum();
            if (colorFor != null) drawColorWindow(g, mouseX, mouseY);
            else if (slotFor != null) drawSlotWindow(g, mouseX, mouseY);
            else if (applyWindow) drawApplyWindow(g, mouseX, mouseY);
            else if (setsWindow) drawSetsWindow(g, mouseX, mouseY);
            else if (armorWindow) drawArmorWindow(g, mouseX, mouseY);
            else if (hideFor != null) drawHideWindow(g, mouseX, mouseY);
            else drawEquippedWindow(g, mouseX, mouseY);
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
        // Our own background is drawn in render(); skip the default blur so the 3D previews stay sharp.
    }

    /**
     * One line of text in a space {@code w} wide. If it does not fit, it slides to its end, waits, and slides back, so
     * long names can be read whole.
     */
    static void marquee(GuiGraphics g, Font font, String text, int x, int y, int w, int color) {
        int hidden = font.width(text) - w;
        if (hidden <= 0) {
            g.drawString(font, text, x, y, color, false);
            return;
        }
        if (w <= 0) return;
        g.enableScissor(x, y - 1, x + w, y + font.lineHeight);
        g.drawString(font, text, x - marqueeOffset(hidden, System.currentTimeMillis()), y, color, false);
        g.disableScissor();
    }

    /** Like {@link #marquee}, centered on {@code cx} when the text fits. */
    static void marqueeCentered(GuiGraphics g, Font font, String text, int cx, int y, int w, int color) {
        marquee(g, font, text, cx - Math.min(font.width(text), w) / 2, y, w, color);
    }

    /** How many of the {@code hidden} pixels are slid past at time {@code millis}: wait, forward, wait, back. */
    private static int marqueeOffset(int hidden, long millis) {
        long wait = 1200;
        long slide = Math.max(500, hidden * 1000L / 20); // 20 GUI pixels per second
        long t = millis % (2 * (wait + slide));
        if (t < wait) return 0;
        if (t < wait + slide) return (int) (hidden * (t - wait) / slide);
        if (t < 2 * wait + slide) return hidden;
        return (int) (hidden - hidden * (t - 2 * wait - slide) / slide);
    }

    private void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, PANEL);
        GuiCompat.outline(g, x, y, w, h, PANEL_EDGE);
    }

    private int chip(GuiGraphics g, int x, int y, Component label, int textColor, boolean on, int mx, int my,
                     Runnable action) {
        return chip(g, x, y, label, textColor, on, mx, my, action, null);
    }

    private int chip(GuiGraphics g, int x, int y, Component label, int textColor, boolean on, int mx, int my,
                     Runnable action, String key) {
        int w = font.width(label) + 10;
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + 14;
        g.fill(x, y, x + w, y + 14, on ? CHIP_ON : (hover ? CARD_HOVER : CHIP));
        if (on) g.fill(x, y + 13, x + w, y + 14, textColor);
        g.drawString(font, label, x + 5, y + 3, textColor, false);
        regions.add(new Region(x, y, w, 14, action, key));
        return w;
    }

    private void drawTopBar(GuiGraphics g, int mx, int my) {
        panel(g, leftX, topY, width - 2 * leftX, 22);

        // Back arrow (top-left): returns to the menu we came from.
        int bx = leftX + 3;
        int by = topY + 3;
        boolean backHover = mx >= bx && mx < bx + 16 && my >= by && my < by + 16;
        g.fill(bx, by, bx + 16, by + 16, backHover ? CHIP_ON : CHIP);
        GuiCompat.outline(g, bx, by, 16, 16, PANEL_EDGE);
        drawLeftArrow(g, bx + 4, by + 4, backHover ? TEXT : TEXT_DIM);
        if (backHover) g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.screen.back_tooltip"), mx, my);
        regions.add(new Region(bx, by, 16, 16, this::onClose, "back"));

        g.drawString(font, title, leftX + 26, topY + 7, TEXT, false);

        int x = gridX + 172;
        int right = width - leftX - 6;
        int sortW = font.width(sortLabel()) + 10;
        // Rarity filter: chips when they fit, otherwise a single cycling chip.
        int chipsW = font.width(Component.translatable("htzcosmetics.rarity.all")) + 10;
        for (Rarity r : Rarity.values()) chipsW += font.width(rarityName(r)) + 13;
        if (x + chipsW + 6 + sortW <= right) {
            x += chip(g, x, topY + 4, Component.translatable("htzcosmetics.rarity.all"), TEXT, rarity == null, mx, my,
                () -> setRarity(null)) + 3;
            for (Rarity r : Rarity.values()) {
                x += chip(g, x, topY + 4, rarityName(r), rarityColor(r), rarity == r, mx, my, () -> setRarity(r)) + 3;
            }
        } else {
            Component label = rarity == null ? Component.translatable("htzcosmetics.rarity.all") : rarityName(rarity);
            chip(g, x, topY + 4, Component.translatable("htzcosmetics.screen.rarity", label),
                rarity == null ? TEXT : rarityColor(rarity), rarity != null, mx, my, () -> setRarity(
                    rarity == null ? Rarity.values()[0]
                        : rarity.ordinal() + 1 < Rarity.values().length ? Rarity.values()[rarity.ordinal() + 1] : null));
        }
        chip(g, right - sortW, topY + 4, sortLabel(), TEXT_DIM, false, mx, my, () -> {
            // Groups keep their size and place, so the list stays where it is.
            sort = Sort.values()[(sort.ordinal() + 1) % Sort.values().length];
        });
    }

    /** An 8x8 pixel-art arrow pointing left (crisp at every GUI scale, no font glyph needed). */
    private static void drawLeftArrow(GuiGraphics g, int x, int y, int color) {
        for (int i = 0; i < 4; i++) {
            g.fill(x + i, y + 3 - i, x + i + 1, y + 5 + i, color); // head
        }
        g.fill(x + 3, y + 3, x + 8, y + 5, color);                // shaft
    }

    private void setRarity(Rarity r) {
        rarity = r;
        scrollToTop();
    }

    private void drawCategories(GuiGraphics g, int mx, int my) {
        panel(g, leftX, bodyY, leftW, bodyBottom - bodyY);
        int y = bodyY + 4;
        // Rows shrink a little on small screens so every category fits above "Options".
        int rows = Category.values().length + 2;
        categoryStep = Math.max(11, Math.min(17, (bodyBottom - 44 - y) / rows));
        y = shelfRow(g, Shelf.FAVORITES, y, mx, my);
        y = shelfRow(g, Shelf.SETS, y, mx, my);
        for (Category c : Category.values()) y = shelfRow(g, new Shelf(c), y, mx, my);

        // Card size: small, medium, large.
        int sizeX = leftX + (leftW - (ClientConfig.CARD_SIZES * 20 - 4)) / 2;
        for (int i = 0; i < ClientConfig.CARD_SIZES; i++) {
            int size = i;
            iconButton(g, sizeX + i * 20, bodyBottom - 39, Icons.SIZES[i], ClientState.config().cardSize == i, true,
                Component.translatable("htzcosmetics.screen.card_size." + i), mx, my, () -> {
                    ClientState.config().cardSize = size;
                    ClientState.saveConfig();
                    layoutCards();
                }, "cardsize:" + i);
        }

        int oy = bodyBottom - 20;
        boolean hover = mx >= leftX && mx < leftX + leftW && my >= oy && my < oy + 16;
        if (hover) g.fill(leftX + 1, oy, leftX + leftW - 1, oy + 16, CARD_HOVER);
        g.drawString(font, Component.translatable("htzcosmetics.screen.options"), leftX + 8, oy + 4, TEXT_DIM, false);
        regions.add(new Region(leftX, oy, leftW, 16, () -> minecraft.setScreen(new CosmeticsOptionsScreen(this))));
    }

    /** A group's name and how many cosmetics it lists; a click scrolls to them. */
    private int shelfRow(GuiGraphics g, Shelf row, int y, int mx, int my) {
        Group group = group(groups, row);
        boolean on = row.equals(shelf);
        int h = categoryStep - 1;
        int textY = y + (h - 8) / 2;
        boolean hover = group != null && mx >= leftX && mx < leftX + leftW && my >= y && my < y + h;
        if (on) {
            g.fill(leftX + 1, y, leftX + leftW - 1, y + h, CHIP_ON);
            g.fill(leftX + 1, y, leftX + 3, y + h, ACCENT);
        } else if (hover) {
            g.fill(leftX + 1, y, leftX + leftW - 1, y + h, CARD_HOVER);
        }
        int color = on ? TEXT : group != null ? TEXT_DIM : TEXT_FAINT;
        Icons.draw(g, row.icon(), leftX + 6, y + (h - Icons.SIZE) / 2, on ? ACCENT : color);
        g.drawString(font, row.title(), leftX + 18, textY, color, false);
        String n = Integer.toString(group == null ? 0 : group.size());
        g.drawString(font, n, leftX + leftW - 4 - font.width(n), textY, TEXT_FAINT, false);
        if (group != null) {
            if (row.category() != null && group.items().stream().anyMatch(d -> isNew(d.id()))) {
                g.fill(leftX + 14, y + 1, leftX + 17, y + 4, NEW); // something new in there
            }
            regions.add(new Region(leftX, y, leftW, h, () -> jumpTo(row), "category:" + row.key()));
        }
        return y + categoryStep;
    }

    /** Published since the last visit to the wardrobe. */
    private boolean isNew(String id) {
        return shownNew.contains(id) || NewCosmetics.isNew(id);
    }

    /** A 16x14 button with an icon and a tooltip. */
    private void iconButton(GuiGraphics g, int x, int y, String[] icon, boolean on, boolean enabled, Component tooltip,
                            int mx, int my, Runnable action, String key) {
        boolean hover = mx >= x && mx < x + 16 && my >= y && my < y + 14;
        g.fill(x, y, x + 16, y + 14, on ? CHIP_ON : hover && enabled ? CARD_HOVER : CHIP);
        if (on) g.fill(x, y + 13, x + 16, y + 14, ACCENT);
        Icons.draw(g, icon, x + 3, y + 2, !enabled ? TEXT_FAINT : on || hover ? TEXT : TEXT_DIM);
        if (hover) g.setTooltipForNextFrame(font, tooltip, mx, my);
        regions.add(new Region(x, y, 16, 14, () -> {
            if (enabled) action.run();
        }, key));
    }

    private void drawGrid(GuiGraphics g, int mx, int my) {
        int gridH = bodyBottom - bodyY;
        panel(g, gridX, bodyY, gridW, gridH);
        if (groups.isEmpty()) {
            Component msg = CosmeticLibrary.get().available().isEmpty()
                ? Component.translatable("htzcosmetics.screen.loading") : Component.translatable("htzcosmetics.screen.empty");
            g.drawCenteredString(font, msg, gridX + gridW / 2, bodyY + gridH / 2 - 4, TEXT_DIM);
        }

        // Only the cards inside the grid are drawn and clickable; the rest is reached by scrolling.
        List<ThumbnailsRenderState.Thumb> thumbs = new ArrayList<>();
        List<ThumbnailsRenderState.PlayerThumb> players = new ArrayList<>();
        List<OutfitsRenderState.Thumb> outfits = new ArrayList<>();
        float seconds = (System.currentTimeMillis() % 3_600_000L) / 1000.0F;
        int top = bodyY + 1;
        int bottom = bodyBottom - 1;
        int firstRegion = regions.size();
        placeBanner(bottom);
        int listMy = bannerH > 0 && my >= bannerY ? -1 : my; // the cards under the banner are not pointed at
        g.enableScissor(gridX + 1, top, gridX + gridW - 1, bottom);
        emotePointedAt = false;
        tryOn = null;
        tryOnBeside = false;
        tryOnSet = null;
        for (Group group : groups) {
            int groupY = top + group.y() - Math.round(scroll);
            if (groupY + group.height() < top || groupY > bottom) continue;
            drawGroupTitle(g, group, groupY);
            for (int i = 0; i < group.sets().size(); i++) {
                int w = setCardW();
                int x = gridX + GAP + (i % setsPerLine()) * (w + GAP);
                int y = groupY + GROUP_TITLE + (i / setsPerLine()) * (cardH + GAP);
                if (y + cardH < top || y > bottom) continue;
                drawSetCard(g, group.sets().get(i), x, y, w, mx, listMy, thumbs, outfits, seconds);
            }
            for (int i = 0; i < group.items().size(); i++) {
                int x = gridX + GAP + (i % cols) * (cardW + GAP);
                int y = groupY + GROUP_TITLE + (i / cols) * (cardH + GAP);
                if (y + cardH < top || y > bottom) continue;
                CosmeticDefinition def = group.items().get(i);
                if (y >= top && y + cardH <= bottom && NewCosmetics.isNew(def.id())) shownNew.add(def.id());
                if (def.category().isEmote()) drawEmoteCard(g, def, x, y, mx, listMy, players, seconds);
                else drawCard(g, def, x, y, mx, listMy, thumbs, seconds);
                drawStar(g, def, group.shelf(), x, y, mx, listMy);
                drawHideButton(g, def, x, y, mx, listMy);
            }
        }
        if (!thumbs.isEmpty() || !players.isEmpty() || !outfits.isEmpty()) {
            g.guiRenderState.submitPicturesInPictureState(ThumbnailsRenderState.of(thumbs, players, outfits, seconds, gridX + 1, top,
                gridX + gridW - 1, bottom, g.scissorStack.peek()));
        }
        g.disableScissor();
        cutRegions(firstRegion, top, bottom);

        // Scroll bar.
        int max = maxScroll(groups);
        barThumbH = 0;
        if (max > 0) {
            int trackX = scrollBarX();
            barY = top + 2;
            barH = bottom - top - 4;
            barThumbH = Math.max(16, barH * gridH / contentHeight(groups));
            barThumbY = barY + Math.round((barH - barThumbH) * scroll / max);
            boolean hover = draggingBar || onScrollBar(mx, my);
            g.fill(trackX, barY, trackX + SCROLLBAR_W, barY + barH, CHIP);
            g.fill(trackX, barThumbY, trackX + SCROLLBAR_W, barThumbY + barThumbH, hover ? TEXT_DIM : TEXT_FAINT);
        }
        if (bannerH > 0) drawBanner(g, mx, my);
    }

    // ------------------------------------------------------------------ sets of cosmetics

    /**
     * A set: the player wearing it, how much of it is worn, all its pieces and the button to put it on. A click on a
     * piece puts on (or takes off) only that one; anywhere else, the whole set.
     */
    private void drawSetCard(GuiGraphics g, CosmeticSet set, int x, int y, int w, int mx, int my,
                             List<ThumbnailsRenderState.Thumb> thumbs, List<OutfitsRenderState.Thumb> outfits, float seconds) {
        List<CosmeticDefinition> pieces = pieces(set);
        SetPlan plan = OwnCosmetics.plan(set, Presets.locked());
        boolean complete = plan.complete();
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + cardH;
        Rarity best = Rarity.COMMON;
        for (CosmeticDefinition def : pieces) if (def.rarity().compareTo(best) > 0) best = def.rarity();
        int color = rarityColor(best);
        int figureW = Math.min(cardW, w * 45 / 100);
        g.fill(x, y, x + w, y + cardH, hover ? CARD_HOVER : CARD);
        g.fillGradient(x + 1, y + 1, x + figureW, y + cardH - 1, THUMB_BG, mix(THUMB_BG, color, 0.3F));
        g.fill(x, y + cardH - 1, x + w, y + cardH, color);
        if (complete) GuiCompat.outline(g, x, y, w, cardH, WORN);
        if (hover) tryOnSet = set;
        if (skin != null) {
            List<CosmeticRenderUtil.Worn> worn = new ArrayList<>();
            java.util.EnumSet<Category> used = java.util.EnumSet.noneOf(Category.class);
            for (CosmeticDefinition def : pieces) {
                BakedCosmetic baked = CosmeticLibrary.get().baked(def.id());
                if (baked != null && used.add(def.category())) worn.add(new CosmeticRenderUtil.Worn(baked, null, null, 0));
            }
            var playerSkin = skin.get();
            float yawDegrees = hover ? seconds * 60 % 360 : 25 + (float) Math.sin(seconds * 0.8) * 20;
            outfits.add(new OutfitsRenderState.Thumb(playerSkin.slim() ? slimModel : wideModel, playerSkin.texture(), worn,
                x + figureW / 2, y + cardH / 2, figureSize(worn, figureW, cardH - 6), yawDegrees));
        }

        int tx = x + figureW + 4;
        int tw = x + w - 4 - tx;
        marquee(g, font, set.displayName(lang()), tx, y + 4, tw, complete ? WORN : TEXT);
        regions.add(new Region(x, y, w, cardH, () -> wearSet(set, false), "set:" + set.id()));
        int iconsY = y + 15;
        if (!smallCards()) {
            marquee(g, font, Component.translatable("htzcosmetics.set.progress", plan.worn().size(), plan.size()).getString(),
                tx, y + 14, tw, TEXT_FAINT);
            iconsY = y + 25;
        }

        List<String> tintable = new ArrayList<>();
        for (CosmeticDefinition def : plan.worn()) if (def.tint() != null) tintable.add(def.id());
        if (!tintable.isEmpty()) {
            int sx = x + figureW - 15;
            int sy = y + cardH - 16;
            boolean sHover = mx >= sx && mx < sx + 13 && my >= sy && my < sy + 13;
            String first = tintable.get(0);
            g.fill(sx, sy, sx + 13, sy + 13, sHover ? TEXT : 0xFF0E1015);
            g.fill(sx + 1, sy + 1, sx + 12, sy + 12, 0xFF000000 | CosmeticLibrary.get().definition(first).tint().effective(OwnCosmetics.color(first)));
            if (sHover) g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.set.color"), mx, my);
            regions.add(new Region(sx, sy, 13, 13, () -> openSetColor(set, tintable), "set_color:" + set.id()));
        }

        // The button; what it does is also what a click on the card does.
        int by = y + cardH - 16;
        Component label = Component.translatable(complete ? "htzcosmetics.set.take_off" : "htzcosmetics.set.wear");
        boolean onButton = hover && mx >= tx && mx < tx + tw && my >= by && my < by + 13;
        g.fill(tx, by, tx + tw, by + 13, onButton ? CHIP_ON : CHIP);
        marqueeCentered(g, font, label.getString(), tx + tw / 2, by + 3, tw - 4, complete ? 0xFFF08A8A : ACCENT);

        // Every piece, as big as fits.
        int room = by - 2 - iconsY;
        int size = 0;
        int perLine = 1;
        for (int line = 1; line <= pieces.size(); line++) {
            int s = Math.min((tw + 1) / line, (room + 1) / ((pieces.size() + line - 1) / line)) - 1;
            if (s > size) {
                size = s;
                perLine = line;
            }
        }
        size = Math.min(size, 26);
        if (size < 6) return;
        CosmeticDefinition pointed = null;
        for (int i = 0; i < pieces.size(); i++) {
            CosmeticDefinition def = pieces.get(i);
            int px = tx + i % perLine * (size + 1);
            int py = iconsY + i / perLine * (size + 1);
            boolean worn = OwnCosmetics.isEquipped(def.id());
            boolean over = mx >= px && mx < px + size && my >= py && my < py + size;
            g.fill(px, py, px + size, py + size, over ? CHIP_ON : THUMB_BG);
            if (worn) GuiCompat.outline(g, px, py, size, size, WORN);
            BakedCosmetic baked = CosmeticLibrary.get().baked(def.id());
            if (baked != null) {
                thumbs.add(new ThumbnailsRenderState.Thumb(baked, worn ? OwnCosmetics.colors(def.id()) : null, px + size / 2,
                    py + size / 2, def.category() == Category.AURA ? size * 3 / 4 : size + 2, over ? seconds * 90 % 360 : 30));
            }
            regions.add(new Region(px, py, size, size, () -> {
                if (OwnCosmetics.isEquipped(def.id())) OwnCosmetics.unequip(def.id());
                else putOn(def, false);
            }, "set:" + set.id() + ":" + def.id()));
            if (over) pointed = def;
        }
        if (pointed != null) {
            tryOnSet = null;
            tryOn = pointed;
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(pointed.displayName(lang())));
            lines.add(categoryName(pointed.category()));
            for (SetPlan.Blocked b : plan.blocked()) {
                if (b.piece().equals(pointed)) {
                    lines.add(Component.translatable("htzcosmetics.set.blocked_by", b.by().displayName(lang())));
                }
            }
            g.setComponentTooltipForNextFrame(font, lines, mx, my);
        }
    }

    /**
     * How big the player of a set card is drawn: smaller with wide wings or something floating high above the head, so
     * that the whole set stays inside its card. Sizes in model pixels, as {@link OutfitsRenderer} frames the player.
     */
    private static int figureSize(List<CosmeticRenderUtil.Worn> worn, int width, int height) {
        float wide = 22;
        float up = 17;
        for (CosmeticRenderUtil.Worn w : worn) {
            BakedCosmetic c = w.cosmetic();
            // A third more: that size leaves out how the wings are turned.
            if (c.definition().category() == Category.BACK) wide = Math.max(wide, (Math.abs(c.center()[0]) * 2 + c.size()) * 1.33F);
            if (c.definition().category() == Category.HEAD) up = Math.max(up, 4 - c.center()[1]);
        }
        float fit = Math.min(height * Math.min(1, 17 / up), width * OutfitsRenderer.SHOWN / wide);
        return Math.round(Math.max(fit, height * 0.55F));
    }

    /**
     * Puts on what is left of a set, or takes a complete one off (its locked pieces stay). When something locked is in
     * the way it stays too, and the banner says so and offers to replace it.
     */
    private void wearSet(CosmeticSet set, boolean replaceLocked) {
        SetPlan plan = OwnCosmetics.plan(set, Presets.locked());
        String name = set.displayName(lang());
        if (plan.complete()) {
            List<String> ids = new ArrayList<>();
            for (CosmeticDefinition def : plan.worn()) if (!Presets.isLocked(def.id())) ids.add(def.id());
            OwnCosmetics.unequip(ids);
            offeredSet = null;
            showNotice(Component.translatable("htzcosmetics.set.taken_off", name));
            return;
        }
        if (!OwnCosmetics.wear(plan, replaceLocked)) {
            showNotice(Component.translatable("htzcosmetics.screen.full", BackendClient.MAX_EQUIPPED));
            return;
        }
        if (replaceLocked) for (SetPlan.Blocked b : plan.blocked()) Presets.setLocked(b.by().id(), false);
        boolean kept = !replaceLocked && !plan.blocked().isEmpty();
        offeredSet = kept ? set.id() : null;
        showNotice(Component.translatable("htzcosmetics.set.worn", name));
    }

    /** After putting on a cosmetic by hand: offers the rest of its set. */
    private void offerSet(CosmeticDefinition def) {
        if (!ClientState.config().suggestSets) return;
        CosmeticSet set = OwnCosmetics.suggestSet(def.id(), Presets.locked());
        offeredSet = set == null || declinedSets.contains(set.id()) ? null : set.id();
    }

    private CosmeticSet offered() {
        for (CosmeticSet set : CosmeticLibrary.get().sets()) if (set.id().equals(offeredSet)) return set;
        return null;
    }

    private record BannerButton(Component label, int color, Runnable action, String key) {
    }

    private List<BannerButton> bannerButtons(CosmeticSet set, SetPlan plan) {
        List<BannerButton> out = new ArrayList<>();
        int missing = plan.missing().size();
        int blocked = plan.blocked().size();
        if (missing > 0) {
            out.add(new BannerButton(Component.translatable("htzcosmetics.set.wear_rest", missing), WORN,
                () -> wearSet(set, false), "banner:wear"));
        }
        if (blocked > 0) {
            out.add(new BannerButton(Component.translatable("htzcosmetics.set.replace_locked", blocked), 0xFFF0B070,
                () -> wearSet(set, true), "banner:replace"));
        }
        return out;
    }

    /** Works out the banner's place, or closes it when there is nothing left to offer. */
    private void placeBanner(int bottom) {
        bannerH = 0;
        CosmeticSet set = offered();
        SetPlan plan = set == null ? null : OwnCosmetics.plan(set, Presets.locked());
        if (plan == null || plan.worn().isEmpty() && !plan.missing().isEmpty() || plan.missing().isEmpty() && plan.blocked().isEmpty()) {
            offeredSet = null;
            return;
        }
        int lines = 1;
        int x = 0;
        for (BannerButton b : bannerButtons(set, plan)) {
            int w = font.width(b.label()) + 14;
            if (x > 0 && x + w > gridW - 20) {
                lines++;
                x = 0;
            }
            x += w;
        }
        bannerH = 6 + (plan.blocked().isEmpty() ? 12 : 23) + lines * 17;
        bannerY = bottom - bannerH;
    }

    /** Over the end of the list: the set the last cosmetic belongs to, what is locked, and the buttons. */
    private void drawBanner(GuiGraphics g, int mx, int my) {
        CosmeticSet set = offered();
        if (set == null) return;
        SetPlan plan = OwnCosmetics.plan(set, Presets.locked());
        g.nextStratum(); // over the 3D thumbnails
        int x = gridX + 1;
        int right = gridX + gridW - 1;
        g.fill(x, bannerY, right, bannerY + bannerH, 0xF81C1F27);
        g.fill(x, bannerY, right, bannerY + 1, ACCENT);
        regions.add(new Region(x, bannerY, right - x, bannerH, () -> { }, "banner"));
        Icons.draw(g, Icons.HANGER, x + 6, bannerY + 5, ACCENT);
        String name = set.displayName(lang());
        Component title = plan.missing().isEmpty() ? Component.translatable("htzcosmetics.set.kept", name)
            : Component.translatable("htzcosmetics.set.offer", name, plan.worn().size(), plan.size());
        marquee(g, font, title.getString(), x + 19, bannerY + 6, right - x - 36, TEXT);
        int cx = right - 15;
        boolean closeHover = mx >= cx && mx < cx + 13 && my >= bannerY + 2 && my < bannerY + 16;
        g.drawString(font, "×", cx + 4, bannerY + 6, closeHover ? TEXT : TEXT_DIM, false);
        regions.add(new Region(cx, bannerY + 2, 13, 14, () -> {
            declinedSets.add(set.id());
            offeredSet = null;
        }, "banner:close"));
        int y = bannerY + 18;
        if (!plan.blocked().isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (SetPlan.Blocked b : plan.blocked()) {
                names.append(names.isEmpty() ? "" : ", ").append(b.by().displayName(lang()));
            }
            Icons.draw(g, Icons.LOCK, x + 6, y, 0xFFF0B070);
            marquee(g, font, Component.translatable("htzcosmetics.set.locked", names.toString()).getString(), x + 19, y + 1,
                right - x - 24, 0xFFF0B070);
            y += 11;
        }
        y += 1;
        int bx = x + 6;
        for (BannerButton b : bannerButtons(set, plan)) {
            int w = font.width(b.label()) + 10;
            if (bx > x + 6 && bx + w + 4 > x + 6 + gridW - 20) {
                bx = x + 6;
                y += 17;
            }
            bx += chip(g, bx, y, b.label(), b.color(), false, mx, my, b.action(), b.key()) + 4;
        }
    }

    /** A group's title: its name, how many cards it has, and a line up to the edge. */
    private void drawGroupTitle(GuiGraphics g, Group group, int y) {
        boolean on = group.shelf().equals(shelf);
        Component name = group.shelf().title();
        String count = Integer.toString(group.size());
        int x = gridX + GAP;
        int right = scrollBarX() - 2;
        g.fill(x, y + 3, x + 2, y + 13, on ? ACCENT : PANEL_EDGE);
        g.drawString(font, name, x + 6, y + 4, on ? TEXT : TEXT_DIM, false);
        x += 6 + font.width(name) + 5;
        g.drawString(font, count, x, y + 4, TEXT_FAINT, false);
        x += font.width(count) + 6;
        if (x < right) g.fill(x, y + 8, right, y + 9, PANEL_EDGE);
    }

    private int scrollBarX() {
        return gridX + gridW - SCROLLBAR_W - 2;
    }

    /** Over the scroll bar, or right next to it: the bar itself is thin. */
    private boolean onScrollBar(double mx, double my) {
        return barThumbH > 0 && mx >= scrollBarX() - 1 && mx < gridX + gridW && my >= barY && my < barY + barH;
    }

    /** Puts the grabbed point of the scroll bar's handle at {@code my}; the list follows without gliding. */
    private void dragScrollBar(double my) {
        int room = barH - barThumbH;
        if (room <= 0) return;
        scrollTo((my - barGrab - barY) / room * maxScroll(groups));
        scroll = scrollTarget;
    }

    private void drawCard(GuiGraphics g, CosmeticDefinition def, int x, int y, int mx, int my,
                          List<ThumbnailsRenderState.Thumb> thumbs, float seconds) {
        boolean worn = OwnCosmetics.isEquipped(def.id());
        boolean hover = mx >= x && mx < x + cardW && my >= y && my < y + cardH;
        int rc = rarityColor(def.rarity());
        g.fill(x, y, x + cardW, y + cardH, hover ? CARD_HOVER : CARD);
        drawRarity(g, def.rarity(), x, y);
        if (worn) GuiCompat.outline(g, x, y, cardW, cardH, WORN);
        if (def.id().equals(highlightId) && System.currentTimeMillis() < highlightUntil
            && (System.currentTimeMillis() / 200) % 2 == 0) {
            GuiCompat.outline(g, x - 1, y - 1, cardW + 2, cardH + 2, ACCENT);
        }

        if (hover) tryOn = def;

        BakedCosmetic baked = CosmeticLibrary.get().baked(def.id());
        if (baked != null) {
            float spin = hover ? (seconds * 90) % 360 : 30 + (float) Math.sin(seconds * 0.8) * 20;
            thumbs.add(new ThumbnailsRenderState.Thumb(baked, worn ? OwnCosmetics.colors(def.id()) : null,
                x + cardW / 2, y + cardW / 2, cardW - 6, spin));
        }

        marquee(g, font, def.displayName(lang()), x + 4, y + cardW + 3, cardW - 8, TEXT);
        if (!smallCards()) {
            g.drawString(font, font.plainSubstrByWidth(rarityName(def.rarity()).getString(), cardW - 8), x + 4,
                y + cardW + 12, rc, false);
        }
        if (baked != null && !baked.animations().isEmpty()) {
            // Small "animated" badge in the top-left corner of the thumbnail.
            g.fill(x + 2, y + 2, x + 12, y + 12, 0xFF3A3F4D);
            g.drawString(font, "▶", x + 4, y + 3, ACCENT, false);
            if (mx >= x + 2 && mx < x + 12 && my >= y + 2 && my < y + 12) {
                g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.screen.animated"), mx, my);
            }
        }
        if (worn) {
            drawTag(g, Component.translatable("htzcosmetics.screen.worn"), Icons.CHECK, x, y, 0xFF2F6B38, 0xFFD6F5DA);
        } else if (isNew(def.id())) {
            drawTag(g, Component.translatable("htzcosmetics.screen.new"), Icons.STAR, x, y, NEW, 0xFFFFFFFF);
        }
        regions.add(new Region(x, y, cardW, cardH, () -> {
            if (OwnCosmetics.isEquipped(def.id())) OwnCosmetics.unequip(def.id());
            else if (putOn(def, false)) offerSet(def);
        }, "card:" + def.id(), worn ? null : () -> {
            if (putOn(def, true)) offerSet(def);
        }));
        if (worn) drawLock(g, def, x, y, mx, my, hover);
        else if (hover && wornBeside(def)) drawAdd(g, def, x, y, mx, my);
        if (worn && def.tint() != null) {
            // Colour square in the thumbnail's bottom-right corner: opens the colour window (added last: on top).
            int sx = x + cardW - 13;
            int sy = y + cardW - 13;
            boolean sHover = mx >= sx && mx < sx + 11 && my >= sy && my < sy + 11;
            g.fill(sx, sy, sx + 11, sy + 11, sHover ? TEXT : 0xFF0E1015);
            g.fill(sx + 1, sy + 1, sx + 10, sy + 10, 0xFF000000 | def.tint().effective(OwnCosmetics.color(def.id())));
            if (sHover) g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.color.change"), mx, my);
            regions.add(new Region(sx, sy, 11, 11, () -> openColorWindow(def.id()), "color:" + def.id()));
        }
    }

    /** Puts a cosmetic on, instead of or ({@code beside}) together with the others of its type. */
    private boolean putOn(CosmeticDefinition def, boolean beside) {
        boolean done = beside ? OwnCosmetics.add(def) : OwnCosmetics.equip(def);
        if (!done) showNotice(Component.translatable("htzcosmetics.screen.full", BackendClient.MAX_EQUIPPED));
        return done;
    }

    /** Whether something else of its type is worn. */
    private static boolean wornBeside(CosmeticDefinition def) {
        for (String id : EquippedCosmetics.get(ClientState.self())) {
            CosmeticDefinition other = CosmeticLibrary.get().definition(id);
            if (other != null && other.category() == def.category()) return true;
        }
        return false;
    }

    /** A 13x13 button under the tag of a card's thumbnail. @return whether it is pointed at */
    private boolean cornerButton(GuiGraphics g, String[] icon, int color, String tooltip, int x, int y, int mx, int my,
                                 Runnable action, String key) {
        int bx = x + cardW - 15;
        int by = y + 15;
        boolean hover = mx >= bx && mx < bx + 13 && my >= by && my < by + 13;
        g.fill(bx, by, bx + 13, by + 13, hover ? CHIP_ON : 0xC00E1015);
        Icons.draw(g, icon, bx + 2, by + 2, color != 0 ? color : hover ? TEXT : TEXT_DIM);
        if (hover) g.setTooltipForNextFrame(font, Component.translatable(tooltip), mx, my);
        regions.add(new Region(bx, by, 13, 13, action, key));
        return hover;
    }

    /** The padlock of a worn cosmetic: shut ones always, open ones on the card being pointed at. */
    private void drawLock(GuiGraphics g, CosmeticDefinition def, int x, int y, int mx, int my, boolean cardHover) {
        boolean locked = Presets.isLocked(def.id());
        if (!locked && !cardHover) return;
        cornerButton(g, locked ? Icons.LOCK : Icons.UNLOCK, locked ? 0xFFF0B070 : 0,
            locked ? "htzcosmetics.screen.unlock" : "htzcosmetics.screen.lock", x, y, mx, my,
            () -> Presets.setLocked(def.id(), !locked), "lock:" + def.id());
    }

    /** The "+" that wears a cosmetic together with the others of its type, instead of in their place. */
    private void drawAdd(GuiGraphics g, CosmeticDefinition def, int x, int y, int mx, int my) {
        tryOnBeside = cornerButton(g, Icons.PLUS, 0, "htzcosmetics.screen.add", x, y, mx, my, () -> {
            if (putOn(def, true)) offerSet(def);
        }, "add:" + def.id());
    }

    /** A card's thumbnail background: the rarer, the more of its colour. Legendary ones glow softly. */
    private void drawRarity(GuiGraphics g, Rarity rarity, int x, int y) {
        int color = rarityColor(rarity);
        float pulse = rarity == Rarity.LEGENDARY ? 0.5F + 0.5F * (float) Math.sin(System.currentTimeMillis() % 3000 / 3000.0 * 2 * Math.PI) : 0;
        float amount = switch (rarity) {
            case COMMON -> 0.05F;
            case UNCOMMON -> 0.16F;
            case RARE -> 0.20F;
            case EPIC -> 0.26F;
            case LEGENDARY -> 0.32F + 0.12F * pulse;
        };
        g.fillGradient(x + 1, y + 1, x + cardW - 1, y + cardW, THUMB_BG, mix(THUMB_BG, color, amount));
        g.fill(x, y + cardW, x + cardW, y + cardW + 1, color);
        if (rarity == Rarity.LEGENDARY) {
            GuiCompat.outline(g, x, y, cardW, cardH, (int) (60 + 90 * pulse) << 24 | color & 0xFFFFFF);
        }
    }

    /** Opaque mix of two colours: {@code amount} 0 = {@code a}, 1 = {@code b}. */
    static int mix(int a, int b, float amount) {
        int out = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int from = a >> shift & 255;
            out |= Math.round(from + ((b >> shift & 255) - from) * amount) << shift;
        }
        return out;
    }

    /** A tag in the thumbnail's top-right corner: a short text, or an icon where the card is too narrow for it. */
    private void drawTag(GuiGraphics g, Component text, String[] icon, int x, int y, int background, int color) {
        int w = font.width(text) + 6;
        boolean fits = w <= cardW - 16;
        if (!fits) w = Icons.SIZE + 2;
        g.fill(x + cardW - w - 2, y + 2, x + cardW - 2, y + (fits ? 12 : 13), background);
        if (fits) g.drawString(font, text, x + cardW - w + 1, y + 3, color, false);
        else Icons.draw(g, icon, x + cardW - w - 1, y + 3, color);
    }

    /** The star in the thumbnail's bottom-left corner: on favourites, and on the card being pointed at. */
    private void drawStar(GuiGraphics g, CosmeticDefinition def, Shelf in, int x, int y, int mx, int my) {
        boolean favorite = Presets.isFavoriteCosmetic(def.id());
        boolean cardHover = mx >= x && mx < x + cardW && my >= y && my < y + cardH;
        if (!favorite && !cardHover) return;
        int sx = x + 2;
        int sy = y + cardW - 14;
        boolean hover = mx >= sx && mx < sx + 13 && my >= sy && my < sy + 13;
        g.fill(sx, sy, sx + 13, sy + 13, hover ? CHIP_ON : 0xC00E1015);
        Icons.draw(g, Icons.STAR, sx + 2, sy + 2, favorite ? ACCENT : hover ? TEXT : TEXT_DIM);
        if (hover) {
            g.setTooltipForNextFrame(font, Component.translatable(favorite ? "htzcosmetics.screen.favorite_remove"
                : "htzcosmetics.screen.favorite_add"), mx, my);
        }
        regions.add(new Region(sx, sy, 13, 13, () -> toggleFavorite(def, in), "star:" + def.id()));
    }

    /**
     * The cape in the thumbnail's bottom-right corner (beside the colour square, if any) of back cosmetics and auras: on
     * worn ones, on the card being pointed at, and lit on those where the player chose something. Opens the "cape and elytra" window.
     */
    private void drawHideButton(GuiGraphics g, CosmeticDefinition def, int x, int y, int mx, int my) {
        if (!HideChoice.isFor(def)) return;
        boolean chosen = !Presets.hideChoice(def.id()).isEmpty();
        boolean worn = OwnCosmetics.isEquipped(def.id());
        boolean cardHover = mx >= x && mx < x + cardW && my >= y && my < y + cardH;
        if (!chosen && !worn && !cardHover) return;
        int bx = x + cardW - (worn && def.tint() != null ? 28 : 15);
        int by = y + cardW - 14;
        boolean hover = mx >= bx && mx < bx + 13 && my >= by && my < by + 13;
        g.fill(bx, by, bx + 13, by + 13, hover ? CHIP_ON : 0xC00E1015);
        Icons.draw(g, Icons.CAPE, bx + 2, by + 2, chosen ? ACCENT : hover ? TEXT : TEXT_DIM);
        if (hover) g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.hide.open"), mx, my);
        regions.add(new Region(bx, by, 13, 13, () -> openHideWindow(def.id()), "hide:" + def.id()));
    }

    /** Adds or removes a favourite. The cards below the favourites stay where they are on the screen. */
    private void toggleFavorite(CosmeticDefinition def, Shelf in) {
        Group before = group(groups(), in);
        if (!Presets.toggleFavoriteCosmetic(def.id())) {
            showNotice(Component.translatable("htzcosmetics.screen.favorite_full"));
            return;
        }
        groups = groups();
        Group after = group(groups, in);
        if (in.category() == null || before == null || after == null) return;
        scroll += after.y() - before.y();
        scrollTarget += after.y() - before.y();
    }

    /** An emote's card: the player doing it, and which wheel slot holds it. Click: choose the slot. */
    private void drawEmoteCard(GuiGraphics g, CosmeticDefinition def, int x, int y, int mx, int my,
                               List<ThumbnailsRenderState.PlayerThumb> players, float seconds) {
        int slot = Emotes.slotOf(def.id());
        boolean hover = mx >= x && mx < x + cardW && my >= y && my < y + cardH;
        int rc = rarityColor(def.rarity());
        g.fill(x, y, x + cardW, y + cardH, hover ? CARD_HOVER : CARD);
        drawRarity(g, def.rarity(), x, y);
        if (slot >= 0) GuiCompat.outline(g, x, y, cardW, cardH, WORN);
        if (hover) {
            previewEmote = def.id();
            emotePointedAt = true;
        }

        BakedCosmetic baked = CosmeticLibrary.get().baked(def.id());
        if (baked != null && skin != null) {
            var playerSkin = skin.get();
            float spin = hover ? 25 + (float) Math.sin(seconds * 0.8) * 20 : 25;
            players.add(new ThumbnailsRenderState.PlayerThumb(playerSkin.slim() ? slimModel : wideModel,
                playerSkin.texture(), baked, x + cardW / 2, y + cardW / 2, cardW - 6, spin));
        }
        marquee(g, font, def.displayName(lang()), x + 4, y + cardW + 3, cardW - 8, TEXT);
        if (!smallCards()) {
            g.drawString(font, font.plainSubstrByWidth(rarityName(def.rarity()).getString(), cardW - 8), x + 4,
                y + cardW + 12, rc, false);
        }
        if (slot >= 0) {
            drawTag(g, Component.translatable("htzcosmetics.screen.wheel_slot", Emotes.slotLabel(slot)), Icons.CHECK, x, y,
                0xFF2F6B38, 0xFFD6F5DA);
        } else if (isNew(def.id())) {
            drawTag(g, Component.translatable("htzcosmetics.screen.new"), Icons.STAR, x, y, NEW, 0xFFFFFFFF);
        }
        regions.add(new Region(x, y, cardW, cardH, () -> openSlotWindow(def.id()), "card:" + def.id()));
    }

    /** Opens the emote wheel over the wardrobe, to put an emote into one of its slots. */
    public void openSlotWindow(String id) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(id);
        if (def == null || !def.category().isEmote()) return;
        equippedWindow = false;
        colorFor = null;
        slotFor = id;
        previewEmote = id;
        // Start at the emote's page, or else at the first one with room.
        int slot = Emotes.slotOf(id);
        if (slot < 0) slot = Emotes.wheel().indexOf("");
        slotPage = Math.max(0, slot) / Limits.EMOTE_SLOTS;
        slotRing = new EmoteRing();
        search.setFocused(false); // the number keys choose a slot
        setFocused(null);
    }

    public String slotWindowFor() {
        return slotFor;
    }

    /** The emote wheel, as in the game, with the emote to put in the middle: a click on a slot puts it there. */
    private void drawSlotWindow(GuiGraphics g, int mx, int my) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(slotFor);
        if (def == null) {
            slotFor = null;
            return;
        }
        g.fill(0, 0, width, height, 0xD8000000);
        slotRing.place(width, height);
        int hovered = slotRing.contains(mx, my) ? slotRing.slotAt(mx, my) : -1;
        int current = Emotes.slotOf(def.id());
        List<CosmeticDefinition> slots = EmoteWheelScreen.slots(slotPage);
        CosmeticDefinition there = hovered < 0 ? null : slots.get(hovered);
        boolean here = hovered >= 0 && current == slotPage * Limits.EMOTE_SLOTS + hovered;
        if (hovered >= 0) slots.set(hovered, def); // how it would look
        var playerSkin = skin == null ? null : skin.get();
        slotRing.draw(g, slots, hovered, hovered >= 0 ? hovered : current - slotPage * Limits.EMOTE_SLOTS, def,
            rarityColor(def.rarity()), false,
            playerSkin == null ? null : new EmoteRing.Player(playerSkin.slim() ? slimModel : wideModel, playerSkin),
            width, height, font);
        for (int i = 0; i < Limits.EMOTE_SLOTS; i++) {
            int slot = slotPage * Limits.EMOTE_SLOTS + i;
            if (slots.get(i) == null) slotRing.drawPlus(g, i, TEXT_DIM);
            int[] c = slotRing.slotPosition(i);
            regions.add(new Region(c[0] - 8, c[1] - 8, 16, 16, () -> putInSlot(slot), "slot:" + slot));
        }
        slotRing.drawTexts(g, font, def.displayName(lang()), TEXT,
            hovered < 0 ? rarityName(def.rarity()).getString()
                : Component.translatable("htzcosmetics.screen.wheel_slot_number", hovered + 1).getString(),
            hovered < 0 ? rarityColor(def.rarity()) : ACCENT);

        // Around it: what a click does, the pages, taking the emote out and closing.
        int room = slotRing.left() - 12;
        if (room >= 50) {
            int y = EmoteRing.paragraphs(g, font, Component.translatable("htzcosmetics.screen.wheel_title").getString(), 8, 10,
                room, TEXT);
            Component text = hovered < 0 ? Component.translatable("htzcosmetics.screen.wheel_hint")
                : here ? Component.translatable("htzcosmetics.screen.wheel_here")
                : there == null ? Component.translatable("htzcosmetics.screen.wheel_free")
                : Component.translatable("htzcosmetics.screen.wheel_replace", there.displayName(lang()));
            EmoteRing.paragraphs(g, font, text.getString(), 8, y, room, hovered < 0 ? TEXT_DIM : ACCENT);
        }
        EmoteRing.drawPages(g, font, width - 8, 6, slotPage, mx, my);
        Component saved = Component.translatable("htzcosmetics.pages.button");
        slotButton(g, width - 8 - EmoteRing.buttonWidth(font, saved.getString()), 6 + EmoteRing.BAR_H + 4, saved, TEXT_DIM, mx, my,
            () -> minecraft.setScreen(new EmotePagesScreen(this, slotPage, to -> slotPage = to)), "slot:saved_pages");
        int by = height - EmoteRing.BAR_H - 6;
        if (current >= 0) {
            slotButton(g, 8, by, Component.translatable("htzcosmetics.screen.wheel_remove"), 0xFFF08A8A, mx, my, () -> {
                Emotes.unassign(def.id());
                slotFor = null;
            }, "slot:remove");
        }
        Component close = Component.translatable("htzcosmetics.wheel.close");
        slotButton(g, width - 8 - EmoteRing.buttonWidth(font, close.getString()), by, close, TEXT_DIM, mx, my,
            () -> slotFor = null, "slot:close");
    }

    private void slotButton(GuiGraphics g, int x, int y, Component label, int color, int mx, int my, Runnable action,
                            String key) {
        int w = EmoteRing.buttonWidth(font, label.getString());
        boolean hover = mx >= x && mx < x + w && my >= y && my < y + EmoteRing.BAR_H;
        EmoteRing.button(g, font, label.getString(), x, y, hover ? TEXT : color);
        regions.add(new Region(x, y, w, EmoteRing.BAR_H, action, key));
    }

    /** Puts the emote of the open wheel in {@code slot} and closes the wheel. */
    private void putInSlot(int slot) {
        Emotes.assign(slot, CosmeticLibrary.get().definition(slotFor));
        slotFor = null;
    }

    /** A click on the open wheel. @return false if it is on neither the ring nor the pages */
    private boolean clickSlotWindow(double mx, double my) {
        int target = EmoteRing.pageAt(width - 8, 6, slotPage, mx, my);
        if (target >= 0) {
            slotPage = target;
            return true;
        }
        if (!slotRing.contains(mx, my)) return false;
        int slot = slotRing.slotAt(mx, my);
        if (slot >= 0) putInSlot(slotPage * Limits.EMOTE_SLOTS + slot);
        return true;
    }

    private void drawPreview(GuiGraphics g, int mx, int my) {
        int h = bodyBottom - bodyY;
        panel(g, previewX, bodyY, previewW, h);
        int areaTop = bodyY + 14;
        int areaBottom = bodyBottom - FOOTER;
        if (skin != null) {
            var playerSkin = skin.get();
            var model = playerSkin.slim() ? slimModel : wideModel;
            List<CosmeticRenderUtil.Worn> worn = new ArrayList<>();
            BakedCosmetic trying = tryOn == null || OwnCosmetics.isEquipped(tryOn.id()) ? null
                : CosmeticLibrary.get().baked(tryOn.id());
            // As a click would leave it: what is locked stays.
            List<String> entries = tryOnSet != null ? OwnCosmetics.preview(OwnCosmetics.plan(tryOnSet, Presets.locked()), false)
                : trying != null ? OwnCosmetics.preview(tryOn, tryOnBeside) : OwnCosmetics.entries();
            for (String text : entries) {
                EquippedEntry e = EquippedEntry.parse(text);
                BakedCosmetic b = e == null ? null : CosmeticLibrary.get().baked(e.id());
                if (b != null) worn.add(new CosmeticRenderUtil.Worn(b, e.colors(), null, 0));
            }
            BakedCosmetic emote = (selectedCategory() == Category.EMOTE || emotePointedAt) && previewEmote != null
                ? CosmeticLibrary.get().baked(previewEmote) : null;
            if (emote != null) worn.add(new CosmeticRenderUtil.Worn(emote, null, null, 0));
            float seconds = (System.currentTimeMillis() % 3_600_000L) / 1000.0F;
            drawBackdrop(g, previewX + 1, bodyY + 1, previewX + previewW - 1, areaTop, areaBottom);
            g.guiRenderState.submitPicturesInPictureState(PlayerPreviewRenderState.of(model, playerSkin.texture(), worn,
                yaw, pitch, seconds, zoom, panX, panY, previewX + 2, areaTop, previewX + previewW - 2, areaBottom,
                g.scissorStack.peek()));
            boolean tryingSet = tryOnSet != null && !OwnCosmetics.plan(tryOnSet, Presets.locked()).missing().isEmpty();
            drawPreviewControls(g, mx, my, trying != null || tryingSet);
            if (trying != null || tryingSet) {
                String text = Component.translatable("htzcosmetics.screen.trying",
                    (tryingSet ? tryOnSet.displayName(lang()) : tryOn.displayName(lang()))).getString();
                marquee(g, font, text, previewX + 20, bodyY + 5, previewW - 25, ACCENT);
            }
        }

        // Front / Back / Spin
        Component[] labels = {Component.translatable("htzcosmetics.screen.front"),
            Component.translatable("htzcosmetics.screen.back"), Component.translatable("htzcosmetics.screen.spin")};
        PreviewMode[] modes = {PreviewMode.FRONT, PreviewMode.BACK, PreviewMode.SPIN};
        String[][] icons = {Icons.FRONT, Icons.BACK, Icons.SPIN};
        int total = -3;
        for (Component l : labels) total += font.width(l) + 13;
        boolean texts = total <= previewW - 6; // icons where the texts do not fit
        if (!texts) total = 3 * 19 - 3;
        int x = previewX + (previewW - total) / 2;
        for (int i = 0; i < 3; i++) {
            PreviewMode mode = modes[i];
            Runnable show = () -> {
                previewMode = mode;
                if (mode == PreviewMode.FRONT) yaw = 0;
                if (mode == PreviewMode.BACK) yaw = 180;
                pitch = 0;
            };
            String key = "preview:" + mode.name().toLowerCase(Locale.ROOT);
            if (texts) {
                x += chip(g, x, areaBottom + 4, labels[i], TEXT, previewMode == mode, mx, my, show, key) + 3;
            } else {
                iconButton(g, x, areaBottom + 4, icons[i], previewMode == mode, true, labels[i], mx, my, show, key);
                x += 19;
            }
        }

        // Equipped and Sets buttons; next to Sets: undo, random outfit, take everything off.
        int count = EquippedCosmetics.get(ClientState.self()).size();
        Component skins = Component.translatable("htzcosmetics.skins.button");
        int skinsW = Math.min(font.width(skins) + 12, (previewW - 8) / 2);
        footerButton(g, previewX + 4, bodyBottom - 70, previewW - 10 - skinsW, Component.translatable("htzcosmetics.screen.equipped_button", count), mx, my,
            this::openEquippedWindow, "equipped_button");
        footerButton(g, previewX + previewW - 4 - skinsW, bodyBottom - 70, skinsW, skins, mx, my,
            () -> minecraft.setScreen(new SkinsScreen(this)), "skins_button");
        int sy = bodyBottom - 52;
        footerButton(g, previewX + 4, sy, previewW - 8 - 3 * 18, Component.translatable("htzcosmetics.sets.button", Presets.outfits().size()),
            mx, my, this::openSetsWindow, "sets_button");
        int ix = previewX + previewW - 4 - 3 * 18 + 2;
        iconButton(g, ix, sy + 1, Icons.UNDO, false, OwnCosmetics.canUndo(),
            Component.translatable("htzcosmetics.screen.undo"), mx, my, OwnCosmetics::undo, "undo");
        iconButton(g, ix + 18, sy + 1, Icons.DICE, false, !CosmeticLibrary.get().available().isEmpty(),
            Component.translatable("htzcosmetics.screen.random"), mx, my, () -> OwnCosmetics.wearRandom(Presets.locked()), "random");
        iconButton(g, ix + 36, sy + 1, Icons.CLEAR, false, count > 0,
            Component.translatable("htzcosmetics.screen.clear"), mx, my, OwnCosmetics::unequipAll, "clear");

        // Armour: which pieces of your own armour to hide (synced, so other players with the mod see it too).
        int ay = bodyBottom - 32;
        int hiddenCount = ArmorPieces.count(OwnCosmetics.hiddenArmor());
        Component armor = hiddenCount == 0 ? Component.translatable("htzcosmetics.armor.button_shown")
            : hiddenCount == ArmorPieces.PIECES.length ? Component.translatable("htzcosmetics.armor.button_hidden")
            : Component.translatable("htzcosmetics.armor.button_some", hiddenCount, ArmorPieces.PIECES.length);
        int aw = Math.min(previewW - 8, 13 + font.width(armor));
        boolean aHover = mx >= previewX + 4 && mx < previewX + 4 + aw && my >= ay && my < ay + 11;
        tickBox(g, previewX + 5, ay + 1, hiddenCount > 0, aHover, true);
        marquee(g, font, armor.getString(), previewX + 17, ay + 2, previewW - 22, hiddenCount > 0 || aHover ? TEXT : TEXT_DIM);
        if (aHover) g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.armor.button_tooltip"), mx, my);
        regions.add(new Region(previewX + 4, ay, aw, 11, this::openArmorWindow, "armor_button"));

        boolean showNotice = notice != null && System.currentTimeMillis() < noticeUntil;
        marquee(g, font, (showNotice ? notice : statusText()).getString(), previewX + 5, bodyBottom - 14, previewW - 10,
            showNotice ? ACCENT : statusColor());
    }

    /**
     * Behind the player: a wall, a floor, soft light from above and a round platform under the feet. The platform
     * follows the zoom, the movement and the tilt of the preview.
     */
    private void drawBackdrop(GuiGraphics g, int x0, int y0, int x1, int areaTop, int y1) {
        float k = PlayerPreviewRenderer.scale(x1 - x0 - 2, y1 - areaTop, zoom);
        float tilt = (float) Math.toRadians(pitch);
        float cx = (x0 + x1) / 2.0F + panX;
        float cy = (areaTop + y1) / 2.0F + panY;
        float feet = cy + k * PlayerPreviewRenderer.FEET * (float) Math.cos(tilt);
        int horizon = Math.round(Math.max(y0, Math.min(y1, feet - k * 3)));
        g.fillGradient(x0, y0, x1, horizon, 0xFF161922, 0xFF2B3244);
        g.fillGradient(x0, horizon, x1, y1, 0xFF232938, 0xFF13151B);
        for (int i = 1; i <= 3; i++) ellipse(g, cx, cy - k * 2, k * 7 * i, k * 11 * i, 0x0AFFFFFF, x0, y0, x1, horizon);
        float flat = 0.2F + 0.8F * Math.abs((float) Math.sin(tilt));
        ellipse(g, cx, feet + Math.max(1, k * 0.8F), k * 11, k * 11 * flat, 0xFF171B26, x0, y0, x1, y1);
        ellipse(g, cx, feet, k * 11, k * 11 * flat, 0xFF55607A, x0, y0, x1, y1);
        ellipse(g, cx, feet, k * 10.2F, k * 10.2F * flat, 0xFF3B4459, x0, y0, x1, y1);
        ellipse(g, cx, feet, k * 6, k * 6 * flat, 0x50000000, x0, y0, x1, y1); // the player's shadow
    }

    /** A filled ellipse, cut at the given rectangle. */
    private static void ellipse(GuiGraphics g, float cx, float cy, float rx, float ry, int color, int x0, int y0, int x1, int y1) {
        int from = Math.max(y0, Math.round(cy - ry));
        int to = Math.min(y1, Math.round(cy + ry));
        for (int y = from; y < to; y++) {
            float d = (y + 0.5F - cy) / ry;
            float half = rx * (float) Math.sqrt(Math.max(0, 1 - d * d));
            int left = Math.max(x0, Math.round(cx - half));
            int right = Math.min(x1, Math.round(cx + half));
            if (left < right) g.fill(left, y, right, y + 1, color);
        }
    }

    /** A 9x9 tick box. */
    private static void tickBox(GuiGraphics g, int x, int y, boolean ticked, boolean hover, boolean enabled) {
        g.fill(x, y, x + 9, y + 9, !enabled ? TEXT_FAINT : hover ? TEXT : TEXT_DIM);
        g.fill(x + 1, y + 1, x + 8, y + 8, ticked ? WORN : THUMB_BG);
        if (ticked) g.fill(x + 3, y + 3, x + 6, y + 6, 0xFF0E1015);
    }

    private void footerButton(GuiGraphics g, int bx, int by, int w, Component label, int mx, int my, Runnable action, String key) {
        boolean hover = mx >= bx && mx < bx + w && my >= by && my < by + 16;
        g.fill(bx, by, bx + w, by + 16, hover ? CHIP_ON : CHIP);
        GuiCompat.outline(g, bx, by, w, 16, PANEL_EDGE);
        marqueeCentered(g, font, label.getString(), bx + w / 2, by + 4, w - 4, TEXT);
        regions.add(new Region(bx, by, w, 16, action, key));
    }

    private void showNotice(Component text) {
        notice = text;
        noticeUntil = System.currentTimeMillis() + 4000;
    }

    /** Top row of the preview: a "?" with the mouse controls, and a reset button once zoomed or moved (that place names the cosmetic
     * being tried on, if any). */
    private void drawPreviewControls(GuiGraphics g, int mx, int my, boolean trying) {
        int hx = previewX + 4;
        int hy = bodyY + 3;
        boolean helpHover = mx >= hx && mx < hx + 12 && my >= hy && my < hy + 11;
        g.fill(hx, hy, hx + 12, hy + 11, helpHover ? CHIP_ON : CHIP);
        g.drawString(font, "?", hx + 4, hy + 2, helpHover ? TEXT : TEXT_DIM, false);
        if (helpHover) {
            g.setComponentTooltipForNextFrame(font, List.of(
                Component.translatable("htzcosmetics.screen.help_rotate"),
                Component.translatable("htzcosmetics.screen.help_move"),
                Component.translatable("htzcosmetics.screen.help_zoom")), mx, my);
        }
        if (!trying && (zoom != 1.0F || panX != 0 || panY != 0 || pitch != 0)) {
            Component reset = Component.translatable("htzcosmetics.screen.reset_view");
            int rw = font.width(reset) + 10;
            chip(g, previewX + previewW - 4 - rw, bodyY + 2, reset, TEXT_DIM, false, mx, my, this::resetView, "preview:reset");
        }
    }

    private void resetView() {
        pitch = 0;
        zoom = 1.0F;
        panX = 0;
        panY = 0;
    }

    private void drawEquippedWindow(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, width, height, 0xB0000000);
        List<String> ids = EquippedCosmetics.get(ClientState.self());
        int w = Math.min(260, width - 40);
        int rowH = 26;
        int listH = Math.max(rowH, Math.min(Math.max(1, ids.size()) * rowH, height - 60));
        int h = 34 + listH + 6;
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        panel(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CHIP);
        g.drawString(font, Component.translatable("htzcosmetics.screen.equipped_title"), x + 8, y + 6, TEXT, false);
        int cx = x + w - 16;
        boolean closeHover = mx >= cx && mx < cx + 12 && my >= y + 4 && my < y + 16;
        g.drawString(font, "×", cx + 3, y + 6, closeHover ? TEXT : TEXT_DIM, false);
        regions.add(new Region(cx, y + 2, 14, 16, () -> equippedWindow = false));
        if (!tintableWorn().isEmpty()) {
            Component colours = Component.translatable("htzcosmetics.apply.open");
            int cw = font.width(colours) + 10;
            chip(g, cx - 6 - cw, y + 3, colours, ACCENT, false, mx, my, () -> openApplyWindow(null), "window:colours");
        }

        int top = y + 26;
        int content = ids.size() * rowH;
        equippedScroll = Math.max(0, Math.min(equippedScroll, content - listH));
        int ry = top - equippedScroll;
        int firstRegion = regions.size();
        int listMx = my >= top && my < top + listH ? mx : -1;
        g.enableScissor(x + 1, top, x + w - 1, top + listH);
        if (ids.isEmpty()) {
            g.drawString(font, Component.translatable("htzcosmetics.screen.equipped_empty"), x + 10, ry + 6, TEXT_DIM, false);
        }
        for (String id : ids) {
            CosmeticDefinition def = CosmeticLibrary.get().definition(id);
            String name = def != null ? def.displayName(lang()) : id;
            int color = def != null ? rarityColor(def.rarity()) : TEXT_DIM;
            g.fill(x + 6, ry, x + w - 6, ry + rowH - 2, CARD);
            g.fill(x + 6, ry, x + 8, ry + rowH - 2, color);
            if (def != null) g.drawString(font, categoryName(def.category()), x + 12, ry + 13, TEXT_FAINT, false);

            Component remove = Component.translatable("htzcosmetics.screen.remove");
            int rw = font.width(remove) + 10;
            int bx = x + w - 10 - rw;
            chip(g, bx, ry + 5, remove, 0xFFF08A8A, false, listMx, my, () -> OwnCosmetics.unequip(id), "window:remove:" + id);
            int nameEnd = bx;
            if (def != null) {
                Component go = Component.translatable("htzcosmetics.screen.go");
                int gw = font.width(go) + 10;
                chip(g, bx - 4 - gw, ry + 5, go, TEXT, false, listMx, my, () -> goTo(def), "window:go:" + id);
                nameEnd = bx - 4 - gw - 20;
                boolean locked = Presets.isLocked(id);
                iconButton(g, nameEnd, ry + 5, locked ? Icons.LOCK : Icons.UNLOCK, locked, true,
                    Component.translatable(locked ? "htzcosmetics.screen.unlock" : "htzcosmetics.screen.lock"), listMx, my,
                    () -> Presets.setLocked(id, !locked), "window:lock:" + id);
                if (HideChoice.isFor(def)) {
                    nameEnd -= 18;
                    iconButton(g, nameEnd, ry + 5, Icons.CAPE, !Presets.hideChoice(id).isEmpty(), true,
                        Component.translatable("htzcosmetics.hide.open"), listMx, my, () -> openHideWindow(id), "window:hide:" + id);
                }
                if (def.tint() != null) {
                    nameEnd -= 18;
                    int sx = nameEnd;
                    boolean sHover = listMx >= sx && listMx < sx + 14 && my >= ry + 5 && my < ry + 19;
                    g.fill(sx, ry + 5, sx + 14, ry + 19, sHover ? TEXT : 0xFF0E1015);
                    g.fill(sx + 1, ry + 6, sx + 13, ry + 18, 0xFF000000 | def.tint().effective(OwnCosmetics.color(id)));
                    regions.add(new Region(sx, ry + 5, 14, 14, () -> openColorWindow(id), "window:color:" + id));
                }
            }
            marquee(g, font, name, x + 12, ry + 3, nameEnd - x - 18, color);
            ry += rowH;
        }
        g.disableScissor();
        cutRegions(firstRegion, top, top + listH);
        listBar(g, x + w - 4, top, listH, content, equippedScroll);
    }

    /** What was added since {@code first} in a scrolled list is only clickable where it shows. */
    private void cutRegions(int first, int top, int bottom) {
        for (int r = regions.size() - 1; r >= first; r--) {
            Region c = regions.get(r);
            int y0 = Math.max(c.y(), top);
            int y1 = Math.min(c.y() + c.h(), bottom);
            if (y1 <= y0) regions.remove(r);
            else regions.set(r, new Region(c.x(), y0, c.w(), y1 - y0, c.action(), c.key(), c.alt()));
        }
    }

    /** The scroll bar of a window's list, if it does not fit. */
    private static void listBar(GuiGraphics g, int x, int top, int listH, int content, int scrolled) {
        if (content <= listH) return;
        int thumbH = Math.max(12, listH * listH / content);
        int thumbY = top + (listH - thumbH) * scrolled / (content - listH);
        g.fill(x, top, x + 3, top + listH, CHIP);
        g.fill(x, thumbY, x + 3, thumbY + thumbH, TEXT_FAINT);
    }


    /** Opens the colour window for the worn pieces of a set: each takes the colour if it allows it. */
    private void openSetColor(CosmeticSet set, List<String> pieces) {
        String shown = pieces.get(0);
        for (String id : pieces) {
            if (CosmeticLibrary.get().definition(id).tint().free()) { // the one with most to choose from
                shown = id;
                break;
            }
        }
        openColorWindow(shown);
        colorSet = set;
        colorTargets = List.copyOf(pieces);
        chooseColorPart(0); // a set only changes the main colours
    }

    /** A colour chosen in the colour window (null = the default one). */
    private void pickColor(Integer rgb) {
        if (colorSet == null) OwnCosmetics.setColor(colorFor, colorPart, rgb);
        else OwnCosmetics.applyColor(colorTargets, rgb);
    }

    /** Opens the colour window for a worn cosmetic whose colour players may change. */
    public void openColorWindow(String id) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(id);
        if (def == null || def.tint() == null || !OwnCosmetics.isEquipped(id)) return;
        equippedWindow = false;
        skinPicker = false;
        colorSet = null;
        colorFor = id;
        chooseColorPart(0);
    }

    /** The colours of the open cosmetic that players can change: the main one, then what its secondary ones look like. */
    private int[] colorParts(CosmeticDefinition def) {
        int[] more = colorSet != null ? new int[0] : TintCache.zones(CosmeticLibrary.get().baked(def.id())).colors();
        int[] all = new int[1 + more.length];
        all[0] = def.tint().defaultColor();
        System.arraycopy(more, 0, all, 1, more.length);
        return all;
    }

    /** Chooses which colour of the cosmetic the colour window changes. */
    private void chooseColorPart(int part) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(colorFor);
        int[] parts = colorParts(def);
        colorPart = part < parts.length ? part : 0;
        Integer chosen = OwnCosmetics.colors(colorFor).get(colorPart);
        wheelTo(colorPart == 0 ? def.tint().effective(chosen) : chosen != null ? chosen : parts[colorPart]);
    }

    /** Darkens the menu around an open window, but not the player in the preview, to see the colours change. */
    private void dimAroundPreview(GuiGraphics g) {
        int bottom = bodyBottom - FOOTER;
        g.fill(0, 0, width, bodyY, 0xB0000000);
        g.fill(0, bodyY, previewX, bottom, 0xB0000000);
        g.fill(previewX + previewW, bodyY, width, bottom, 0xB0000000);
        g.fill(0, bottom, width, height, 0xB0000000);
    }

    /** Puts the colour wheel's marks on a colour. */
    private void wheelTo(int rgb) {
        float[] hsv = toHsv(rgb);
        wheelHue = hsv[0];
        wheelSat = hsv[1];
        wheelVal = hsv[2];
    }

    public String colorWindowFor() {
        return colorFor;
    }

    /** Centre of the colour wheel in the last frame (GUI coordinates), for the automated in-game test. */
    public int[] wheelCenter() {
        return new int[]{wheelX, wheelY};
    }

    private void drawColorWindow(GuiGraphics g, int mx, int my) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(colorFor);
        if (def == null || def.tint() == null || !OwnCosmetics.isEquipped(colorFor)) {
            colorFor = null;
            return;
        }
        if (skinPicker) {
            drawSkinPicker(g, mx, my);
            return;
        }
        var tint = def.tint();
        int[] parts = colorParts(def);
        if (colorPart >= parts.length) colorPart = 0; // the cosmetic was published again with other colours
        var colors = OwnCosmetics.colors(colorFor);
        Integer chosen = colors.get(colorPart);
        int byDefault = parts[colorPart];
        int current = colorPart == 0 ? tint.effective(chosen) : chosen != null ? chosen : byDefault;

        int sw = 16; // swatch size
        int perRow = 8;
        int swatches = 1 + tint.palette().length;
        int rows = (swatches + perRow - 1) / perRow;
        int w = Math.min(260, width - 40);
        List<Integer> favorites = Presets.favoriteColors();
        int favRows = Math.max(1, (favorites.size() + perRow - 1) / perRow);
        int favH = 14 + favRows * (sw + 4) + 22;
        int partsH = parts.length > 1 ? 20 : 0;
        int h = 30 + partsH + rows * (sw + 4) + 8 + (tint.free() ? WHEEL_R * 2 + 26 : 0) + favH + 6;
        int x = Math.min((width - w) / 2, previewX - w - 4);
        if (x >= 4) {
            dimAroundPreview(g);
        } else {
            x = (width - w) / 2;
            g.fill(0, 0, width, height, 0xB0000000);
        }
        int y = Math.max(2, (height - h) / 2);
        panel(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CHIP);
        marquee(g, font, Component.translatable("htzcosmetics.color.title", colorSet != null
            ? Component.translatable("htzcosmetics.color.set", colorSet.displayName(lang()), colorTargets.size()).getString()
            : def.displayName(lang())).getString(),
            x + 8, y + 6, w - 30, TEXT);
        int cx = x + w - 16;
        boolean closeHover = mx >= cx && mx < cx + 12 && my >= y + 4 && my < y + 16;
        g.drawString(font, "×", cx + 3, y + 6, closeHover ? TEXT : TEXT_DIM, false);
        regions.add(new Region(cx, y + 2, 14, 16, () -> colorFor = null, "color:close"));

        // Swatches: the default colour first (marked), then the palette.
        int sx0 = x + 10;
        int sy = y + 28 + partsH;
        if (parts.length > 1) drawColorParts(g, parts, tint.effective(colors.main()), sx0, y + 26, w - 20, mx, my);
        for (int i = 0; i < swatches; i++) {
            int rgb = i == 0 ? byDefault : tint.palette()[i - 1];
            int px = sx0 + (i % perRow) * (sw + 4);
            int py = sy + (i / perRow) * (sw + 4);
            boolean selected = i == 0 ? chosen == null : chosen != null && chosen == rgb;
            boolean hover = mx >= px && mx < px + sw && my >= py && my < py + sw;
            g.fill(px - 1, py - 1, px + sw + 1, py + sw + 1, selected ? ACCENT : hover ? TEXT : 0xFF0E1015);
            g.fill(px + 1, py + 1, px + sw - 1, py + sw - 1, 0xFF000000 | rgb);
            if (i == 0) g.drawString(font, "★", px + 4, py + 4, contrast(rgb), false);
            if (hover) {
                g.setTooltipForNextFrame(font, i == 0 ? Component.translatable("htzcosmetics.color.default")
                    : Component.literal(String.format("#%06X", rgb)), mx, my);
            }
            Integer value = i == 0 ? null : rgb;
            regions.add(new Region(px, py, sw, sw, () -> {
                pickColor(value);
                wheelTo(value == null ? byDefault : value);
            }, "color:swatch:" + i));
        }

        if (tint.free()) {
            int top = sy + rows * (sw + 4) + 6;
            g.drawString(font, Component.translatable("htzcosmetics.color.custom"), x + 10, top, TEXT_DIM, false);
            wheelX = x + 10 + WHEEL_R;
            wheelY = top + 12 + WHEEL_R;
            // The wheel: hue around, saturation outwards, at the current brightness (2x2 pixel cells).
            for (int dy = -WHEEL_R; dy < WHEEL_R; dy += 2) {
                for (int dx = -WHEEL_R; dx < WHEEL_R; dx += 2) {
                    float r = (float) Math.sqrt((dx + 1) * (dx + 1) + (dy + 1) * (dy + 1)) / WHEEL_R;
                    if (r > 1) continue;
                    float hue = (float) ((Math.atan2(dy + 1, dx + 1) / (2 * Math.PI) + 1) % 1);
                    g.fill(wheelX + dx, wheelY + dy, wheelX + dx + 2, wheelY + dy + 2, 0xFF000000 | hsv(hue, r, wheelVal));
                }
            }
            // Marker for the current hue/saturation.
            int mxk = wheelX + Math.round((float) Math.cos(wheelHue * 2 * Math.PI) * wheelSat * WHEEL_R);
            int myk = wheelY + Math.round((float) Math.sin(wheelHue * 2 * Math.PI) * wheelSat * WHEEL_R);
            GuiCompat.outline(g, mxk - 2, myk - 2, 5, 5, wheelVal > 0.5F ? 0xFF000000 : 0xFFFFFFFF);
            // Brightness bar.
            valueX = wheelX + WHEEL_R + 12;
            int top2 = wheelY - WHEEL_R;
            for (int i = 0; i < WHEEL_R * 2; i += 2) {
                float v = 1 - i / (float) (WHEEL_R * 2);
                g.fill(valueX, top2 + i, valueX + 10, top2 + i + 2, 0xFF000000 | hsv(wheelHue, wheelSat, v));
            }
            int vy = top2 + Math.round((1 - wheelVal) * (WHEEL_R * 2 - 1));
            g.fill(valueX - 2, vy, valueX + 12, vy + 1, 0xFFFFFFFF);
            // Current colour.
            int px = valueX + 22;
            g.fill(px, top2, px + 30, top2 + 30, 0xFF0E1015);
            g.fill(px + 1, top2 + 1, px + 29, top2 + 29, 0xFF000000 | current);
            g.drawString(font, String.format("#%06X", current), px, top2 + 34, TEXT_DIM, false);
            Component pick = Component.translatable("htzcosmetics.color.from_skin");
            int room = x + w - 8 - px;
            boolean pHover = mx >= px && mx < px + room && my >= top2 + 45 && my < top2 + 59;
            g.fill(px, top2 + 45, px + room, top2 + 59, pHover ? CHIP_ON : CHIP);
            Icons.draw(g, Icons.DROPPER, px + 3, top2 + 47, ACCENT);
            marquee(g, font, pick.getString(), px + 16, top2 + 48, room - 19, TEXT);
            regions.add(new Region(px, top2 + 45, room, 14, () -> skinPicker = true, "color:from_skin"));
        }
        drawFavorites(g, x, y + h - 6 - favH, w, sw, perRow, favorites, tint, chosen, current, mx, my);
    }


    /** A button per colour of the cosmetic: the main one and its secondary ones, each with how it is now. */
    private void drawColorParts(GuiGraphics g, int[] parts, int main, int x, int y, int room, int mx, int my) {
        int gap = 3;
        int need = -gap;
        for (int i = 0; i < parts.length; i++) need += 20 + font.width(partName(i)) + gap;
        boolean names = need <= room;
        for (int i = 0; i < parts.length; i++) {
            Integer chosen = i == 0 ? Integer.valueOf(main) : OwnCosmetics.colors(colorFor).get(i);
            int w = names ? 20 + font.width(partName(i)) : (room + gap) / parts.length - gap;
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + 16;
            g.fill(x, y, x + w, y + 16, i == colorPart || hover ? CHIP_ON : CHIP);
            GuiCompat.outline(g, x, y, w, 16, i == colorPart ? ACCENT : PANEL_EDGE);
            g.fill(x + 3, y + 3, x + (names ? 13 : w - 3), y + 13, 0xFF0E1015);
            g.fill(x + 4, y + 4, x + (names ? 12 : w - 4), y + 12, 0xFF000000 | (chosen != null ? chosen : parts[i]));
            if (names) g.drawString(font, partName(i), x + 16, y + 4, i == colorPart ? TEXT : TEXT_DIM, false);
            else if (hover) g.setTooltipForNextFrame(font, partName(i), mx, my);
            int part = i;
            regions.add(new Region(x, y, w, 16, () -> chooseColorPart(part), "color:part:" + i));
            x += w + gap;
        }
    }

    private static Component partName(int part) {
        return part == 0 ? Component.translatable("htzcosmetics.color.main") : Component.translatable("htzcosmetics.color.part", part + 1);
    }

    /** Your skin seen from the front and from behind, pixel by pixel: a click takes that colour. */
    private void drawSkinPicker(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, width, height, 0xB0000000);
        int s = Math.max(3, Math.min(7, (height - 84) / 32)); // size of a pixel of the skin
        int viewW = 16 * s;
        int w = Math.max(200, 2 * viewW + 30);
        int h = 26 + 32 * s + 8 + 22;
        int x = (width - w) / 2;
        int y = Math.max(2, (height - h) / 2);
        panel(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CHIP);
        marquee(g, font, Component.translatable("htzcosmetics.color.pick_title").getString(), x + 8, y + 6, w - 30, TEXT);
        int cx = x + w - 16;
        boolean closeHover = mx >= cx && mx < cx + 12 && my >= y + 4 && my < y + 16;
        g.drawString(font, "×", cx + 3, y + 6, closeHover ? TEXT : TEXT_DIM, false);
        regions.add(new Region(cx, y + 2, 14, 16, () -> skinPicker = false, "pick:close"));

        SkinImage pixels = Skins.ownPixels();
        int top = y + 26;
        int left = x + (w - 2 * viewW - 10) / 2;
        Integer pointed = null;
        if (pixels == null) {
            g.drawCenteredString(font, Component.translatable("htzcosmetics.skins.loading"), x + w / 2, top + 14 * s, TEXT_DIM);
        } else {
            boolean slim = skin.get().slim();
            for (int view = 0; view < 2; view++) {
                int vx = left + view * (viewW + 10);
                g.fill(vx, top, vx + viewW, top + 32 * s, THUMB_BG);
                int[] flat = pixels.flat(view == 1, slim, pickOuter);
                for (int i = 0; i < flat.length; i++) {
                    if (flat[i] == 0) continue;
                    int px = vx + i % 16 * s;
                    int py = top + i / 16 * s;
                    g.fill(px, py, px + s, py + s, flat[i]);
                }
                if (mx < vx || mx >= vx + viewW || my < top || my >= top + 32 * s) continue;
                int at = (my - top) / s * 16 + (mx - vx) / s;
                if (flat[at] == 0) continue;
                pointed = flat[at] & 0xFFFFFF;
                int px = vx + at % 16 * s;
                int py = top + at / 16 * s;
                GuiCompat.outline(g, px - 1, py - 1, s + 2, s + 2, contrast(pointed));
            }
            Integer rgb = pointed;
            regions.add(new Region(left, top, 2 * viewW + 10, 32 * s, () -> {
                if (rgb == null) return;
                pickColor(rgb);
                wheelTo(rgb);
                skinPicker = false;
            }, "pick:skin"));
        }
        int by = y + h - 22;
        int used = chip(g, x + 8, by, Component.translatable(pickOuter ? "htzcosmetics.color.outer_on" : "htzcosmetics.color.outer_off"),
            TEXT_DIM, false, mx, my, () -> pickOuter = !pickOuter, "pick:outer");
        if (pointed != null) {
            String hex = String.format("#%06X", pointed);
            int hx = x + w - 10 - font.width(hex);
            if (hx - 18 > x + 8 + used) {
                g.fill(hx - 17, by, hx - 3, by + 14, 0xFF0E1015);
                g.fill(hx - 16, by + 1, hx - 4, by + 13, 0xFF000000 | pointed);
                g.drawString(font, hex, hx, by + 3, TEXT, false);
            }
        }
    }

    /**
     * The colour window's favourites: click one to use it (if this cosmetic allows it), right click to forget it;
     * below them "Save colour" and "Apply to others...".
     */
    private void drawFavorites(GuiGraphics g, int x, int fy, int w, int sw, int perRow, List<Integer> favorites,
                               com.heytozzz.htzcosmetics.core.manifest.Tint tint, Integer chosen, int current, int mx, int my) {
        g.fill(x + 6, fy - 3, x + w - 6, fy - 2, PANEL_EDGE);
        g.drawString(font, Component.translatable("htzcosmetics.favorites.title"), x + 10, fy + 1, TEXT_DIM, false);
        int fy0 = fy + 14;
        if (favorites.isEmpty()) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("htzcosmetics.favorites.empty").getString(),
                w - 20), x + 10, fy0 + 4, TEXT_FAINT, false);
        }
        for (int i = 0; i < favorites.size(); i++) {
            int rgb = favorites.get(i);
            int px = x + 10 + (i % perRow) * (sw + 4);
            int py = fy0 + (i / perRow) * (sw + 4);
            boolean allowed = tint.allows(rgb);
            boolean selected = chosen != null && chosen == rgb;
            boolean hover = mx >= px && mx < px + sw && my >= py && my < py + sw;
            g.fill(px - 1, py - 1, px + sw + 1, py + sw + 1, selected ? ACCENT : hover ? TEXT : 0xFF0E1015);
            g.fill(px + 1, py + 1, px + sw - 1, py + sw - 1, 0xFF000000 | rgb);
            if (!allowed) {
                g.fill(px + 1, py + 1, px + sw - 1, py + sw - 1, 0xA0101217);
                g.drawString(font, "×", px + 5, py + 4, TEXT_DIM, false);
            }
            if (hover) {
                g.setComponentTooltipForNextFrame(font, List.of(Component.literal(String.format("#%06X", rgb)),
                    Component.translatable(allowed ? "htzcosmetics.favorites.use" : "htzcosmetics.favorites.not_allowed"),
                    Component.translatable("htzcosmetics.favorites.remove_hint")), mx, my);
            }
            regions.add(new Region(px, py, sw, sw, () -> {
                if (!allowed) return;
                pickColor(rgb);
                wheelTo(rgb);
            }, "favorite:" + i, () -> Presets.removeFavorite(rgb)));
        }
        int by = fy + 14 + Math.max(1, (favorites.size() + perRow - 1) / perRow) * (sw + 4) + 2;
        int bx = x + 10;
        boolean isFavorite = Presets.isFavorite(current);
        boolean full = favorites.size() >= ClientConfig.MAX_FAVORITE_COLORS;
        Component save = Component.translatable(isFavorite ? "htzcosmetics.favorites.saved"
            : full ? "htzcosmetics.favorites.full" : "htzcosmetics.favorites.save");
        bx += chip(g, bx, by, save, !isFavorite && !full ? ACCENT : TEXT_FAINT, false, mx, my, () -> {
            if (Presets.addFavorite(current)) showNotice(Component.translatable("htzcosmetics.favorites.added"));
        }, "favorite:save") + 4;
        if (tintableWorn().size() > 1) {
            chip(g, bx, by, Component.translatable("htzcosmetics.apply.others"), TEXT, false, mx, my,
                () -> openApplyWindow(current), "color:apply_others");
        }
    }

    // ------------------------------------------------------------------ apply a colour to several cosmetics

    /** Worn cosmetics whose colour players may change, in wearing order. */
    private List<CosmeticDefinition> tintableWorn() {
        List<CosmeticDefinition> out = new ArrayList<>();
        for (String id : EquippedCosmetics.get(ClientState.self())) {
            CosmeticDefinition def = CosmeticLibrary.get().definition(id);
            if (def != null && def.tint() != null) out.add(def);
        }
        return out;
    }

    /**
     * Opens the "Apply a colour" window: pick a colour (a favourite, or {@code color} if given), tick the worn
     * cosmetics that should take it, then apply to those or to all of them.
     */
    public void openApplyWindow(Integer color) {
        equippedWindow = false;
        colorFor = null;
        applyWindow = true;
        List<Integer> favorites = Presets.favoriteColors();
        applyColor = color != null ? Integer.valueOf(color & 0xFFFFFF) : favorites.isEmpty() ? null : favorites.get(0);
        applyTicked.clear();
        applyScroll = 0;
    }

    public boolean isApplyWindowOpen() {
        return applyWindow;
    }

    private void drawApplyWindow(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, width, height, 0xB0000000);
        List<CosmeticDefinition> worn = tintableWorn();
        List<Integer> colors = new ArrayList<>(Presets.favoriteColors());
        if (applyColor != null && !colors.contains(applyColor)) colors.add(0, applyColor);
        int sw = 16;
        int perRow = 10;
        int colorRows = Math.max(1, (colors.size() + perRow - 1) / perRow);
        int rowH = 16;
        int w = Math.min(280, width - 20);
        int frame = 26 + 12 + colorRows * (sw + 4) + 14 + 8 + 20;
        int listH = Math.max(rowH * 2, Math.min(Math.max(1, worn.size()) * rowH, height - 12 - frame));
        int h = frame + listH;
        int x = (width - w) / 2;
        int y = Math.max(4, (height - h) / 2);
        panel(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CHIP);
        g.drawString(font, Component.translatable("htzcosmetics.apply.title"), x + 8, y + 6, TEXT, false);
        int cx = x + w - 16;
        boolean closeHover = mx >= cx && mx < cx + 12 && my >= y + 4 && my < y + 16;
        g.drawString(font, "×", cx + 3, y + 6, closeHover ? TEXT : TEXT_DIM, false);
        regions.add(new Region(cx, y + 2, 14, 16, () -> applyWindow = false, "apply:close"));

        int cy = y + 26;
        g.drawString(font, Component.translatable("htzcosmetics.apply.pick"), x + 10, cy, TEXT_DIM, false);
        cy += 12;
        if (colors.isEmpty()) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("htzcosmetics.favorites.empty").getString(),
                w - 20), x + 10, cy + 4, TEXT_FAINT, false);
        }
        for (int i = 0; i < colors.size(); i++) {
            int rgb = colors.get(i);
            int px = x + 10 + (i % perRow) * (sw + 4);
            int py = cy + (i / perRow) * (sw + 4);
            boolean selected = applyColor != null && applyColor == rgb;
            boolean hover = mx >= px && mx < px + sw && my >= py && my < py + sw;
            g.fill(px - 1, py - 1, px + sw + 1, py + sw + 1, selected ? ACCENT : hover ? TEXT : 0xFF0E1015);
            g.fill(px + 1, py + 1, px + sw - 1, py + sw - 1, 0xFF000000 | rgb);
            if (hover) g.setTooltipForNextFrame(font, Component.literal(String.format("#%06X", rgb)), mx, my);
            regions.add(new Region(px, py, sw, sw, () -> applyColor = rgb, "apply:color:" + i));
        }
        cy += colorRows * (sw + 4) + 2;
        g.drawString(font, Component.translatable("htzcosmetics.apply.which"), x + 10, cy, TEXT_DIM, false);
        cy += 12;
        if (worn.isEmpty()) {
            g.drawString(font, Component.translatable("htzcosmetics.apply.none_worn"), x + 10, cy + 4, TEXT_FAINT, false);
        }
        int top = cy;
        int content = worn.size() * rowH;
        applyScroll = Math.max(0, Math.min(applyScroll, content - listH));
        cy -= applyScroll;
        int listMx = my >= top && my < top + listH ? mx : -1;
        int firstRegion = regions.size();
        g.enableScissor(x + 1, top, x + w - 1, top + listH);
        List<String> ticked = new ArrayList<>();
        List<String> allowedIds = new ArrayList<>();
        for (CosmeticDefinition def : worn) {
            boolean allowed = applyColor != null && def.tint().allows(applyColor);
            boolean isTicked = allowed && applyTicked.contains(def.id());
            if (allowed) allowedIds.add(def.id());
            if (isTicked) ticked.add(def.id());
            boolean hover = allowed && listMx >= x + 6 && listMx < x + w - 6 && my >= cy && my < cy + rowH - 1;
            if (hover) g.fill(x + 6, cy, x + w - 6, cy + rowH - 1, CARD_HOVER);
            tickBox(g, x + 10, cy + 3, isTicked, hover, allowed);
            g.fill(x + 24, cy + 3, x + 33, cy + 12, 0xFF0E1015);
            g.fill(x + 25, cy + 4, x + 32, cy + 11, 0xFF000000 | def.tint().effective(OwnCosmetics.color(def.id())));
            String name = def.displayName(lang());
            int nameW = Math.min(font.width(name), w - 140);
            marquee(g, font, name, x + 38, cy + 4, w - 140, allowed ? TEXT : TEXT_FAINT);
            if (!allowed && applyColor != null) {
                Component why = Component.translatable("htzcosmetics.apply.not_allowed");
                g.drawString(font, font.plainSubstrByWidth(why.getString(), w - 52 - nameW), x + 44 + nameW, cy + 4,
                    TEXT_FAINT, false);
            }
            if (allowed) {
                String id = def.id();
                regions.add(new Region(x + 6, cy, w - 12, rowH - 1, () -> {
                    if (!applyTicked.remove(id)) applyTicked.add(id);
                }, "apply:tick:" + id));
            }
            cy += rowH;
        }
        g.disableScissor();
        cutRegions(firstRegion, top, top + listH);
        listBar(g, x + w - 5, top, listH, content, applyScroll);

        int by = y + h - 22;
        int bx = x + 10;
        bx += chip(g, bx, by, Component.translatable("htzcosmetics.apply.selected", ticked.size()),
            ticked.isEmpty() ? TEXT_FAINT : ACCENT, false, mx, my, () -> applyTo(ticked), "apply:selected") + 4;
        chip(g, bx, by, Component.translatable("htzcosmetics.apply.all", allowedIds.size()),
            allowedIds.isEmpty() ? TEXT_FAINT : TEXT, false, mx, my, () -> applyTo(allowedIds), "apply:all");
    }

    private void applyTo(List<String> ids) {
        if (applyColor == null || ids.isEmpty()) return;
        int applied = OwnCosmetics.applyColor(ids, applyColor);
        if (applied == 0) return;
        applyWindow = false;
        showNotice(Component.translatable("htzcosmetics.apply.done", applied));
    }

    // ------------------------------------------------------------------ hide armour pieces

    public void openArmorWindow() {
        equippedWindow = false;
        colorFor = null;
        applyWindow = false;
        setsWindow = false;
        armorWindow = true;
    }

    public boolean isArmorWindowOpen() {
        return armorWindow;
    }

    private void drawArmorWindow(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, width, height, 0xB0000000);
        String[] names = {"head", "chest", "legs", "feet"};
        int rowH = 16;
        int w = Math.min(300, width - 20);
        int h = 26 + names.length * rowH + 4 + 20 + 26;
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        panel(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CHIP);
        g.drawString(font, Component.translatable("htzcosmetics.armor.title"), x + 8, y + 6, TEXT, false);
        int cx = x + w - 16;
        boolean closeHover = mx >= cx && mx < cx + 12 && my >= y + 4 && my < y + 16;
        g.drawString(font, "×", cx + 3, y + 6, closeHover ? TEXT : TEXT_DIM, false);
        regions.add(new Region(cx, y + 2, 14, 16, () -> armorWindow = false, "armor:close"));

        int mask = OwnCosmetics.hiddenArmor();
        int ry = y + 26;
        for (int i = 0; i < names.length; i++) {
            int piece = ArmorPieces.PIECES[i];
            boolean hidden = (mask & piece) != 0;
            boolean hover = mx >= x + 6 && mx < x + w - 6 && my >= ry && my < ry + rowH - 1;
            if (hover) g.fill(x + 6, ry, x + w - 6, ry + rowH - 1, CARD_HOVER);
            tickBox(g, x + 10, ry + 3, hidden, hover, true);
            g.drawString(font, Component.translatable("htzcosmetics.armor.hide_" + names[i]), x + 24, ry + 4,
                hidden ? TEXT : TEXT_DIM, false);
            regions.add(new Region(x + 6, ry, w - 12, rowH - 1, () -> OwnCosmetics.toggleArmorPiece(piece),
                "armor:" + names[i]));
            ry += rowH;
        }
        ry += 4;
        int bx = x + 10;
        bx += chip(g, bx, ry, Component.translatable("htzcosmetics.armor.hide_all"),
            mask == ArmorPieces.ALL ? TEXT_FAINT : ACCENT, false, mx, my,
            () -> OwnCosmetics.setHiddenArmor(ArmorPieces.ALL), "armor:all") + 4;
        chip(g, bx, ry, Component.translatable("htzcosmetics.armor.show_all"), mask == 0 ? TEXT_FAINT : TEXT, false,
            mx, my, () -> OwnCosmetics.setHiddenArmor(0), "armor:none");
        ry += 20;
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("htzcosmetics.armor.tooltip_others").getString(),
            w - 20), x + 10, ry, TEXT_FAINT, false);
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("htzcosmetics.armor.tooltip_vanilla").getString(),
            w - 20), x + 10, ry + 11, 0xFFF0B070, false);
    }

    // ------------------------------------------------------------------ hide the cape and the elytra

    /** Opens the window where the player decides whether a cosmetic hides their own cape and the elytra. */
    public void openHideWindow(String id) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(id);
        if (def == null || !HideChoice.isFor(def)) return;
        equippedWindow = false;
        hideFor = id;
    }

    public String hideWindowFor() {
        return hideFor;
    }

    private void drawHideWindow(GuiGraphics g, int mx, int my) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(hideFor);
        if (def == null) {
            hideFor = null;
            return;
        }
        g.fill(0, 0, width, height, 0xB0000000);
        int rowH = 16;
        int w = Math.min(300, width - 20);
        int h = 26 + 2 * rowH + 6 + 11 + 6;
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        panel(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CHIP);
        marquee(g, font, Component.translatable("htzcosmetics.hide.title", def.displayName(lang())).getString(),
            x + 8, y + 6, w - 30, TEXT);
        int cx = x + w - 16;
        boolean closeHover = mx >= cx && mx < cx + 12 && my >= y + 4 && my < y + 16;
        g.drawString(font, "×", cx + 3, y + 6, closeHover ? TEXT : TEXT_DIM, false);
        regions.add(new Region(cx, y + 2, 14, 16, () -> hideFor = null, "hide:close"));

        HideChoice choice = Presets.hideChoice(def.id());
        int ry = y + 26;
        hideRow(g, x, ry, w, rowH, "cape", choice.hidesCape(def), choice.cape() == null, mx, my,
            () -> chooseHide(def, choice.toggleCape(def)));
        ry += rowH;
        hideRow(g, x, ry, w, rowH, "elytra", choice.hidesElytra(def), choice.elytra() == null, mx, my,
            () -> chooseHide(def, choice.toggleElytra(def)));
        ry += rowH + 6;
        marquee(g, font, Component.translatable("htzcosmetics.hide.only_you").getString(), x + 10, ry, w - 20, TEXT_FAINT);
    }

    /** One choice of that window; {@code published} marks a value that is the cosmetic's own. */
    private void hideRow(GuiGraphics g, int x, int y, int w, int h, String what, boolean hidden, boolean published,
                         int mx, int my, Runnable toggle) {
        boolean hover = mx >= x + 6 && mx < x + w - 6 && my >= y && my < y + h - 1;
        if (hover) g.fill(x + 6, y, x + w - 6, y + h - 1, CARD_HOVER);
        tickBox(g, x + 10, y + 3, hidden, hover, true);
        int end = x + w - 10;
        if (published) {
            Component text = Component.translatable("htzcosmetics.hide.default");
            end -= font.width(text);
            g.drawString(font, text, end, y + 4, TEXT_FAINT, false);
        }
        marquee(g, font, Component.translatable("htzcosmetics.hide." + what).getString(), x + 24, y + 4, end - x - 30,
            hidden ? TEXT : TEXT_DIM);
        regions.add(new Region(x + 6, y, w - 12, h - 1, toggle, "hide:" + what));
    }

    private void chooseHide(CosmeticDefinition def, HideChoice choice) {
        if (!Presets.setHideChoice(def.id(), choice)) showNotice(Component.translatable("htzcosmetics.hide.full"));
    }

    // ------------------------------------------------------------------ saved sets

    public void openSetsWindow() {
        equippedWindow = false;
        colorFor = null;
        applyWindow = false;
        setsWindow = true;
        setsScroll = 0;
        confirmDelete = -1;
        stopNaming();
    }

    public boolean isSetsWindowOpen() {
        return setsWindow;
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
        if (nameBox != null) {
            nameBox.setVisible(false);
            nameBox.setFocused(false);
            if (getFocused() == nameBox) setFocused(null);
        }
    }

    /** Enter in the name field, or the "Save" chip. */
    private void confirmName() {
        String text = nameBox.getValue();
        boolean created = naming == NEW_SET;
        boolean ok = created ? Presets.saveOutfit(text) : Presets.renameOutfit(naming, text);
        if (!ok) return; // empty or unusable name: keep typing
        if (created) {
            showNotice(Component.translatable("htzcosmetics.sets.saved", Outfit.cleanName(text)));
            setsScroll = Integer.MAX_VALUE; // show the new set at the bottom
        }
        stopNaming();
    }

    private void wearSet(int index) {
        List<Outfit> sets = Presets.outfits();
        if (index < 0 || index >= sets.size()) return;
        Outfit set = sets.get(index);
        int missing = OwnCosmetics.wear(set);
        showNotice(missing == 0 ? Component.translatable("htzcosmetics.sets.worn", set.name())
            : Component.translatable("htzcosmetics.sets.worn_missing", set.name(), missing));
    }

    private void drawSetsWindow(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, width, height, 0xB0000000);
        List<Outfit> sets = Presets.outfits();
        boolean wearing = !EquippedCosmetics.get(ClientState.self()).isEmpty();
        int rowH = 48;
        int w = Math.min(400, width - 20);
        int listMax = Math.max(rowH, height - 100);
        int listH = Math.min(listMax, Math.max(1, sets.size()) * rowH);
        int h = 26 + 22 + listH + 8;
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        panel(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + 20, CHIP);
        g.drawString(font, Component.translatable("htzcosmetics.sets.title", sets.size(), Outfit.MAX_OUTFITS),
            x + 8, y + 6, TEXT, false);
        int cx = x + w - 16;
        boolean closeHover = mx >= cx && mx < cx + 12 && my >= y + 4 && my < y + 16;
        g.drawString(font, "×", cx + 3, y + 6, closeHover ? TEXT : TEXT_DIM, false);
        if (notice != null && System.currentTimeMillis() < noticeUntil) { // the one under the preview is covered now
            int nx = x + 16 + font.width(Component.translatable("htzcosmetics.sets.title", sets.size(), Outfit.MAX_OUTFITS));
            marquee(g, font, notice.getString(), nx, y + 6, cx - 4 - nx, ACCENT);
        }
        regions.add(new Region(cx, y + 2, 14, 16, () -> {
            setsWindow = false;
            stopNaming();
        }, "sets:close"));

        // Top row: save what you wear now as a new set (or type its name).
        int ty = y + 25;
        if (naming == NEW_SET) {
            drawNameField(g, x + 10, ty, w - 20, mx, my);
        } else {
            boolean full = sets.size() >= Outfit.MAX_OUTFITS;
            Component label = Component.translatable(full ? "htzcosmetics.sets.full"
                : wearing ? "htzcosmetics.sets.save_current" : "htzcosmetics.sets.nothing_worn");
            chip(g, x + 10, ty, label, !full && wearing ? ACCENT : TEXT_FAINT, false, mx, my, () -> {
                if (!full && wearing) startNaming(NEW_SET, "");
            }, "sets:new");
            int saveEnd = x + 10 + font.width(label) + 10;
            Component copy = Component.translatable("htzcosmetics.share.copy");
            Component paste = Component.translatable("htzcosmetics.share.paste");
            boolean texts = saveEnd + 12 + font.width(copy) + font.width(paste) + 24 <= x + w - 10;
            int px = x + w - 10 - (texts ? font.width(paste) + 10 : 16);
            int kx = px - 4 - (texts ? font.width(copy) + 10 : 16);
            if (texts) {
                chip(g, kx, ty, copy, wearing ? ACCENT : TEXT_FAINT, false, mx, my, this::copyCode, "share:copy");
                chip(g, px, ty, paste, ACCENT, false, mx, my, this::pasteCode, "share:paste");
            } else {
                iconButton(g, kx, ty, Icons.COPY, false, wearing, copy, mx, my, this::copyCode, "share:copy");
                iconButton(g, px, ty, Icons.PASTE, false, true, paste, mx, my, this::pasteCode, "share:paste");
            }
            if (mx >= kx && mx < x + w - 10 && my >= ty && my < ty + 14 && texts) {
                g.setTooltipForNextFrame(font, Component.translatable(mx < px ? "htzcosmetics.share.copy_tooltip"
                    : "htzcosmetics.share.paste_tooltip"), mx, my);
            }
        }

        int top = y + 46;
        int bottom = top + listH;
        int content = sets.size() * rowH;
        setsScroll = Math.max(0, Math.min(setsScroll, content - listH));
        if (sets.isEmpty()) {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("htzcosmetics.sets.empty").getString(), w - 20),
                x + 10, top + 8, TEXT_DIM, false);
        }
        int firstRegion = regions.size();
        List<OutfitsRenderState.Thumb> thumbs = new ArrayList<>();
        float seconds = (System.currentTimeMillis() % 3_600_000L) / 1000.0F;
        g.enableScissor(x + 1, top, x + w - 1, bottom);
        for (int i = 0; i < sets.size(); i++) {
            int ry = top + i * rowH - setsScroll;
            if (ry + rowH < top || ry > bottom) continue;
            drawSetRow(g, sets.get(i), i, x, ry, w, rowH, mx, my, wearing);
            if (skin != null) thumbs.add(setThumb(sets.get(i), x + 10 + SET_THUMB / 2, ry + rowH / 2 - 1, rowH - 6, seconds));
        }
        if (!thumbs.isEmpty()) {
            g.guiRenderState.submitPicturesInPictureState(OutfitsRenderState.of(thumbs, seconds, x + 1, top, x + w - 1, bottom,
                g.scissorStack.peek()));
        }
        g.disableScissor();
        cutRegions(firstRegion, top, bottom);
        listBar(g, x + w - 5, top, listH, content, setsScroll);
    }

    /** Copies a code with what you wear, to send to a friend. */
    private void copyCode() {
        List<String> entries = OwnCosmetics.entries();
        if (entries.isEmpty()) return;
        minecraft.keyboardHandler.setClipboard(ShareCode.encode(entries));
        showNotice(Component.translatable("htzcosmetics.share.copied"));
    }

    /** Wears what a copied code says (undo brings back what was worn). */
    private void pasteCode() {
        List<String> ids = new ArrayList<>();
        for (CosmeticDefinition def : CosmeticLibrary.get().available()) if (!def.category().isEmote()) ids.add(def.id());
        ShareCode.Decoded code = ShareCode.decode(minecraft.keyboardHandler.getClipboard(), ids);
        if (code == null) {
            showNotice(Component.translatable("htzcosmetics.share.no_code"));
            return;
        }
        if (code.entries().isEmpty()) {
            showNotice(Component.translatable("htzcosmetics.share.nothing"));
            return;
        }
        int left = OwnCosmetics.wear(new Outfit("code", code.entries())) + code.unknown();
        showNotice(left == 0 ? Component.translatable("htzcosmetics.share.worn")
            : Component.translatable("htzcosmetics.share.worn_missing", left));
    }

    /** Width of a set's miniature. */
    private static final int SET_THUMB = 38;

    /** The player wearing a saved set. */
    private OutfitsRenderState.Thumb setThumb(Outfit set, int cx, int cy, int size, float seconds) {
        List<CosmeticRenderUtil.Worn> worn = new ArrayList<>();
        for (String text : set.resolve(CosmeticLibrary.get()::definition)) {
            EquippedEntry e = EquippedEntry.parse(text);
            BakedCosmetic b = e == null ? null : CosmeticLibrary.get().baked(e.id());
            if (b != null) worn.add(new CosmeticRenderUtil.Worn(b, e.colors(), null, 0));
        }
        var playerSkin = skin.get();
        return new OutfitsRenderState.Thumb(playerSkin.slim() ? slimModel : wideModel, playerSkin.texture(), worn, cx, cy,
            size, 25 + (float) Math.sin(seconds * 0.8) * 20);
    }

    private void drawSetRow(GuiGraphics g, Outfit set, int i, int x, int ry, int w, int rowH, int mx, int my,
                            boolean wearing) {
        boolean worn = Presets.isWorn(set);
        g.fill(x + 6, ry, x + w - 8, ry + rowH - 2, CARD);
        g.fill(x + 6, ry, x + 8, ry + rowH - 2, worn ? WORN : PANEL_EDGE);
        g.fillGradient(x + 10, ry + 2, x + 10 + SET_THUMB, ry + rowH - 4, THUMB_BG, CHIP);
        int tx = x + 10 + SET_THUMB + 6;
        if (naming == i) {
            drawNameField(g, tx, ry + 16, x + w - 14 - tx, mx, my);
            return;
        }
        // Chips from the right: Delete, Rename, Update, Wear.
        int cy = ry + rowH - 20;
        int bx = x + w - 12;
        boolean sure = confirmDelete == i;
        Component del = Component.translatable(sure ? "htzcosmetics.sets.delete_confirm" : "htzcosmetics.sets.delete");
        bx -= font.width(del) + 10;
        chip(g, bx, cy, del, 0xFFF08A8A, sure, mx, my, () -> {
            if (confirmDelete == i) {
                Presets.deleteOutfit(i);
                confirmDelete = -1;
            } else {
                confirmDelete = i;
            }
        }, "sets:delete:" + i);
        Component rename = Component.translatable("htzcosmetics.sets.rename");
        bx -= font.width(rename) + 14;
        chip(g, bx, cy, rename, TEXT_DIM, false, mx, my, () -> startNaming(i, set.name()), "sets:rename:" + i);
        Component update = Component.translatable("htzcosmetics.sets.update");
        bx -= font.width(update) + 14;
        chip(g, bx, cy, update, wearing ? TEXT_DIM : TEXT_FAINT, false, mx, my, () -> {
            if (Presets.updateOutfit(i)) showNotice(Component.translatable("htzcosmetics.sets.updated", set.name()));
        }, "sets:update:" + i);
        if (mx >= bx && mx < bx + font.width(update) + 10 && my >= cy && my < cy + 14) {
            g.setTooltipForNextFrame(font, Component.translatable("htzcosmetics.sets.update_tooltip"), mx, my);
        }
        Component wear = Component.translatable("htzcosmetics.sets.wear");
        bx -= font.width(wear) + 14;
        chip(g, bx, cy, wear, worn ? WORN : ACCENT, worn, mx, my, () -> wearSet(i), "sets:wear:" + i);

        int textW = x + w - 14 - tx;
        marquee(g, font, set.name(), tx, ry + 4, textW, worn ? WORN : TEXT);
        int missing = set.missing(CosmeticLibrary.get()::definition);
        Component info = missing == 0 ? Component.translatable("htzcosmetics.sets.count", set.items().size())
            : Component.translatable("htzcosmetics.sets.count_missing", set.items().size(), missing);
        g.drawString(font, font.plainSubstrByWidth(info.getString(), textW), tx, ry + 15, TEXT_FAINT, false);
        // Pointing at the miniature or the name lists the set's cosmetics.
        if (mx >= x + 8 && mx < x + w - 14 && my >= ry && my < ry + rowH - 2 && (my < cy || mx < tx)) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(set.name()));
            for (String entry : set.items()) {
                EquippedEntry e = EquippedEntry.parse(entry);
                CosmeticDefinition def = e == null ? null : CosmeticLibrary.get().definition(e.id());
                lines.add(def != null ? Component.literal("• " + def.displayName(lang()))
                    : Component.translatable("htzcosmetics.sets.missing_item", e == null ? entry : e.id()));
            }
            g.setComponentTooltipForNextFrame(font, lines, mx, my);
        }
    }

    /** The set-name field with Save / Cancel chips; the field is a vanilla EditBox (typing, cursor, paste). */
    private void drawNameField(GuiGraphics g, int x, int y, int w, int mx, int my) {
        Component save = Component.translatable("htzcosmetics.sets.name_save");
        Component cancel = Component.translatable("htzcosmetics.sets.name_cancel");
        int chipsW = font.width(save) + font.width(cancel) + 24;
        int boxW = Math.max(40, w - chipsW);
        nameBox.setX(x);
        nameBox.setY(y);
        nameBox.setWidth(boxW);
        //? if >=26.4 {
        /*nameBox.extractRenderState(g); // takes the mouse from g
        *///?} else if >=26.1 {
        /*nameBox.extractRenderState(g, mx, my, lastPartialTick);
        *///?} else {
        nameBox.render(g, mx, my, lastPartialTick);
        //?}
        regions.add(new Region(x, y, boxW, 14, () -> setFocused(nameBox), "sets:name_field"));
        if (nameBox.getValue().isEmpty()) {
            g.drawString(font, Component.translatable("htzcosmetics.sets.name_hint"), x + 4, y + 3, TEXT_FAINT, false);
        }
        int bx = x + boxW + 4;
        boolean ok = Outfit.cleanName(nameBox.getValue()) != null;
        bx += chip(g, bx, y, save, ok ? WORN : TEXT_FAINT, false, mx, my, this::confirmName, "sets:name_save") + 4;
        chip(g, bx, y, cancel, TEXT_DIM, false, mx, my, this::stopNaming, "sets:name_cancel");
    }

    /**
     * Click or drag on the colour wheel or the brightness bar.

     *
     * @param start true for the initial click (starts a drag), false while dragging
     */
    private boolean pickColorAt(double mx, double my, boolean start) {
        CosmeticDefinition def = CosmeticLibrary.get().definition(colorFor);
        if (def == null || def.tint() == null || !def.tint().free()) return false;
        double dx = mx - wheelX;
        double dy = my - wheelY;
        boolean onWheel = dx * dx + dy * dy <= (WHEEL_R + 1) * (WHEEL_R + 1);
        boolean onValue = mx >= valueX - 2 && mx < valueX + 12 && my >= wheelY - WHEEL_R - 2 && my < wheelY + WHEEL_R + 2;
        if (start) {
            draggingWheel = onWheel;
            draggingValue = !onWheel && onValue;
        }
        if (draggingWheel) {
            wheelHue = (float) ((Math.atan2(dy, dx) / (2 * Math.PI) + 1) % 1);
            wheelSat = (float) Math.min(1, Math.sqrt(dx * dx + dy * dy) / WHEEL_R);
        } else if (draggingValue) {
            wheelVal = (float) Math.max(0, Math.min(1, 1 - (my - (wheelY - WHEEL_R)) / (WHEEL_R * 2)));
        } else {
            return false;
        }
        pickColor(hsv(wheelHue, wheelSat, wheelVal));
        return true;
    }

    private static int hsv(float h, float s, float v) {
        float r;
        float g;
        float b;
        int i = (int) Math.floor(h * 6) % 6;
        float f = h * 6 - (float) Math.floor(h * 6);
        float p = v * (1 - s);
        float q = v * (1 - f * s);
        float t = v * (1 - (1 - f) * s);
        switch (i) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
    }

    private static float[] toHsv(int rgb) {
        float r = (rgb >> 16 & 255) / 255F;
        float g = (rgb >> 8 & 255) / 255F;
        float b = (rgb & 255) / 255F;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h = 0;
        if (d > 0) {
            if (max == r) h = ((g - b) / d) % 6;
            else if (max == g) h = (b - r) / d + 2;
            else h = (r - g) / d + 4;
            h = (h / 6 + 1) % 1;
        }
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }

    /** Black or white, whichever reads better on {@code rgb}. */
    private static int contrast(int rgb) {
        int lum = ((rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255)) / 10;
        return lum > 140 ? 0xFF000000 : 0xFFFFFFFF;
    }

    /** Opens the "Equipped" window (also used by the automated in-game test). */
    public void openEquippedWindow() {
        equippedWindow = true;
        equippedScroll = 0;
    }

    // --- Read-only hooks for the automated in-game test ---

    /** Center (GUI coordinates) of the clickable area named {@code key} in the last frame, or null. */
    public int[] regionCenter(String key) {
        for (Region r : regions) {
            if (key.equals(r.key())) return new int[]{r.x() + r.w() / 2, r.y() + r.h() / 2};
        }
        return null;
    }

    public boolean isEquippedWindowOpen() {
        return equippedWindow;
    }

    /** Shows one category (null = the start of the list), as clicking it on the left does but without gliding. */
    public void selectCategory(Category c) {
        if (c == null) {
            scrollToTop();
            return;
        }
        jumpTo(new Shelf(c));
        scroll = scrollTarget;
    }

    /** Centre of the card grid (GUI coordinates), for the game test. */
    public int[] gridCenter() {
        return new int[]{gridX + gridW / 2, (bodyY + bodyBottom) / 2};
    }

    /** How far the grid is scrolled (GUI pixels), for the game test. */
    public int gridScroll() {
        return Math.round(scroll);
    }

    public Category selectedCategory() {
        return shelf == null ? null : shelf.category();
    }

    public float previewYaw() {
        return yaw;
    }

    public float previewPitch() {
        return pitch;
    }

    public float previewZoom() {
        return zoom;
    }

    public float[] previewPan() {
        return new float[]{panX, panY};
    }

    /** Center of the player preview (GUI coordinates). */
    public int[] previewCenter() {
        return new int[]{previewX + previewW / 2, (bodyY + bodyBottom - FOOTER) / 2};
    }

    /** Closes the window and glides to the cosmetic's card (filters cleared), briefly highlighted. */
    private void goTo(CosmeticDefinition def) {
        equippedWindow = false;
        rarity = null;
        query = "";
        search.setValue("");
        jumpTo(new Shelf(def.category()));
        Group group = group(groups(), shelf);
        if (group != null) {
            int line = Math.max(0, group.items().indexOf(def)) / cols;
            // The first line shows the group's title; the others, half of the cards above.
            if (line > 0) scrollTarget += GROUP_TITLE + line * (cardH + GAP) - (cardH + GAP) / 2;
        }
        highlightId = def.id();
        highlightUntil = System.currentTimeMillis() + 1600;
    }

    // ------------------------------------------------------------------ input (version-specific signatures)

    //? if >=1.21.9 {
    /*@Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (onMouseClicked(event.x(), event.y(), event.button())) return true;
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        if (handleDrag(event.x(), event.y(), dx, dy)) return true;
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        onMouseReleased();
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (onKeyPressed(event.key(), event.hasControlDown())) return true;
        return super.keyPressed(event);
    }
    *///?} else {
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (onMouseClicked(mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (handleDrag(mouseX, mouseY, dx, dy)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        onMouseReleased();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (onKeyPressed(keyCode, hasControlDown())) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    //?}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (handleZoom(mouseX, mouseY, scrollY)) return true;
        if (slotFor != null && scrollY != 0) {
            slotPage = Math.floorMod(slotPage + (scrollY < 0 ? 1 : -1), Limits.EMOTE_PAGES);
            return true;
        }
        if (equippedWindow && colorFor == null) {
            equippedScroll = Math.max(0, equippedScroll - (int) Math.round(scrollY * 13));
            return true;
        }
        if (applyWindow) {
            applyScroll = Math.max(0, applyScroll - (int) Math.round(scrollY * 13));
            return true;
        }
        if (setsWindow) {
            setsScroll = Math.max(0, setsScroll - (int) Math.round(scrollY * 13));
            return true;
        }
        if (!modalOpen() && mouseX >= gridX && mouseX < gridX + gridW) {
            scrollTo(scrollTarget - scrollY * (cardH + GAP) / 2.0);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ------------------------------------------------------------------ input (version-independent)

    /** @return true if consumed (also true for any click while the Equipped window is open) */
    private boolean onMouseClicked(double mx, double my, int button) {
        // Named constants: mouse button numbers differ between versions (26.3 uses SDL numbering).
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && handleClick(mx, my)) return true;
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && handleRightClick(mx, my)) return true;
        return modalOpen();
    }

    private void onMouseReleased() {
        draggingPreview = false;
        panningPreview = false;
        draggingWheel = false;
        draggingValue = false;
        draggingBar = false;
    }

    private boolean modalOpen() {
        return equippedWindow || colorFor != null || slotFor != null || applyWindow || setsWindow || armorWindow
            || hideFor != null;
    }

    /** Named constant: key numbers differ between versions (26.3 uses SDL numbering). */
    private static final int ESCAPE = com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE;

    private boolean onKeyPressed(int keyCode, boolean ctrl) {
        if (ctrl && keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_Z && !modalOpen() && !search.isFocused()) {
            OwnCosmetics.undo();
            return true;
        }
        if (setsWindow && naming != -1) {
            if (keyCode == ESCAPE) { // Escape stops typing the name first
                stopNaming();
                return true;
            }
            if (keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN
                || keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) { // Enter / keypad Enter
                confirmName();
                return true;
            }
            return false; // typing: the name field gets the key
        }
        if (keyCode == ESCAPE && armorWindow) {
            armorWindow = false;
            return true;
        }
        if (keyCode == ESCAPE && hideFor != null) {
            hideFor = null;
            return true;
        }
        if (keyCode == ESCAPE && applyWindow) {
            applyWindow = false;
            return true;
        }
        if (keyCode == ESCAPE && setsWindow) {
            setsWindow = false;
            return true;
        }
        if (keyCode == ESCAPE && colorFor != null) { // Escape closes the window first
            if (skinPicker) skinPicker = false;
            else colorFor = null;
            return true;
        }
        if (keyCode == ESCAPE && slotFor != null) {
            slotFor = null;
            return true;
        }
        int number = keyCode - com.mojang.blaze3d.platform.InputConstants.KEY_1; // 1..8
        if (slotFor != null && number >= 0 && number < Limits.EMOTE_SLOTS) {
            putInSlot(slotPage * Limits.EMOTE_SLOTS + number);
            return true;
        }
        if (slotFor != null && (keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT
            || keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT)) {
            int by = keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT ? -1 : 1;
            slotPage = Math.floorMod(slotPage + by, Limits.EMOTE_PAGES);
            return true;
        }
        if (keyCode == ESCAPE && equippedWindow) {
            equippedWindow = false;
            return true;
        }
        return false;
    }

    private boolean handleClick(double mx, double my) {
        if (colorFor != null && !skinPicker && pickColorAt(mx, my, true)) return true;
        if (colorFor == null && slotFor != null && clickSlotWindow(mx, my)) return true;
        if (!modalOpen() && onScrollBar(mx, my)) {
            // The handle moves from where it is grabbed; a click elsewhere on the bar brings its middle there.
            boolean onHandle = my >= barThumbY && my < barThumbY + barThumbH;
            barGrab = onHandle ? my - barThumbY : barThumbH / 2.0;
            draggingBar = true;
            if (!onHandle) dragScrollBar(my);
            return true;
        }
        for (int i = regions.size() - 1; i >= 0; i--) {
            Region r = regions.get(i);
            if (r.contains(mx, my)) {
                r.action().run();
                return true;
            }
        }
        if (modalOpen()) {
            equippedWindow = false; // click outside the window closes it
            colorFor = null;
            slotFor = null;
            applyWindow = false;
            armorWindow = false;
            hideFor = null;
            if (setsWindow) {
                setsWindow = false;
                stopNaming();
            }
            return true;
        }
        if (mx >= previewX && mx < previewX + previewW && my >= bodyY && my < bodyBottom - FOOTER) {
            draggingPreview = true;
            return true;
        }
        return false;
    }

    private boolean inPreviewArea(double mx, double my) {
        return mx >= previewX && mx < previewX + previewW && my >= bodyY && my < bodyBottom - FOOTER;
    }

    private boolean handleRightClick(double mx, double my) {
        for (int i = regions.size() - 1; i >= 0; i--) {
            Region r = regions.get(i);
            if (r.alt() != null && r.contains(mx, my)) {
                r.alt().run();
                return true;
            }
        }
        if (modalOpen() || !inPreviewArea(mx, my)) return false;
        panningPreview = true;
        return true;
    }

    private boolean handleDrag(double mx, double my, double dx, double dy) {
        if (colorFor != null) return (draggingWheel || draggingValue) && pickColorAt(mx, my, false);
        if (modalOpen()) return false;
        if (draggingBar) {
            dragScrollBar(my);
            return true;
        }
        if (panningPreview) {
            float limitX = previewW * zoom / 2;
            float limitY = (bodyBottom - bodyY) * zoom / 2;
            panX = (float) Math.max(-limitX, Math.min(limitX, panX + dx));
            panY = (float) Math.max(-limitY, Math.min(limitY, panY + dy));
            return true;
        }
        if (!draggingPreview) return false;
        previewMode = PreviewMode.FREE;
        yaw = (float) ((yaw - dx * 2.0) % 360);
        pitch = (float) Math.max(-MAX_PITCH, Math.min(MAX_PITCH, pitch - dy * 2.0));
        return true;
    }

    /** Mouse wheel over the preview zooms in and out (1x to 6x). */
    private boolean handleZoom(double mx, double my, double amount) {
        if (modalOpen() || !inPreviewArea(mx, my) || amount == 0) return false;
        float newZoom = (float) Math.max(1.0, Math.min(MAX_ZOOM, zoom * Math.pow(1.2, amount)));
        // Keep the point under the cursor where it is: pan' = m - (m - pan) * zoom' / zoom,
        // with m the cursor relative to the middle of the preview area.
        float cx = previewX + previewW / 2.0F;
        float cy = (bodyY + 14 + bodyBottom - FOOTER) / 2.0F;
        float ratio = newZoom / zoom;
        float mxRel = (float) mx - cx;
        float myRel = (float) my - cy;
        panX = mxRel - (mxRel - panX) * ratio;
        panY = myRel - (myRel - panY) * ratio;
        zoom = newZoom;
        float limitX = previewW * zoom / 2;
        float limitY = (bodyBottom - bodyY) * zoom / 2;
        panX = Math.max(-limitX, Math.min(limitX, panX));
        panY = Math.max(-limitY, Math.min(limitY, panY));
        if (zoom == 1.0F) {
            panX = 0;
            panY = 0;
        }
        return true;
    }

    // ------------------------------------------------------------------ text helpers

    private Component sortLabel() {
        return Component.translatable("htzcosmetics.sort." + sort.name().toLowerCase(Locale.ROOT));
    }

    private Component statusText() {
        return switch (OwnCosmetics.status()) {
            case IDLE -> Component.empty();
            case SAVING -> Component.translatable("htzcosmetics.status.saving");
            case SAVED -> Component.translatable("htzcosmetics.status.saved");
            case LOCAL_ONLY -> Component.translatable("htzcosmetics.status.local_only");
            case ERROR -> Component.translatable("htzcosmetics.status.error");
        };
    }

    private int statusColor() {
        return switch (OwnCosmetics.status()) {
            case SAVED -> WORN;
            case ERROR -> 0xFFF08A8A;
            default -> TEXT_DIM;
        };
    }

    static Component categoryName(Category c) {
        return Component.translatable("htzcosmetics.category." + c.name().toLowerCase(Locale.ROOT));
    }

    static Component rarityName(Rarity r) {
        return Component.translatable("htzcosmetics.rarity." + r.name().toLowerCase(Locale.ROOT));
    }

    static int rarityColor(Rarity r) {
        return switch (r) {
            case COMMON -> 0xFFD8DCE3;
            case UNCOMMON -> 0xFF7FE07F;
            case RARE -> 0xFF6FE3F2;
            case EPIC -> 0xFFE58BF0;
            case LEGENDARY -> 0xFFF2C94C;
        };
    }

    @Override
    public void removed() {
        NewCosmetics.markSeen(shownNew);
        shownNew.clear();
        super.removed();
    }

    @Override
    public void onClose() {
        lastView = new ListView(shelf, rarity, sort, query, scrollTarget);
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
