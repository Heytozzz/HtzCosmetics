package com.heytozzz.htzcosmetics.client.gui;

import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.core.config.ClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.BiConsumer;
import java.util.function.Function;

/** Player options: what to show and whether to send/receive the change signal. Saved immediately. */
public final class CosmeticsOptionsScreen extends Screen {
    private final Screen parent;
    private int nextY;
    private int count;

    public CosmeticsOptionsScreen(Screen parent) {
        super(Component.translatable("htzcosmetics.options.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        nextY = 32;
        count = 0;
        toggle("show_others", c -> c.showOthers, (c, v) -> c.showOthers = v);
        toggle("show_own", c -> c.showOwn, (c, v) -> c.showOwn = v);
        toggle("show_own_first_person", c -> c.showOwnFirstPerson, (c, v) -> c.showOwnFirstPerson = v);
        toggle("hide_elytra", c -> c.hideElytra, (c, v) -> c.hideElytra = v);
        toggle("show_emotes", c -> c.showEmotes, (c, v) -> c.showEmotes = v);
        toggle("show_emote_props", c -> c.showEmoteProps, (c, v) -> c.showEmoteProps = v);
        toggle("emote_third_person", c -> c.emoteThirdPerson, (c, v) -> c.emoteThirdPerson = v);
        toggle("suggest_sets", c -> c.suggestSets, (c, v) -> c.suggestSets = v);
        toggle("send_signal", c -> c.sendChangeSignal, (c, v) -> c.sendChangeSignal = v);
        toggle("receive_signal", c -> c.receiveChangeSignal, (c, v) -> c.receiveChangeSignal = v);
        toggle("always_show_armor", c -> c.alwaysShowArmor, (c, v) -> c.alwaysShowArmor = v);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
            .bounds(width / 2 - 100, nextY + 28, 200, 20).build());
    }

    /** Adds an on/off button; two per row, so all of them fit on small screens. */
    private void toggle(String key, Function<ClientConfig, Boolean> getter, BiConsumer<ClientConfig, Boolean> setter) {
        int w = Math.min(210, width / 2 - 12);
        int x = count % 2 == 0 ? width / 2 - w - 3 : width / 2 + 3;
        if (count > 0 && count % 2 == 0) nextY += 24;
        count++;
        CycleButton<Boolean> button = CycleButton.onOffBuilder(getter.apply(ClientState.config()))
            .create(x, nextY, w, 20, Component.translatable("htzcosmetics.options." + key),
                (b, value) -> {
                    setter.accept(ClientState.config(), value);
                    ClientState.saveConfig();
                });
        button.setTooltip(Tooltip.create(Component.translatable("htzcosmetics.options." + key + ".tooltip")));
        addRenderableWidget(button);
    }

    @Override
    //? if >=26.4 {
    /*public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
    *///?} else {
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
    //?}
        g.drawCenteredString(font, title, width / 2, 15, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
