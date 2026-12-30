package com.heytozzz.htzcosmetics.client.legacy;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.client.ClientBootstrap;
import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.Emotes;
import com.heytozzz.htzcosmetics.client.OwnCosmetics;
import com.heytozzz.htzcosmetics.client.RemoteSync;
import com.heytozzz.htzcosmetics.client.gui.CosmeticsScreen;
import com.heytozzz.htzcosmetics.client.gui.EmoteWheelScreen;
import com.heytozzz.htzcosmetics.client.gui.GuiCompat;
import com.heytozzz.htzcosmetics.client.gui.KeyBindings;
import com.heytozzz.htzcosmetics.client.render.AnimatedTextures;
import com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.function.Predicate;

/** What Forge and NeoForge share: keys, ticks, glows and the /htzcosmetics command. The loaders' classes only call it. */
public final class LegacyClient {
    public static final KeyMapping OPEN = GuiCompat.keyMapping("key.htzcosmetics.open", InputConstants.KEY_J);
    public static final KeyMapping WHEEL = GuiCompat.keyMapping("key.htzcosmetics.emotes", InputConstants.KEY_B);

    private LegacyClient() {
    }

    /** Client start, once the game can be used. */
    public static void start() {
        HtzCosmetics.LOGGER.info("HtzCosmetics {} loaded on Minecraft {}", HtzCosmetics.VERSION, HtzCosmetics.MINECRAFT);
        KeyBindings.emoteWheelKey = () -> InputConstants.getKey(WHEEL.saveString()).getValue();
        //? if <1.20.2
        /*com.heytozzz.htzcosmetics.client.ClientState.NETWORK.execute(PlayerSkin::loadOwn);*/
        ClientBootstrap.init();
    }

    /** End of every client tick. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        RemoteSync.tick(mc);
        AnimatedTextures.tick();
        while (OPEN.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new CosmeticsScreen(null));
        }
        while (WHEEL.consumeClick()) {
            if (mc.screen == null && mc.player != null) mc.setScreen(new EmoteWheelScreen());
        }
    }

    /** After water, stained glass and other see-through blocks. */
    public static void drawGlows() {
        CosmeticRenderUtil.flushGlows((pose, type, body) -> {
            var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
            body.accept(pose, buffers.getBuffer(type));
            buffers.endBatch(type);
        });
    }

    public static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(HtzCosmetics.MOD_ID)
            .executes(ctx -> say(ctx, Component.translatable("htzcosmetics.command.status", HtzCosmetics.VERSION,
                CosmeticLibrary.get().available().size())))
            .then(Commands.literal("list").executes(LegacyClient::list))
            .then(Commands.literal("menu").executes(ctx -> {
                // Deferred: the chat screen closes right after the command runs.
                Minecraft mc = Minecraft.getInstance();
                mc.tell(() -> mc.setScreen(new CosmeticsScreen(null)));
                return 1;
            }))
            .then(Commands.literal("reload").executes(ctx -> {
                ClientBootstrap.loadCosmetics(true);
                return say(ctx, Component.translatable("htzcosmetics.command.reloading"));
            }))
            .then(Commands.literal("equip").then(Commands.argument("id", StringArgumentType.word())
                .suggests(ids(def -> !def.category().isEmote(), false)).executes(LegacyClient::equip)))
            .then(Commands.literal("emote")
                .then(Commands.literal("stop").executes(ctx -> {
                    Emotes.stopOwn();
                    return 1;
                }))
                .then(Commands.argument("id", StringArgumentType.word())
                    .suggests(ids(def -> def.category().isEmote(), false)).executes(LegacyClient::emote)))
            .then(Commands.literal("unequip").then(Commands.argument("id", StringArgumentType.word())
                .suggests(ids(def -> OwnCosmetics.isEquipped(def.id()), true)).executes(LegacyClient::unequip))));
    }

    private static SuggestionProvider<CommandSourceStack> ids(Predicate<CosmeticDefinition> filter, boolean all) {
        return (ctx, builder) -> {
            if (all) builder.suggest("all");
            for (CosmeticDefinition def : CosmeticLibrary.get().available()) {
                if (filter.test(def)) builder.suggest(def.id());
            }
            return builder.buildFuture();
        };
    }

    private static int say(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendSuccess(() -> text, false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, Component text) {
        ctx.getSource().sendFailure(text);
        return 0;
    }

    private static String name(CosmeticDefinition def) {
        return def.displayName(Minecraft.getInstance().getLanguageManager().getSelected());
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        var available = CosmeticLibrary.get().available();
        if (available.isEmpty()) return fail(ctx, Component.translatable("htzcosmetics.command.none"));
        for (CosmeticDefinition def : available) {
            say(ctx, Component.literal("- " + def.id() + " : " + name(def) + " [" + def.category() + ", " + def.rarity() + "]"));
        }
        return available.size();
    }

    private static int equip(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        CosmeticDefinition def = CosmeticLibrary.get().definition(id);
        if (def == null) return fail(ctx, Component.translatable("htzcosmetics.command.unknown", id));
        if (def.category().isEmote()) { // emotes go into the wheel, in the first free slot
            int slot = Emotes.slotOf(id);
            if (slot < 0) slot = Emotes.wheel().indexOf("");
            if (slot < 0) return fail(ctx, Component.translatable("htzcosmetics.command.wheel_full"));
            Emotes.assign(slot, def);
            return say(ctx, Component.translatable("htzcosmetics.command.emote_slot", Component.literal(name(def)),
                Emotes.slotLabel(slot)));
        }
        OwnCosmetics.equip(def);
        return say(ctx, Component.translatable("htzcosmetics.command.equipped", Component.literal(name(def))));
    }

    private static int emote(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        CosmeticDefinition def = CosmeticLibrary.get().definition(id);
        if (def == null || !def.category().isEmote()) {
            return fail(ctx, Component.translatable("htzcosmetics.command.not_emote", id));
        }
        return Emotes.play(id) ? 1 : 0;
    }

    private static int unequip(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        if (id.equals("all")) {
            OwnCosmetics.unequipAll();
            return say(ctx, Component.translatable("htzcosmetics.command.unequipped_all"));
        }
        return OwnCosmetics.unequip(id) ? say(ctx, Component.translatable("htzcosmetics.command.unequipped", id))
            : fail(ctx, Component.translatable("htzcosmetics.command.not_worn", id));
    }
}
