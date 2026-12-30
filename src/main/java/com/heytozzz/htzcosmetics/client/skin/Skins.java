package com.heytozzz.htzcosmetics.client.skin;

import com.heytozzz.htzcosmetics.HtzCosmetics;
import com.heytozzz.htzcosmetics.client.ClientState;
import com.heytozzz.htzcosmetics.client.OwnCosmetics;
import com.heytozzz.htzcosmetics.client.gui.GuiCompat;
import com.heytozzz.htzcosmetics.client.render.PixelTexture;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.net.MojangSkins;
import com.heytozzz.htzcosmetics.core.net.SecureHttp;
import com.heytozzz.htzcosmetics.core.skin.SkinChange;
import com.heytozzz.htzcosmetics.core.skin.SkinImage;
import com.heytozzz.htzcosmetics.core.skin.SkinLibrary;
import com.heytozzz.htzcosmetics.core.skin.SkinTextures;
import com.mojang.blaze3d.platform.NativeImage;
//? if fabric
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Your own skin: the saved ones, and putting one on your Minecraft account. Methods are for the client thread; files and
 * network run on a thread of their own, so that a skin does not wait for cosmetics being downloaded.
 */
public final class Skins {
    /** The site where a skin can be drawn and edited; it opens in the browser. */
    private static final String EDITOR = "https://heytozzz.github.io/HtzSkins/";

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "HtzCosmetics-skins");
        t.setDaemon(true);
        return t;
    });

    /** A saved skin, ready to be drawn. */
    public record Saved(SkinLibrary.Entry entry, SkinImage image, ResourceLocation texture) {
        public String name() {
            return entry.name();
        }

        public boolean slim() {
            return entry.slim() != null ? entry.slim() : image.looksSlim();
        }
    }

    private static SkinLibrary library;
    private static MojangSkins mojang;
    private static List<Saved> saved = List.of();
    private static boolean busy;
    private static int nextTexture;
    // The pixels of your own skin, and the skin they belong to.
    private static String pixelsOf;
    private static SkinImage pixels;
    private static boolean loadingPixels;
    private static long retryPixelsAt;

    private Skins() {
    }

    public static void init(Path folder, String userAgent) {
        library = new SkinLibrary(folder.resolve("skins"));
        mojang = new MojangSkins(userAgent);
    }

    public static List<Saved> saved() {
        return saved;
    }

    /** A skin is being put on or downloaded. */
    public static boolean isBusy() {
        return busy;
    }

    /** The name of your skin's texture, or null (a default skin). */
    public static String ownHash() {
        SkinChange change = SkinOverrides.get(ClientState.self());
        return change != null ? change.hash() : SkinOverrides.textures(GuiCompat.profile(Minecraft.getInstance())).skin();
    }

    // ------------------------------------------------------------------ saved skins

    /** Reads the folder again (skins may have been added or changed outside the game). */
    public static void refresh() {
        run(() -> { });
    }

    private interface Job {
        void run() throws IOException, ValidationException;
    }

    /** Runs a change to the folder and shows what it holds afterwards. */
    private static void run(Job job) {
        if (library == null) return;
        Map<String, Saved> known = new HashMap<>();
        for (Saved s : saved) known.put(s.name(), s);
        WORK.execute(() -> {
            try {
                job.run();
            } catch (IOException | ValidationException | RuntimeException e) { // also names the system cannot write
                HtzCosmetics.LOGGER.warn("Saved skins: {}", e.toString());
            }
            List<Saved> next = new ArrayList<>();
            try {
                for (SkinLibrary.Entry entry : library.list()) {
                    Saved old = known.get(entry.name());
                    SkinImage image = old != null && old.entry().modified() == entry.modified() ? old.image()
                        : decode(library.read(entry.name()));
                    if (image != null) next.add(new Saved(entry, image, null));
                }
            } catch (IOException | RuntimeException e) {
                HtzCosmetics.LOGGER.warn("Saved skins: {}", e.toString());
            }
            Minecraft.getInstance().execute(() -> show(next));
        });
    }

    /** Client thread: gives every skin its texture, and frees those no longer listed. */
    private static void show(List<Saved> next) {
        Map<SkinImage, ResourceLocation> textures = new HashMap<>();
        for (Saved s : saved) textures.put(s.image(), s.texture());
        Set<ResourceLocation> unused = new HashSet<>(textures.values());
        List<Saved> out = new ArrayList<>();
        for (Saved s : next) {
            ResourceLocation texture = textures.computeIfAbsent(s.image(), Skins::upload);
            unused.remove(texture);
            out.add(new Saved(s.entry(), s.image(), texture));
        }
        saved = List.copyOf(out);
        for (ResourceLocation texture : unused) PixelTexture.release(texture);
    }

    private static ResourceLocation upload(SkinImage image) {
        NativeImage copy = new NativeImage(SkinImage.SIZE, SkinImage.SIZE, false);
        for (int y = 0; y < SkinImage.SIZE; y++) {
            for (int x = 0; x < SkinImage.SIZE; x++) PixelTexture.setPixel(copy, x, y, image.pixel(x, y));
        }
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(HtzCosmetics.MOD_ID, "saved_skin/" + nextTexture++);
        new PixelTexture(id.toString(), copy).register(id);
        return id;
    }

    /** @return null if this is not the PNG of a skin */
    private static SkinImage decode(byte[] png) {
        if (!SkinImage.looksLikeSkin(png)) return null;
        try (NativeImage image = NativeImage.read(png)) {
            int[] argb = new int[SkinImage.SIZE * image.getHeight()];
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < SkinImage.SIZE; x++) argb[y * SkinImage.SIZE + x] = PixelTexture.getPixel(image, x, y);
            }
            return SkinImage.of(argb, image.getHeight());
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Adds PNG files dropped on the game. */
    public static void add(List<Path> files, Consumer<Component> tell) {
        run(() -> {
            int added = 0;
            boolean full = false;
            for (Path file : files) {
                byte[] png;
                try (InputStream in = Files.newInputStream(file)) {
                    png = in.readNBytes(SkinImage.MAX_FILE_BYTES + 1);
                } catch (IOException e) {
                    continue; // a folder, or a file that cannot be read
                }
                SkinImage image = decode(png);
                if (image == null) continue;
                String name = file.getFileName().toString().replaceFirst("(?i)\\.png$", "");
                if (library.add(name, image.toPng(), null, null) == null) full = true;
                else added++;
            }
            say(tell, full ? text("full", SkinLibrary.MAX_SKINS) : added == 0 ? text("not_skin") : text("added", added));
        });
    }

    /** Saves the skin your account wears now. */
    public static void saveOwn(Consumer<Component> tell) {
        String hash = ownHash();
        boolean slim = GuiCompat.accountSkin(Minecraft.getInstance()).get().slim();
        ownPixels(image -> {
            if (image == null) {
                tell.accept(text("no_connection"));
                return;
            }
            run(() -> {
                boolean ok = library.add(Component.translatable("htzcosmetics.skins.default_name").getString(), image.toPng(), slim, hash) != null;
                say(tell, ok ? text("saved") : text("full", SkinLibrary.MAX_SKINS));
            });
        });
    }

    /** @param renamed gets the name it has now */
    public static void rename(Saved skin, String name, Consumer<String> renamed) {
        run(() -> {
            String to = library.rename(skin.name(), name);
            if (to != null) Minecraft.getInstance().execute(() -> renamed.accept(to));
        });
    }

    public static void delete(Saved skin) {
        run(() -> library.delete(skin.name()));
    }

    public static void setSlim(Saved skin, boolean slim) {
        run(() -> library.remember(skin.name(), slim, skin.entry().hash()));
    }

    // ------------------------------------------------------------------ your account

    /** Puts a saved skin on your Minecraft account and shows it to everyone with the mod. */
    public static void wear(Saved skin, Consumer<Component> tell) {
        if (busy || mojang == null) return;
        busy = true;
        String token = Minecraft.getInstance().getUser().getAccessToken();
        boolean slim = skin.slim();
        run(() -> {
            try {
                String hash = mojang.upload(token, skin.image(), slim);
                library.remember(skin.name(), slim, hash);
                HtzCosmetics.LOGGER.info("Skin changed");
                Minecraft.getInstance().execute(() -> {
                    busy = false;
                    SkinOverrides.set(ClientState.self(), new SkinChange(hash, slim, System.currentTimeMillis()));
                    tell.accept(text("worn", skin.name()));
                    ClientState.NETWORK.execute(() -> {
                        if (!OwnCosmetics.sendSkin(hash, slim)) say(tell, text("worn_rejoin", skin.name()));
                    });
                });
            } catch (IOException | ValidationException | RuntimeException e) {
                HtzCosmetics.LOGGER.warn("Could not change the skin: {}", e.toString());
                int status = e instanceof SecureHttp.HttpStatusException h ? h.status() : 0;
                Minecraft.getInstance().execute(() -> {
                    busy = false;
                    tell.accept(text(switch (status) {
                        case 401, 403 -> "session";
                        case 429 -> "wait";
                        case 400 -> "rejected";
                        default -> "no_connection";
                    }));
                });
            }
        });
    }

    /** The pixels of the skin you wear, or null while they load. */
    public static SkinImage ownPixels() {
        String hash = ownHash();
        String now = hash != null ? hash : GuiCompat.accountSkin(Minecraft.getInstance()).get().texture().toString();
        if (now.equals(pixelsOf)) return pixels;
        if (!loadingPixels && System.currentTimeMillis() >= retryPixelsAt) {
            loadingPixels = true;
            ownPixels(image -> {
                loadingPixels = false;
                if (image == null) {
                    retryPixelsAt = System.currentTimeMillis() + 2_000;
                    return;
                }
                pixelsOf = now;
                pixels = image;
            });
        }
        return null;
    }

    /** Gets them; {@code then} runs on the client thread, with null if that was not possible. */
    private static void ownPixels(Consumer<SkinImage> then) {
        Minecraft mc = Minecraft.getInstance();
        String hash = ownHash();
        ResourceLocation builtIn = GuiCompat.accountSkin(mc).get().texture();
        for (Saved s : saved) {
            if (hash != null && hash.equals(s.entry().hash())) {
                then.accept(s.image());
                return;
            }
        }
        WORK.execute(() -> {
            SkinImage image = null;
            try {
                byte[] png;
                if (hash != null) {
                    png = downloadedByGame(hash);
                    if (png == null || !SkinImage.looksLikeSkin(png)) png = mojang.download(hash);
                } else {
                    try (InputStream in = mc.getResourceManager().open(builtIn)) {
                        png = in.readNBytes(SkinImage.MAX_FILE_BYTES + 1);
                    }
                }
                image = decode(png);
            } catch (IOException e) {
                HtzCosmetics.LOGGER.debug("Could not get the own skin: {}", e.toString());
            }
            SkinImage result = image;
            mc.execute(() -> then.accept(result));
        });
    }

    /** The skin's file as Minecraft keeps it once it has shown it, or null; so there is no need to download it again. */
    private static byte[] downloadedByGame(String hash) {
        try {
            Path file = SkinTextures.gameFile(assets().resolve("skins"), hash);
            if (!Files.isRegularFile(file)) return null;
            try (InputStream in = Files.newInputStream(file)) {
                return in.readNBytes(SkinImage.MAX_FILE_BYTES + 1);
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The folder given to the game with --assetsDir, or the one it uses without it. */
    private static Path assets() {
        //? if !fabric {
        /*Path skins = com.heytozzz.htzcosmetics.client.legacy.SkinFolder.path;
        if (skins != null && skins.getParent() != null) return skins.getParent();
        *///?} else {
        String[] args = FabricLoader.getInstance().getLaunchArguments(true);
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--assetsDir") && i + 1 < args.length) return Path.of(args[i + 1]);
            if (args[i].startsWith("--assetsDir=")) return Path.of(args[i].substring("--assetsDir=".length()));
        }
        //?}
        return Minecraft.getInstance().gameDirectory.toPath().resolve("assets");
    }

    // ------------------------------------------------------------------ outside the game

    /** Opens the skin editor in the browser with {@code hash} (null = empty). */
    public static void openEditor(String hash) {
        GuiCompat.openUri(EDITOR + (hash != null && SkinTextures.HASH.matcher(hash).matches() ? "?skin=" + hash : "") + "#editor");
    }

    public static void openFolder() {
        if (library == null) return;
        WORK.execute(() -> {
            try {
                Files.createDirectories(library.folder());
                Minecraft.getInstance().execute(() -> GuiCompat.openPath(library.folder()));
            } catch (IOException e) {
                HtzCosmetics.LOGGER.warn("Saved skins: {}", e.toString());
            }
        });
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("htzcosmetics.skins.notice." + key, args);
    }

    private static void say(Consumer<Component> tell, Component text) {
        Minecraft.getInstance().execute(() -> tell.accept(text));
    }
}
