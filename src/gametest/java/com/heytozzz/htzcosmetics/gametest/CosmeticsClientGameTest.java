package com.heytozzz.htzcosmetics.gametest;

import com.heytozzz.htzcosmetics.client.ArmorVisibility;
import com.heytozzz.htzcosmetics.client.ChangeSignal;
import com.heytozzz.htzcosmetics.client.Presets;

import com.heytozzz.htzcosmetics.client.ClientBootstrap;
import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.client.CosmeticLibrary;
import com.heytozzz.htzcosmetics.client.Emotes;
import com.heytozzz.htzcosmetics.client.OwnCosmetics;
import com.heytozzz.htzcosmetics.client.gui.EmoteWheelScreen;
import com.heytozzz.htzcosmetics.client.gui.CosmeticsOptionsScreen;
import com.heytozzz.htzcosmetics.client.gui.CosmeticsScreen;
import com.heytozzz.htzcosmetics.client.gui.EmotePagesScreen;
import com.heytozzz.htzcosmetics.client.gui.SkinsScreen;
import com.heytozzz.htzcosmetics.client.skin.SkinOverrides;
import com.heytozzz.htzcosmetics.client.skin.Skins;
import com.heytozzz.htzcosmetics.client.render.AnimationTracker;
import com.heytozzz.htzcosmetics.core.config.ArmorPieces;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.heytozzz.htzcosmetics.core.signal.ChangeSignalPolicy;
import com.heytozzz.htzcosmetics.mixin.SkinPartsAccessor;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Automated in-game check (run: gradlew :1.21.8-fabric:runClientGameTest):
 * <ol>
 *   <li>downloads the signed site from GitHub Pages (production path, with disk cache);</li>
 *   <li>asks the real backend about a test player (row 00000000000040008000000000000001 in D1);</li>
 *   <li>equips every cosmetic through the normal player flow (save is "local only" on this offline dev account);</li>
 *   <li>checks that the server relays the change-signal bit;</li>
 *   <li>saves screenshots (versions/1.21.8-fabric/build/run/clientGameTest/screenshots).</li>
 * </ol>
 */
public final class CosmeticsClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        enableCompatPacks(context);
        context.waitFor(mc -> mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen, 600);
        context.waitTicks(60); // let the title screen finish fading in
        context.takeScreenshot("htz_title_screen");
        context.waitFor(mc -> CosmeticLibrary.get().definition("top_hat") != null, 600);
        context.runOnClient(mc -> OwnCosmetics.equip(CosmeticLibrary.get().definition("top_hat")));
        clickWardrobeButton(context, "title");
        context.runOnClient(mc -> ((CosmeticsScreen) mc.screen).regionCenter("back")); // keep screen
        context.takeScreenshot("htz_title_preview_front");
        click(context, "preview:back");
        context.takeScreenshot("htz_title_preview_back");
        click(context, "preview:front");
        zoomAndMove(context, "title");
        click(context, "back");
        check(context, mc -> mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen,
            "back arrow returns to the title screen");
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            //? if >=26.3 {
            /*world.getConnection().waitForChunksRender();
            *///?} else if >=26.1 {
            /*world.getClientLevel().waitForChunksRender();
            *///?} else {
            world.getClientWorld().waitForChunksRender();
            //?}
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("weather clear");

            context.waitFor(mc -> !CosmeticLibrary.get().available().isEmpty(), 600);

            UUID probe = UUID.fromString("00000000-0000-4000-8000-000000000001");
            try {
                Map<UUID, List<String>> remote = ClientBootstrap.backend().fetchEquipped(List.of(probe));
                System.out.println("[htz-gametest] backend says " + probe + " wears " + remote.get(probe));
                if (!List.of("top_hat").equals(remote.get(probe))) throw new AssertionError("unexpected backend answer: " + remote);
            } catch (Exception e) {
                throw new AssertionError("backend request failed", e);
            }

            // Normal player flow: equip -> debounced save. A dev account has no Mojang certificate: LOCAL_ONLY.
            context.runOnClient(mc -> {
                for (CosmeticDefinition def : CosmeticLibrary.get().available()) OwnCosmetics.equip(def);
            });
            context.waitFor(mc -> OwnCosmetics.status() != OwnCosmetics.Status.SAVING, 600);
            OwnCosmetics.Status status = context.computeOnClient(mc -> OwnCosmetics.status());
            System.out.println("[htz-gametest] save status: " + status);
            if (status != OwnCosmetics.Status.LOCAL_ONLY) throw new AssertionError("expected LOCAL_ONLY, got " + status);

            // Change signal: the bit we send must come back through the server's synced player data.
            byte before = context.computeOnClient(mc -> mc.player.getEntityData().get(SkinPartsAccessor.htzcosmetics$skinPartsData()));
            context.runOnClient(mc -> ChangeSignal.send());
            context.waitTicks(20);
            byte after = context.computeOnClient(mc -> mc.player.getEntityData().get(SkinPartsAccessor.htzcosmetics$skinPartsData()));
            System.out.println("[htz-gametest] skin parts byte before=" + (before & 0xFF) + " after=" + (after & 0xFF));
            if (((before ^ after) & ChangeSignalPolicy.SIGNAL_BIT) == 0) throw new AssertionError("signal bit was not relayed");
            if ((before & 0x7F) != (after & 0x7F)) throw new AssertionError("visible skin parts changed");

            context.runOnClient(mc -> {
                hideGui(mc, true);
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                mc.player.setYRot(0);
                mc.player.setXRot(0);
            });
            context.waitTicks(20);
            context.takeScreenshot("htz_front");

            // Motion: walking, sneaking and looking down (animation mods move the head in these poses).
            context.getInput().holdKey(o -> o.keyUp);
            context.waitTicks(8);
            context.takeScreenshot("htz_walk");
            context.getInput().releaseKey(o -> o.keyUp);
            context.getInput().holdKey(o -> o.keyShift);
            context.waitTicks(10);
            context.takeScreenshot("htz_sneak");
            context.getInput().releaseKey(o -> o.keyShift);
            context.runOnClient(mc -> mc.player.setXRot(40));
            context.waitTicks(10);
            context.takeScreenshot("htz_look_down");

            // Animated cosmetic (if published): two shots 1 s apart must differ (spin + float).
            boolean hasHalo = context.computeOnClient(mc -> CosmeticLibrary.get().definition("angel_halo") != null);
            if (hasHalo) {
                context.runOnClient(mc -> {
                    OwnCosmetics.equip(CosmeticLibrary.get().definition("angel_halo"));
                    mc.player.setXRot(15);
                });
                context.waitTicks(5);
                context.takeScreenshot("htz_halo_a");
                context.waitTicks(15);
                context.takeScreenshot("htz_halo_b");
                context.runOnClient(mc -> OwnCosmetics.equip(CosmeticLibrary.get().definition("top_hat")));
            }

            auraShots(context, world, "plain"); // the same scene as with shaders, to compare
            shaderShots(context, world, hasHalo);

            // -PhtzShot=<id>[,<id>...]: close shots of cosmetics (front and side), e.g. to check a new model in game.
            for (String shot : System.getProperty("htzcosmetics.test.shot", "").split(",")) {
                if (shot.isBlank()) continue;
                context.waitFor(mc -> CosmeticLibrary.get().definition(shot) != null, 200);
                if (context.computeOnClient(mc -> CosmeticLibrary.get().definition(shot).category().isEmote())) {
                    // An emote: play it and take a shot every few ticks, from the side.
                    context.runOnClient(mc -> {
                        mc.player.setYRot(60);
                        mc.player.setXRot(10);
                        Emotes.play(shot);
                        mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    });
                    for (int k = 0; k < 8; k++) {
                        context.waitTicks(5);
                        context.takeScreenshot("htz_shot_" + shot + "_" + k);
                    }
                    context.runOnClient(mc -> {
                        Emotes.stopOwn();
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                        mc.player.setYRot(0);
                    });
                    continue;
                }
                context.runOnClient(mc -> {
                    OwnCosmetics.unequipAll(); // only this cosmetic, so it is easy to see
                    OwnCosmetics.equip(CosmeticLibrary.get().definition(shot));
                    mc.player.setYRot(0);
                    mc.player.setXRot(10);
                });
                context.waitTicks(10);
                context.takeScreenshot("htz_shot_" + shot + "_front");
                context.runOnClient(mc -> mc.player.setYRot(60));
                context.waitTicks(10);
                context.takeScreenshot("htz_shot_" + shot + "_side");
                context.runOnClient(mc -> mc.player.setYRot(90)); // straight from the side
                context.waitTicks(10);
                context.takeScreenshot("htz_shot_" + shot + "_stand");
                context.getInput().holdKey(o -> o.keyShift); // crouching: fixed pieces must not tilt
                context.waitTicks(10);
                context.takeScreenshot("htz_shot_" + shot + "_sneak");
                context.getInput().releaseKey(o -> o.keyShift);
                context.runOnClient(mc -> {
                    OwnCosmetics.equip(CosmeticLibrary.get().definition("top_hat"));
                    mc.player.setYRot(0);
                    mc.player.setXRot(0);
                });
            }

            // New cosmetic types (only with -PhtzTestSite, which includes src/gametest/cosmetics):
            // clothing on several body parts, a glowing crown with bloom, and an aura. Day and night shots.
            boolean hasNewTypes = context.computeOnClient(mc -> CosmeticLibrary.get().definition("test_shirt") != null);
            if (hasNewTypes) {
                List<String> newTypes = List.of("test_shirt", "test_shoes", "test_glow_crown", "test_aura");
                context.runOnClient(mc -> {
                    for (String id : newTypes) OwnCosmetics.equip(CosmeticLibrary.get().definition(id));
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    mc.player.setXRot(0);
                });
                context.waitTicks(10);
                check(context, mc -> newTypes.stream().allMatch(OwnCosmetics::isEquipped), "new cosmetic types can be worn together");
                context.takeScreenshot("htz_new_types_day");
                context.getInput().holdKey(o -> o.keyUp);
                context.waitTicks(8);
                context.takeScreenshot("htz_new_types_walk");
                context.getInput().releaseKey(o -> o.keyUp);
                world.getServer().runCommand("time set midnight");
                context.waitTicks(20);
                context.takeScreenshot("htz_new_types_night");
                world.getServer().runCommand("time set noon");
                // The aura in front of glass and water (translucent blocks drawn after the player).
                context.runOnClient(mc -> mc.player.setYRot(0)); // facing south: the wall goes to the north
                context.waitTicks(2);
                world.getServer().runCommand("execute as @a at @s run fill ~-3 ~ ~-2 ~3 ~3 ~-2 minecraft:glass");
                context.waitTicks(10);
                context.takeScreenshot("htz_aura_glass");
                world.getServer().runCommand("execute as @a at @s run fill ~-3 ~ ~-2 ~3 ~3 ~-2 minecraft:water");
                context.waitTicks(10);
                context.takeScreenshot("htz_aura_water");
                world.getServer().runCommand("execute as @a at @s run fill ~-6 ~-2 ~-8 ~6 ~4 ~-1 minecraft:air replace minecraft:water");
                world.getServer().runCommand("execute as @a at @s run fill ~-3 ~ ~-2 ~3 ~3 ~-2 minecraft:air");
                context.waitTicks(5);
                context.setScreen(() -> new CosmeticsScreen(null));
                context.waitTicks(10);
                context.takeScreenshot("htz_new_types_preview");

                // Colours: pick a palette square for the shirt, then a point on the colour wheel, with real clicks.
                context.runOnClient(mc -> ((CosmeticsScreen) mc.screen).openColorWindow("test_shirt"));
                context.waitTicks(3);
                click(context, "color:swatch:2"); // third square: #3070FF
                context.waitTicks(3);
                check(context, mc -> Integer.valueOf(0x3070FF).equals(OwnCosmetics.color("test_shirt")),
                    "clicking a colour square colours the cosmetic");
                context.takeScreenshot("htz_color_window");
                int[] wheel = context.computeOnClient(mc -> {
                    int[] w = ((CosmeticsScreen) mc.screen).wheelCenter();
                    return new int[]{w[0] + 20, w[1]}; // to the right of the centre: a red, fairly saturated
                });
                clickAt(context, wheel[0], wheel[1]);
                context.waitTicks(3);
                check(context, mc -> {
                    Integer c = OwnCosmetics.color("test_shirt");
                    return c != null && (c >> 16 & 255) > 200 && (c & 255) < 150;
                }, "the colour wheel picks a custom colour");
                context.runOnClient(mc -> {
                    ((CosmeticsScreen) mc.screen).openColorWindow("test_aura");
                });
                context.waitTicks(3);
                click(context, "color:swatch:2"); // aura: #FF4040
                context.waitTicks(3);
                check(context, mc -> Integer.valueOf(0xFF4040).equals(OwnCosmetics.color("test_aura")),
                    "the aura colour can be changed");
                click(context, "color:close");
                context.waitTicks(5);
                context.takeScreenshot("htz_colored_preview");
                favoritesAndSets(context, newTypes);
                context.setScreen(() -> null);
                context.waitTicks(5);
                context.takeScreenshot("htz_colored_world");
                context.runOnClient(mc -> {
                    for (String id : newTypes) OwnCosmetics.unequip(id);
                    OwnCosmetics.equip(CosmeticLibrary.get().definition("top_hat"));
                });
                context.waitTicks(5);
            }

            // Motion animations and elytra hiding (only with -PhtzTestSite, which has test_motion: a cube on the head that
            // spins when idle, rises and holds while jumping, grows once while gliding; it hides the elytra).
            boolean hasMotion = context.computeOnClient(mc -> CosmeticLibrary.get().definition("test_motion") != null);
            if (hasMotion) {
                context.runOnClient(mc -> {
                    OwnCosmetics.equip(CosmeticLibrary.get().definition("test_motion"));
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    mc.player.setXRot(20);
                });
                world.getServer().runCommand("item replace entity @a armor.chest with minecraft:elytra");
                context.waitTicks(10);
                context.takeScreenshot("htz_motion_elytra_hidden");
                context.runOnClient(mc -> ClientState.config().showOwn = false);
                context.waitTicks(2);
                context.takeScreenshot("htz_motion_elytra_shown");
                context.runOnClient(mc -> ClientState.config().showOwn = true);

                context.getInput().holdKey(o -> o.keyJump);
                context.waitTicks(4);
                check(context, mc -> AnimationTracker.motion(mc.player, 0) == AnimationClip.Trigger.JUMP, "jumping is JUMP");
                context.waitTicks(2);
                context.takeScreenshot("htz_motion_jump");
                context.getInput().releaseKey(o -> o.keyJump);
                context.waitTicks(30);
                check(context, mc -> AnimationTracker.motion(mc.player, 0) == AnimationClip.Trigger.IDLE, "landed is IDLE");

                String ground = context.computeOnClient(mc -> String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f",
                    mc.player.getX(), mc.player.getY(), mc.player.getZ()));
                world.getServer().runCommand("execute as @a at @s run tp @s ~ ~40 ~");
                context.waitTicks(10);
                world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().get(0).startFallFlying());
                context.waitTicks(5);
                check(context, mc -> AnimationTracker.motion(mc.player, 0) == AnimationClip.Trigger.GLIDE, "gliding is GLIDE");
                context.takeScreenshot("htz_motion_glide");
                // Back down safely (a 40 block fall would kill the player and end the test).
                world.getServer().runCommand("effect give @a minecraft:slow_falling 30 0 true");
                world.getServer().runCommand("tp @a " + ground);
                world.getServer().runCommand("item replace entity @a armor.chest with minecraft:air");
                context.waitFor(mc -> mc.player.onGround(), 400);
                world.getServer().runCommand("effect clear @a");
                context.runOnClient(mc -> OwnCosmetics.equip(CosmeticLibrary.get().definition("top_hat")));
                context.waitTicks(5);
            }

            // Cosmetics that move the player (test_reach: left arm out when idle, right arm forward when crouching)
            // and emotes (test_emote: waving right arm with a ball, head tilt, small hop), with -PhtzTestSite.
            boolean hasEmote = context.computeOnClient(mc -> CosmeticLibrary.get().definition("test_emote") != null
                && CosmeticLibrary.get().definition("test_reach") != null);
            if (hasEmote) {
                context.runOnClient(mc -> {
                    OwnCosmetics.equip(CosmeticLibrary.get().definition("test_reach"));
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    mc.player.setXRot(10);
                });
                context.waitTicks(10);
                check(context, mc -> AnimationTracker.of(mc.player).pose().any(), "a cosmetic moves the player's arm");
                context.takeScreenshot("htz_reach_idle");
                context.getInput().holdKey(o -> o.keyShift);
                context.waitTicks(15);
                context.takeScreenshot("htz_reach_sneak");
                context.getInput().releaseKey(o -> o.keyShift);
                context.waitTicks(5);
                context.runOnClient(mc -> OwnCosmetics.unequip("test_reach"));

                // The wheel: put the emote in slot 1, open the wheel, click the slot.
                context.runOnClient(mc -> {
                    Emotes.assign(0, CosmeticLibrary.get().definition("test_emote"));
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                });
                context.setScreen(EmoteWheelScreen::new);
                context.waitTicks(3);
                context.takeScreenshot("htz_emote_wheel");
                int[] slot = context.computeOnClient(mc -> ((EmoteWheelScreen) mc.screen).slotPosition(0));
                clickAt(context, slot[0], slot[1]);
                context.waitTicks(2);
                check(context, mc -> mc.screen == null && Emotes.current(ClientState.self()) != null,
                    "clicking a wheel slot plays the emote and closes the wheel");
                check(context, mc -> mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK,
                    "an emote switches to third person");
                context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
                context.waitTicks(10);
                check(context, mc -> AnimationTracker.of(mc.player).pose().any(), "the emote moves the player");
                context.takeScreenshot("htz_emote_playing");
                context.waitTicks(10);
                context.takeScreenshot("htz_emote_playing_2");
                context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
                context.getInput().holdKey(o -> o.keyUp);
                context.waitTicks(10);
                context.getInput().releaseKey(o -> o.keyUp);
                context.waitTicks(2);
                check(context, mc -> Emotes.current(ClientState.self()) == null, "walking stops the emote");
                check(context, mc -> mc.options.getCameraType() == CameraType.FIRST_PERSON,
                    "the camera goes back to first person");

                // The wardrobe's Emotes category: the player doing each emote; a click opens the slot window.
                context.setScreen(() -> new CosmeticsScreen(null));
                context.runOnClient(mc -> ((CosmeticsScreen) mc.screen).selectCategory(
                    com.heytozzz.htzcosmetics.core.manifest.Category.EMOTE));
                context.waitTicks(10);
                context.takeScreenshot("htz_wardrobe_emotes");
                click(context, "card:test_emote");
                check(context, mc -> "test_emote".equals(((CosmeticsScreen) mc.screen).slotWindowFor()),
                    "clicking an emote opens the wheel slot window");
                context.takeScreenshot("htz_emote_slot_window");
                click(context, "slot:2");
                check(context, mc -> Emotes.slotOf("test_emote") == 2 && Emotes.wheel().get(0).isEmpty(),
                    "choosing a slot moves the emote there");
                // Saved pages: keep this one, empty it, put it back, undo that.
                click(context, "card:test_emote");
                click(context, "slot:saved_pages");
                click(context, "pages:new");
                context.getInput().typeChars("Baile día");
                context.waitTicks(2);
                context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN);
                context.waitTicks(2);
                check(context, mc -> Presets.emotePages().size() == 1 && Presets.emotePages().get(0).name().equals("Baile día")
                    && Presets.emotePages().get(0).slots().equals(Emotes.page(0)), "Enter saves the page of emotes");
                context.takeScreenshot("htz_emote_pages");
                context.runOnClient(mc -> Emotes.setPage(0, List.of()));
                context.waitTicks(2);
                click(context, "pages:use:0");
                check(context, mc -> Emotes.slotOf("test_emote") == 2, "Use puts the saved page back");
                click(context, "pages:undo");
                check(context, mc -> Emotes.slotOf("test_emote") == -1, "and Undo takes it away");
                click(context, "pages:delete:0");
                click(context, "pages:delete:0");
                check(context, mc -> Presets.emotePages().isEmpty(), "a saved page is deleted with two clicks");
                click(context, "pages:close");
                check(context, mc -> mc.screen instanceof CosmeticsScreen, "closing goes back to the wardrobe");
                context.setScreen(() -> null);
                context.runOnClient(mc -> Emotes.unassign("test_emote"));
                context.waitTicks(2);
            }

            hideArmor(context, world);
            severalAndSkins(context);

            context.runOnClient(mc -> {
                mc.player.setXRot(10);
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            });
            context.waitTicks(5);
            context.takeScreenshot("htz_back");

            context.runOnClient(mc -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                hideGui(mc, false);
            });
            context.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
            context.waitTicks(5);
            context.takeScreenshot("htz_inventory");
            if (context.computeOnClient(mc -> CosmeticLibrary.get().definition("test_aura") != null)) {
                // An aura in the inventory: its glow must face the screen and hug the body.
                context.runOnClient(mc -> OwnCosmetics.equip(CosmeticLibrary.get().definition("test_aura")));
                context.waitTicks(5);
                context.takeScreenshot("htz_inventory_aura");
                context.runOnClient(mc -> OwnCosmetics.unequip("test_aura"));
            }
            check(context, mc -> com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil.slimArms(
                new net.minecraft.client.model.PlayerModel(mc.getEntityModels().bakeLayer(
                    net.minecraft.client.model.geom.ModelLayers.PLAYER_SLIM), true))
                && !com.heytozzz.htzcosmetics.client.render.CosmeticRenderUtil.slimArms(
                new net.minecraft.client.model.PlayerModel(mc.getEntityModels().bakeLayer(
                    net.minecraft.client.model.geom.ModelLayers.PLAYER), false)), "slim arms are recognised");

            context.setScreen(() -> new CosmeticsScreen(null));
            context.waitTicks(10);
            context.takeScreenshot("htz_equip_screen");
            // The card grid scrolls with the mouse wheel instead of pages.
            int[] grid = context.computeOnClient(mc -> ((CosmeticsScreen) mc.screen).gridCenter());
            double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
            context.getInput().setCursorPos(grid[0] * scale, grid[1] * scale);
            context.getInput().scroll(-3);
            context.waitTicks(2);
            check(context, mc -> ((CosmeticsScreen) mc.screen).gridScroll() > 0, "the mouse wheel scrolls the cards");
            context.takeScreenshot("htz_wardrobe_scrolled");
            context.getInput().scroll(10);
            context.waitTicks(2);
            // Real mouse clicks on the wardrobe (what a player does).
            click(context, "equipped_button");
            check(context, mc -> ((CosmeticsScreen) mc.screen).isEquippedWindowOpen(), "Equipped button opens the window");
            context.takeScreenshot("htz_equipped_window");
            clickInList(context, "window:remove:top_hat");
            check(context, mc -> !OwnCosmetics.isEquipped("top_hat"), "Remove takes the cosmetic off");
            clickAt(context, 3, 3);
            check(context, mc -> !((CosmeticsScreen) mc.screen).isEquippedWindowOpen(), "click outside closes the window");
            if (hasHalo) {
                // The wardrobe opens at the sets: go to the hats first.
                context.runOnClient(mc -> ((CosmeticsScreen) mc.screen).selectCategory(com.heytozzz.htzcosmetics.core.manifest.Category.HEAD));
                context.waitTicks(2);
                click(context, "card:angel_halo");
                check(context, mc -> OwnCosmetics.isEquipped("angel_halo"), "clicking a card equips it");
                click(context, "equipped_button");
                clickInList(context, "window:go:angel_halo");
                check(context, mc -> {
                    CosmeticsScreen s = (CosmeticsScreen) mc.screen;
                    return !s.isEquippedWindowOpen() && s.selectedCategory() == com.heytozzz.htzcosmetics.core.manifest.Category.HEAD;
                }, "Go closes the window and jumps to the cosmetic's category");
                context.takeScreenshot("htz_after_go");
            }
            // Drag the preview to rotate the player.
            int[] center = context.computeOnClient(mc -> ((CosmeticsScreen) mc.screen).previewCenter());
            double guiScale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
            context.getInput().setCursorPos(center[0] * guiScale, center[1] * guiScale);
            context.getInput().holdMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTick();
            context.getInput().moveCursor(60 * guiScale, 0);
            context.waitTick();
            context.getInput().moveCursor(0, 15 * guiScale); // and up/down tilts it
            context.waitTick();
            context.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(2);
            check(context, mc -> ((CosmeticsScreen) mc.screen).previewYaw() != 0, "dragging rotates the preview");
            check(context, mc -> ((CosmeticsScreen) mc.screen).previewPitch() != 0, "dragging up/down tilts the preview");
            context.takeScreenshot("htz_preview_dragged");
            zoomAndMove(context, "world");

            // Big screen: 1920x1080 at GUI scale 3 (rarity filter shows as chips).
            context.runOnClient(mc -> mc.options.guiScale().set(3));
            context.getInput().resizeWindow(1920, 1080); // the resize applies the new GUI scale
            context.waitTicks(5);
            context.takeScreenshot("htz_equip_screen_1080p");

            context.setScreen(() -> null);
            context.runOnClient(mc -> mc.pauseGame(false));
            context.waitTicks(3);
            context.takeScreenshot("htz_pause_screen");
            clickWardrobeButton(context, "pause");

            context.setScreen(() -> new CosmeticsOptionsScreen(null));
            context.waitTicks(5);
            context.takeScreenshot("htz_options_screen");
            context.setScreen(() -> null);
        }
    }

    /**
     * Favourite colours, applying one colour to several cosmetics, and saved sets, all with real clicks in the
     * wardrobe (which is open, with the {@code newTypes} test cosmetics worn: test_shirt allows any colour,
     * test_aura only its palette #40E0FF/#FF4040/#FFD24A).
     */
    private static void favoritesAndSets(ClientGameTestContext context, List<String> newTypes) {
        context.runOnClient(mc -> {
            ClientState.config().favoriteColors = new java.util.ArrayList<>();
            ClientState.config().outfits = new java.util.ArrayList<>();
            ((CosmeticsScreen) mc.screen).openColorWindow("test_aura"); // the aura wears #FF4040 now
        });
        context.waitTicks(3);
        click(context, "favorite:save");
        check(context, mc -> Presets.favoriteColors().equals(List.of(0xFF4040)), "saving a favourite colour");
        context.runOnClient(mc -> ((CosmeticsScreen) mc.screen).openColorWindow("test_shirt"));
        context.waitTicks(3);
        click(context, "favorite:0");
        check(context, mc -> Integer.valueOf(0xFF4040).equals(OwnCosmetics.color("test_shirt")),
            "clicking a favourite colours the cosmetic");
        click(context, "color:swatch:2"); // #3070FF
        click(context, "favorite:save");
        check(context, mc -> Presets.favoriteColors().equals(List.of(0xFF4040, 0x3070FF)), "a second favourite");
        context.waitTicks(3);
        context.takeScreenshot("htz_favorites");

        // "Apply to others": the aura does not allow #3070FF (shown, not tickable); give it #FF4040 instead.
        context.runOnClient(mc -> OwnCosmetics.setColor("test_aura", null));
        click(context, "color:apply_others");
        check(context, mc -> ((CosmeticsScreen) mc.screen).isApplyWindowOpen(), "Apply to others opens the window");
        check(context, mc -> ((CosmeticsScreen) mc.screen).regionCenter("apply:tick:test_aura") == null,
            "a cosmetic that does not allow the colour cannot be ticked");
        context.takeScreenshot("htz_apply_window");
        click(context, "apply:color:0"); // #FF4040
        click(context, "apply:tick:test_aura");
        context.takeScreenshot("htz_apply_ticked");
        click(context, "apply:selected");
        check(context, mc -> Integer.valueOf(0xFF4040).equals(OwnCosmetics.color("test_aura"))
            && Integer.valueOf(0x3070FF).equals(OwnCosmetics.color("test_shirt")), "apply to the ticked cosmetics only");
        // From the Equipped window: apply to all.
        click(context, "equipped_button");
        click(context, "window:colours");
        click(context, "apply:color:0");
        click(context, "apply:all");
        check(context, mc -> Integer.valueOf(0xFF4040).equals(OwnCosmetics.color("test_shirt")), "apply to all");
        // A favourite is forgotten with a right click.
        context.runOnClient(mc -> Presets.addFavorite(0x123456));
        context.runOnClient(mc -> ((CosmeticsScreen) mc.screen).openColorWindow("test_shirt"));
        context.waitTicks(3);
        rightClick(context, "favorite:2");
        check(context, mc -> !Presets.isFavorite(0x123456), "right click removes a favourite");
        // Secondary colours: the shirt's brown can change apart from its main colour.
        click(context, "color:part:1");
        click(context, "color:swatch:2");
        check(context, mc -> OwnCosmetics.entries().contains("test_shirt:ff4040:3070ff"), "a secondary colour changes apart");
        context.waitTicks(3);
        context.takeScreenshot("htz_color_secondary");
        click(context, "color:swatch:0");
        check(context, mc -> OwnCosmetics.entries().contains("test_shirt:ff4040"), "and goes back to the texture's own");
        click(context, "color:close");

        // Sets: save what is worn, take everything off, wear the set again (one save), rename, delete.
        click(context, "sets_button");
        check(context, mc -> ((CosmeticsScreen) mc.screen).isSetsWindowOpen(), "Sets button opens the window");
        context.takeScreenshot("htz_sets_empty");
        click(context, "sets:new");
        context.getInput().typeChars("Fiesta día");
        context.waitTicks(2);
        context.takeScreenshot("htz_sets_naming");
        context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_RETURN);
        context.waitTicks(2);
        check(context, mc -> Presets.outfits().size() == 1 && Presets.outfits().get(0).name().equals("Fiesta día")
            && Presets.outfits().get(0).items().contains("test_shirt:ff4040"), "Enter saves the set with its colours");
        context.runOnClient(mc -> {
            OwnCosmetics.unequipAll();
            List<com.heytozzz.htzcosmetics.core.config.Outfit> sets = new java.util.ArrayList<>(Presets.outfits());
            sets.add(new com.heytozzz.htzcosmetics.core.config.Outfit("Viejo", List.of("no_such_hat", "test_shoes")));
            ClientState.config().outfits = sets;
        });
        context.waitFor(mc -> OwnCosmetics.status() != OwnCosmetics.Status.SAVING, 600);
        click(context, "sets:wear:0");
        check(context, mc -> newTypes.stream().allMatch(OwnCosmetics::isEquipped)
            && Integer.valueOf(0xFF4040).equals(OwnCosmetics.color("test_shirt")), "Wear puts the whole set on");
        check(context, mc -> OwnCosmetics.status() == OwnCosmetics.Status.SAVING, "wearing a set is saved");
        context.takeScreenshot("htz_sets_list");
        click(context, "sets:wear:1");
        check(context, mc -> OwnCosmetics.isEquipped("test_shoes") && !OwnCosmetics.isEquipped("test_shirt"),
            "a set skips cosmetics that no longer exist");
        context.takeScreenshot("htz_sets_missing");
        click(context, "sets:rename:0");
        for (int i = 0; i < 12; i++) context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE);
        context.getInput().typeChars("Noche");
        click(context, "sets:name_save");
        check(context, mc -> Presets.outfits().get(0).name().equals("Noche"), "renaming a set");
        click(context, "sets:delete:1");
        check(context, mc -> Presets.outfits().size() == 2, "the first Delete click only asks");
        click(context, "sets:delete:1");
        check(context, mc -> Presets.outfits().size() == 1, "the second Delete click deletes");
        click(context, "sets:wear:0");
        click(context, "sets:close");
        check(context, mc -> !((CosmeticsScreen) mc.screen).isSetsWindowOpen(), "the Sets window closes");
        context.waitTicks(3);
        context.takeScreenshot("htz_sets_worn_preview");
    }

    /**
     * Two hats at once, locks, share codes, and the skins window. Nothing is sent to Mojang: the test account has no
     * session. The skin shown at the end is a public one, downloaded from Mojang's texture server.
     */
    private static void severalAndSkins(ClientGameTestContext context) {
        List<String> before = context.computeOnClient(mc -> OwnCosmetics.entries());
        context.runOnClient(mc -> {
            OwnCosmetics.unequipAll();
            OwnCosmetics.equip(CosmeticLibrary.get().definition("angel_halo"));
            OwnCosmetics.add(CosmeticLibrary.get().definition("top_hat"));
        });
        check(context, mc -> OwnCosmetics.isEquipped("angel_halo") && OwnCosmetics.isEquipped("top_hat"), "two hats at once");
        context.runOnClient(mc -> {
            Presets.setLocked("top_hat", true);
            OwnCosmetics.equip(CosmeticLibrary.get().definition("angel_halo"));
        });
        check(context, mc -> OwnCosmetics.isEquipped("top_hat"), "a locked hat stays");
        context.setScreen(() -> new CosmeticsScreen(null));
        context.waitTicks(3);
        click(context, "sets_button");
        click(context, "share:copy");
        context.runOnClient(mc -> OwnCosmetics.unequipAll());
        click(context, "share:paste");
        check(context, mc -> OwnCosmetics.isEquipped("angel_halo") && OwnCosmetics.isEquipped("top_hat"), "a code brings the outfit back");
        context.takeScreenshot("htz_share_code");
        click(context, "sets:close");
        click(context, "skins_button");
        check(context, mc -> mc.screen instanceof SkinsScreen, "the Skins button opens its window");

        int[] pixels = new int[64 * 64];
        for (int i = 0; i < pixels.length; i++) pixels[i] = 0xFF000000 | i * 0x000703;
        java.nio.file.Path file = context.computeOnClient(mc -> mc.gameDirectory.toPath().resolve("test skin.png"));
        try {
            java.nio.file.Files.write(file, new com.heytozzz.htzcosmetics.core.skin.SkinImage(pixels).toPng());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        int saved = context.computeOnClient(mc -> Skins.saved().size());
        context.runOnClient(mc -> mc.screen.onFilesDrop(List.of(file)));
        context.waitFor(mc -> Skins.saved().size() == saved + 1, 200);
        context.waitTicks(3);
        String name = context.computeOnClient(mc -> Skins.saved().get(0).name());
        int[] at = context.computeOnClient(mc -> ((SkinsScreen) mc.screen).regionCenter("skin:" + name));
        clickAt(context, at[0], at[1]);
        context.takeScreenshot("htz_skins");
        check(context, mc -> ((SkinsScreen) mc.screen).regionCenter("skins:use") != null, "a dropped skin is saved and can be used");
        context.runOnClient(mc -> Skins.delete(Skins.saved().get(0)));
        context.waitFor(mc -> Skins.saved().size() == saved, 200);

        // What other players see: the new skin instead of the one of the profile.
        context.setScreen(() -> null);
        context.runOnClient(mc -> {
            SkinOverrides.set(ClientState.self(), new com.heytozzz.htzcosmetics.core.skin.SkinChange(
                "292009a4925b58f02c77dadc3ecef07ea4c7472f64e0fdc32ce5522489362680", false, 1));
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });
        context.waitFor(mc -> SkinOverrides.skin(mc.player.getGameProfile()) != null, 600);
        check(context, mc -> SkinOverrides.skin(mc.player.getGameProfile()).equals(mc.player.getSkin()), "the player shows the new skin");
        context.waitTicks(5);
        context.takeScreenshot("htz_new_skin");
        context.runOnClient(mc -> {
            SkinOverrides.forget(ClientState.self());
            Presets.setLocked("top_hat", false);
            OwnCosmetics.wear(new com.heytozzz.htzcosmetics.core.config.Outfit("before", before));
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        });
    }

    /**
     * Hide your own armour: the tick box in the wardrobe empties the armour slots of your render state (elytra stay);
     * other players' choices come from the backend and can be overridden by the "always show armour" option.
     */
    private static void hideArmor(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand("item replace entity @a armor.head with minecraft:diamond_helmet");
        world.getServer().runCommand("item replace entity @a armor.chest with minecraft:iron_chestplate");
        world.getServer().runCommand("item replace entity @a armor.legs with minecraft:golden_leggings");
        world.getServer().runCommand("item replace entity @a armor.feet with minecraft:netherite_boots");
        context.runOnClient(mc -> {
            ClientState.config().hiddenArmor = 0;
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            mc.player.setYRot(0);
            mc.player.setXRot(10);
        });
        context.waitTicks(10);
        context.takeScreenshot("htz_armor_shown");
        context.setScreen(() -> new CosmeticsScreen(null));
        context.waitTicks(3);
        click(context, "armor_button");
        check(context, mc -> ((CosmeticsScreen) mc.screen).isArmorWindowOpen(), "the Armour button opens its window");
        // One piece at a time: helmet and boots only.
        click(context, "armor:head");
        click(context, "armor:feet");
        check(context, mc -> OwnCosmetics.hiddenArmor() == (ArmorPieces.HEAD | ArmorPieces.FEET),
            "each piece can be hidden on its own");
        context.takeScreenshot("htz_armor_window");
        context.setScreen(() -> null);
        context.waitTicks(5);
        context.takeScreenshot("htz_armor_some_hidden");
        context.setScreen(() -> new CosmeticsScreen(null));
        context.waitTicks(3);
        click(context, "armor_button");
        click(context, "armor:all");
        check(context, mc -> OwnCosmetics.hiddenArmor() == ArmorPieces.ALL, "Hide all hides every piece");
        context.takeScreenshot("htz_armor_toggle");
        context.setScreen(() -> null);
        context.waitTicks(5);
        context.takeScreenshot("htz_armor_hidden");
        check(context, mc -> mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem()
            == net.minecraft.world.item.Items.IRON_CHESTPLATE, "hiding is only visual: the armour is still worn");
        world.getServer().runCommand("item replace entity @a armor.chest with minecraft:elytra");
        context.runOnClient(mc -> {
            ClientState.config().showOwn = false;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        });
        context.waitTicks(5);
        context.takeScreenshot("htz_armor_hidden_elytra");
        context.runOnClient(mc -> ClientState.config().showOwn = true);

        // Someone else's choice: hidden only if they hide it and you do not always show armour.
        UUID other = UUID.fromString("00000000-0000-4000-8000-0000000000aa");
        check(context, mc -> ArmorVisibility.hidden(other) == 0, "others show armour by default");
        context.runOnClient(mc -> ArmorVisibility.setRemote(other, ArmorPieces.CHEST));
        check(context, mc -> ArmorVisibility.hidden(other) == ArmorPieces.CHEST, "another player's hidden piece is respected");
        context.runOnClient(mc -> ClientState.config().alwaysShowArmor = true);
        check(context, mc -> ArmorVisibility.hidden(other) == 0 && ArmorVisibility.hidden(ClientState.self()) == ArmorPieces.ALL,
            "'always show armour' affects only other players");
        context.runOnClient(mc -> {
            ClientState.config().alwaysShowArmor = false;
            ArmorVisibility.forget(other);
            OwnCosmetics.setHiddenArmor(0);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        });
        for (String slot : new String[]{"head", "chest", "legs", "feet"}) {
            world.getServer().runCommand("item replace entity @a armor." + slot + " with minecraft:air");
        }
        context.waitTicks(2);
    }

    private static void rightClick(ClientGameTestContext context, String key) {
        int[] p = context.computeOnClient(mc -> mc.screen instanceof EmotePagesScreen pages ? pages.regionCenter(key)
            : ((CosmeticsScreen) mc.screen).regionCenter(key));
        if (p == null) throw new AssertionError("nothing clickable named " + key);
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        context.getInput().setCursorPos(p[0] * scale + scale / 2, p[1] * scale + scale / 2);
        context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(2);
    }

    /** Hides the HUD for cleaner screenshots (not available in every version; then it is skipped). */
    private static void hideGui(net.minecraft.client.Minecraft mc, boolean hide) {
        //? if <26.2 {
        mc.options.hideGui = hide;
        //?}
    }

    /** Finds our wardrobe button on the current screen, clicks it, and checks the wardrobe opened. */
    private static void clickWardrobeButton(ClientGameTestContext context, String where) {
        int[] p = context.computeOnClient(mc -> {
            for (var child : mc.screen.children()) {
                if (child instanceof net.minecraft.client.gui.components.AbstractWidget w
                    && w.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                    && t.getKey().equals(com.heytozzz.htzcosmetics.client.gui.WardrobeButton.MESSAGE_KEY)) {
                    return new int[]{w.getX() + w.getWidth() / 2, w.getY() + w.getHeight() / 2};
                }
            }
            return null;
        });
        if (p == null) throw new AssertionError("no wardrobe button on the " + where + " screen");
        clickAt(context, p[0], p[1]);
        check(context, mc -> mc.screen instanceof CosmeticsScreen, "wardrobe button on the " + where + " screen opens the wardrobe");
        context.takeScreenshot("htz_wardrobe_from_" + where);
    }

    /** Mouse wheel over the preview, then a right-button drag; checks zoom and pan changed, then resets. */
    private static void zoomAndMove(ClientGameTestContext context, String where) {
        int[] center = context.computeOnClient(mc -> ((CosmeticsScreen) mc.screen).previewCenter());
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        // Zooming with the cursor right of / below the middle keeps that point under the cursor,
        // so the view shifts left and up.
        context.getInput().setCursorPos((center[0] + 30) * scale, (center[1] + 30) * scale);
        context.getInput().scroll(2);
        context.waitTicks(2);
        check(context, mc -> {
            float[] pan = ((CosmeticsScreen) mc.screen).previewPan();
            return pan[0] < -5 && pan[1] < -5;
        }, "wheel zooms towards the cursor (" + where + ")");
        click(context, "preview:reset");
        context.getInput().setCursorPos(center[0] * scale, center[1] * scale);
        context.getInput().scroll(4);
        context.waitTicks(2);
        check(context, mc -> ((CosmeticsScreen) mc.screen).previewZoom() > 1.5F, "wheel zooms the preview (" + where + ")");
        context.getInput().holdMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTick();
        context.getInput().moveCursor(30 * scale, 40 * scale); // right and down
        context.waitTick();
        context.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(2);
        check(context, mc -> ((CosmeticsScreen) mc.screen).previewPan()[1] > 10, "right drag moves the preview (" + where + ")");
        context.takeScreenshot("htz_preview_zoom_" + where);
        click(context, "preview:reset");
        check(context, mc -> ((CosmeticsScreen) mc.screen).previewZoom() == 1.0F, "reset restores the view (" + where + ")");
    }

    private static void click(ClientGameTestContext context, String key) {
        int[] p = context.computeOnClient(mc -> mc.screen instanceof EmotePagesScreen pages ? pages.regionCenter(key)
            : ((CosmeticsScreen) mc.screen).regionCenter(key));
        if (p == null) throw new AssertionError("nothing clickable named " + key);
        clickAt(context, p[0], p[1]);
    }

    /** Clicks something in the open window's list, scrolling down to it if needed. */
    private static void clickInList(ClientGameTestContext context, String key) {
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        int[] middle = context.computeOnClient(mc -> new int[]{mc.screen.width / 2, mc.screen.height / 2});
        context.getInput().setCursorPos(middle[0] * scale, middle[1] * scale);
        for (int i = 0; i < 20 && context.computeOnClient(mc -> ((CosmeticsScreen) mc.screen).regionCenter(key)) == null; i++) {
            context.getInput().scroll(-1);
            context.waitTicks(2);
        }
        click(context, key);
    }

    private static void clickAt(ClientGameTestContext context, int guiX, int guiY) {
        double scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
        context.getInput().setCursorPos(guiX * scale + scale / 2, guiY * scale + scale / 2);
        context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
    }

    private static void check(ClientGameTestContext context,
                              java.util.function.Predicate<net.minecraft.client.Minecraft> condition, String what) {
        if (!context.computeOnClient(condition::test)) throw new AssertionError("failed: " + what);
        System.out.println("[htz-gametest] ok: " + what);
    }

    /**
     * Compatibility run (gradlew :1.21.8-fabric:runClientGameTest -PhtzCompat): enables the resource packs found in
     * devmods/resourcepacks (e.g. Fresh Animations) before the world is created.
     */
    /**
     * Compatibility test only (-PhtzCompat with Iris and a shader pack in devmods/shaderpacks): turns shaders on,
     * takes screenshots of the cosmetics and turns them off again. Iris is reached by reflection because it is
     * not a compile dependency; this is test code and never ships in the mod.
     */
    private static void shaderShots(ClientGameTestContext context, TestSingleplayerContext world, boolean hasHalo) {
        String dir = System.getProperty("htzcosmetics.test.shaderpacks");
        if (dir == null || dir.isBlank() || !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) return;
        String pack = context.computeOnClient(mc -> {
            try (var files = java.nio.file.Files.list(java.nio.file.Path.of(dir))) {
                java.nio.file.Path zip = files.filter(f -> f.toString().endsWith(".zip")).sorted().findFirst().orElse(null);
                if (zip == null) return null;
                Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
                java.nio.file.Path target = (java.nio.file.Path) iris.getMethod("getShaderpacksDirectory").invoke(null);
                java.nio.file.Files.createDirectories(target);
                java.nio.file.Files.copy(zip, target.resolve(zip.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                setShaders(zip.getFileName().toString(), true);
                return zip.getFileName().toString();
            } catch (Exception e) {
                throw new AssertionError("could not enable shaders", e);
            }
        });
        if (pack == null) return;
        context.waitTicks(40);
        System.out.println("[htz-gametest] shaders on: " + pack);
        context.runOnClient(mc -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            mc.player.setXRot(0);
        });
        context.waitTicks(20);
        context.takeScreenshot("htz_shaders_front");
        if (hasHalo) {
            context.runOnClient(mc -> {
                OwnCosmetics.equip(CosmeticLibrary.get().definition("angel_halo"));
                mc.player.setXRot(15);
            });
            context.waitTicks(10);
            context.takeScreenshot("htz_shaders_halo");
            context.runOnClient(mc -> OwnCosmetics.equip(CosmeticLibrary.get().definition("top_hat")));
        }
        auraShots(context, world, "shaders");
        context.runOnClient(mc -> {
            try {
                setShaders(pack, false);
            } catch (Exception e) {
                throw new AssertionError("could not disable shaders", e);
            }
        });
        context.waitTicks(20);
    }

    /**
     * Compatibility test only: a red aura with a hat and wings, at noon and with a low sun, from behind and from the
     * front. Shader packs also draw players into their shadow map: no glow may end up away from the player.
     */
    private static void auraShots(ClientGameTestContext context, TestSingleplayerContext world, String name) {
        String dir = System.getProperty("htzcosmetics.test.shaderpacks");
        if (dir == null || dir.isBlank()) return;
        List<String> ids = List.of("glow_aura", "wizard_hat", "demon_wings");
        if (!context.computeOnClient(mc -> ids.stream().allMatch(id -> CosmeticLibrary.get().definition(id) != null))) return;
        context.runOnClient(mc -> {
            OwnCosmetics.unequipAll();
            for (String id : ids) OwnCosmetics.equip(CosmeticLibrary.get().definition(id));
            OwnCosmetics.setColor("glow_aura", 0xFF2020);
            mc.player.setYRot(30);
            mc.player.setXRot(5);
        });
        for (String time : List.of("noon", "12300")) {
            world.getServer().runCommand("time set " + time);
            for (CameraType camera : List.of(CameraType.THIRD_PERSON_BACK, CameraType.THIRD_PERSON_FRONT)) {
                context.runOnClient(mc -> mc.options.setCameraType(camera));
                context.waitTicks(20);
                context.takeScreenshot("htz_aura_" + name + "_" + time + (camera == CameraType.THIRD_PERSON_BACK ? "_back" : "_front"));
            }
        }
        world.getServer().runCommand("time set noon");
        context.runOnClient(mc -> {
            OwnCosmetics.setColor("glow_aura", null);
            OwnCosmetics.unequipAll();
            for (CosmeticDefinition def : CosmeticLibrary.get().available()) OwnCosmetics.equip(def);
            OwnCosmetics.equip(CosmeticLibrary.get().definition("top_hat"));
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            mc.player.setYRot(0);
            mc.player.setXRot(0);
        });
        context.waitTicks(20);
    }

    private static void setShaders(String pack, boolean enabled) throws Exception {
        Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
        Object config = iris.getMethod("getIrisConfig").invoke(null);
        config.getClass().getMethod("setShaderPackName", String.class).invoke(config, pack);
        config.getClass().getMethod("setShadersEnabled", boolean.class).invoke(config, enabled);
        config.getClass().getMethod("save").invoke(config);
        iris.getMethod("reload").invoke(null);
    }

    private static void enableCompatPacks(ClientGameTestContext context) {
        String dir = System.getProperty("htzcosmetics.test.packs");
        if (dir == null || dir.isBlank()) return;
        context.runOnClient(mc -> {
            List<String> ids = new java.util.ArrayList<>();
            try (var files = java.nio.file.Files.list(java.nio.file.Path.of(dir))) {
                for (java.nio.file.Path zip : files.filter(f -> f.toString().endsWith(".zip")).sorted().toList()) {
                    java.nio.file.Files.copy(zip, mc.getResourcePackDirectory().resolve(zip.getFileName()),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    ids.add("file/" + zip.getFileName());
                }
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            var repo = mc.getResourcePackRepository();
            repo.reload();
            List<String> selected = new java.util.ArrayList<>(repo.getSelectedIds());
            // Base pack first, then the extension (later = higher priority).
            ids.sort(java.util.Comparator.comparing((String id) -> id.contains("+")));
            selected.addAll(ids);
            repo.setSelected(selected);
            System.out.println("[htz-gametest] enabling packs " + ids);
            mc.options.updateResourcePacks(repo);
        });
        context.waitTicks(5);
        context.waitFor(mc -> mc.getOverlay() == null, 2400);
    }
}
