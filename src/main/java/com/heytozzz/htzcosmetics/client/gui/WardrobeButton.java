package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
//? if >=1.20.2
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Small square "wardrobe" button (vanilla button background + our icon) added to the title and pause menus.
 * It is placed next to a vanilla button it can recognise, so it follows layouts changed by other mods; if that
 * button is not there (e.g. the reduced pause menu), nothing is added.
 */
public final class WardrobeButton {
    public static final String MESSAGE_KEY = "htzcosmetics.button.wardrobe";
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(HtzCosmetics.MOD_ID, "wardrobe");
    private static final int SIZE = 20;
    private static final int GAP = 4;

    private WardrobeButton() {
    }

    /**
     * @param buttons the screen's current widgets (read-only use)
     * @return the button to add, or null if this screen gets none
     */
    //? if >=1.20.2 {
    public static SpriteIconButton forScreen(Screen screen, List<? extends AbstractWidget> buttons) {
    //?} else
    /*public static net.minecraft.client.gui.components.Button forScreen(Screen screen, List<? extends AbstractWidget> buttons) {*/
        int x;
        int y;
        int step;
        if (screen instanceof TitleScreen) {
            //? if >=1.20.2 {
            AbstractWidget language = find(buttons, "options.language");
            //?} else
            /*AbstractWidget language = find(buttons, "narrator.button.language");*/
            if (language == null) return null;
            x = language.getX() - SIZE - GAP; // left of the language button...
            y = language.getY();
            step = -(SIZE + GAP);             // ...or further left if that spot is taken (e.g. the 26.2 friends button)
        } else if (screen instanceof PauseScreen) {
            AbstractWidget back = find(buttons, "menu.returnToGame");
            if (back == null) return null;
            x = back.getX() + back.getWidth() + GAP; // right of "Back to Game"...
            y = back.getY();
            step = SIZE + GAP;                       // ...or further right if taken
        } else {
            return null;
        }
        for (int tries = 0; tries < 8 && overlapsAny(buttons, x, y); tries++) x += step;
        if (overlapsAny(buttons, x, y) || x < 0 || x + SIZE > screen.width) return null; // no free spot: skip
        Component label = Component.translatable(MESSAGE_KEY);
        //? if >=1.20.2 {
        SpriteIconButton button = SpriteIconButton.builder(label,
                b -> Minecraft.getInstance().setScreen(new CosmeticsScreen(screen)), true)
            .sprite(ICON, 16, 16)
            .size(SIZE, SIZE)
            .build();
        //?} else {
        /*var button = new com.heytozzz.htzcosmetics.client.legacy.IconButton(label, ICON, SIZE,
            b -> Minecraft.getInstance().setScreen(new CosmeticsScreen(screen)));
        *///?}
        button.setPosition(x, y);
        button.setTooltip(Tooltip.create(label));
        return button;
    }

    private static boolean visible(AbstractWidget w) {
        //? if >=26.4 {
        /*return w.isVisible();
        *///?} else {
        return w.visible;
        //?}
    }

    private static boolean overlapsAny(List<? extends AbstractWidget> buttons, int x, int y) {
        for (AbstractWidget w : buttons) {
            if (visible(w) && x < w.getX() + w.getWidth() && x + SIZE > w.getX()
                && y < w.getY() + w.getHeight() && y + SIZE > w.getY()) return true;
        }
        return false;
    }

    private static AbstractWidget find(List<? extends AbstractWidget> buttons, String key) {
        for (AbstractWidget w : buttons) {
            if (w.getMessage().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) return w;
        }
        return null;
    }
}
