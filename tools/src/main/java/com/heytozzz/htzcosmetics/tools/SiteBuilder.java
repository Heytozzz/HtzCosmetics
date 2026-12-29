package com.heytozzz.htzcosmetics.tools;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.crypto.Hashes;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;
import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.manifest.TextureAnimation;
import com.heytozzz.htzcosmetics.core.manifest.Aura;
import com.heytozzz.htzcosmetics.core.manifest.Glow;
import com.heytozzz.htzcosmetics.core.manifest.Tint;
import com.heytozzz.htzcosmetics.core.manifest.Category;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticDefinition;
import com.heytozzz.htzcosmetics.core.manifest.CosmeticSet;
import com.heytozzz.htzcosmetics.core.manifest.Manifest;
import com.heytozzz.htzcosmetics.core.manifest.ManifestParser;
import com.heytozzz.htzcosmetics.core.manifest.Rarity;
import com.heytozzz.htzcosmetics.core.model.CosmeticModel;
import com.heytozzz.htzcosmetics.core.model.ModelParser;
import com.heytozzz.htzcosmetics.core.model.TintMask;
import com.heytozzz.htzcosmetics.core.png.DecodedImage;
import com.heytozzz.htzcosmetics.core.png.SafePngDecoder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Turns the owner's {@code cosmetics/} folder into a signed, static {@code site/} folder ready for GitHub Pages:
 * <pre>
 * cosmetics/top_hat/cosmetic.json   names, category, rarity, (anchor), (glow), (aura), (tint), (hideElytra), (hideCape)
 * cosmetics/top_hat/model.bbmodel   Blockbench model (or model.json already in htzmodel format)
 * cosmetics/top_hat/texture.png     optional if the texture is embedded in the .bbmodel
 * cosmetics/top_hat/tint_mask.png   optional: pixels that take the player's colour (any visible pixel = yes)
 * cosmetics/top_hat/texture.png.mcmeta  optional: animated texture (frames stacked top to bottom), as in Minecraft
 * cosmetics/sets.json               optional: sets of cosmetics to add to those the mod brings, or to change them
 *   →
 * site/manifest.json, site/manifest.json.sig, site/a/&lt;sha256&gt;
 * </pre>
 * Every output is re-checked with the mod's own validators before anything is written.
 */
public final class SiteBuilder {
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,32}");
    /** Optional mask of the texture pixels that take the player's colour (made with HtzCosmetics Studio). */
    public static final String TINT_MASK = "tint_mask.png";
    /** Optional file with sets of cosmetics to add to those the mod brings, or to change them (see CosmeticSet). */
    public static final String SETS = "sets.json";

    public record Options(Path cosmeticsDir, Path siteDir, SigningKey key, List<String> trustedKeys,
                          long nowEpochSeconds, int validDays) {
    }

    public record Summary(long manifestVersion, long expiresAt, int cosmetics, List<String> warnings) {
    }

    private record Asset(String sha256, byte[] bytes) {
    }

    private SiteBuilder() {
    }

    public static Summary build(Options o) throws IOException {
        if (!o.trustedKeys().contains(o.key().publicBase64())) {
            throw new ToolException("The signing key is not in TrustedKeys.java, so the mod would reject this manifest.\n"
                + "Run 'gradlew htzKeygen' (it syncs TrustedKeys.java) and rebuild the mod.");
        }
        if (!Files.isDirectory(o.cosmeticsDir())) {
            throw new ToolException("Folder not found: " + o.cosmeticsDir().toAbsolutePath());
        }
        if (o.validDays() < 1 || o.validDays() > 3650) throw new ToolException("--days must be between 1 and 3650");

        List<String> warnings = new ArrayList<>();
        List<Object> entries = new ArrayList<>();
        Map<String, Asset> assets = new LinkedHashMap<>();

        List<Path> folders;
        try (Stream<Path> s = Files.list(o.cosmeticsDir())) {
            folders = s.filter(Files::isDirectory).sorted().toList();
        }
        for (Path folder : folders) {
            String id = folder.getFileName().toString();
            if (id.startsWith(".") || id.startsWith("_")) continue; // _drafts etc. are ignored
            entries.add(buildCosmetic(id, folder, assets, warnings));
        }
        if (entries.isEmpty()) warnings.add("no cosmetics found in " + o.cosmeticsDir());
        if (entries.size() > Limits.MAX_COSMETICS) throw new ToolException("Too many cosmetics (max " + Limits.MAX_COSMETICS + ")");

        long previous = previousVersion(o.siteDir().resolve("manifest.json"));
        long version = Math.max(previous + 1, o.nowEpochSeconds());
        long expiresAt = o.nowEpochSeconds() + o.validDays() * 86_400L;

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("format", ManifestParser.SUPPORTED_MANIFEST_FORMAT);
        manifest.put("manifestVersion", version);
        manifest.put("expiresAt", expiresAt);
        manifest.put("cosmetics", entries);
        List<Object> sets = readSets(o.cosmeticsDir().resolve(SETS), entries, warnings);
        if (!sets.isEmpty()) manifest.put("sets", sets);
        byte[] manifestBytes = JsonWriter.toBytes(manifest);
        if (manifestBytes.length > Limits.MAX_MANIFEST_BYTES) throw new ToolException("manifest.json is too large");

        Manifest parsed;
        try {
            parsed = ManifestParser.parseUnverified(manifestBytes);
        } catch (ValidationException e) {
            throw new ToolException("Generated manifest rejected by the mod rules (bug): " + e.getMessage());
        }
        if (parsed.skippedEntries() != 0) throw new ToolException("Generated manifest has rejected entries (bug)");

        byte[] signature = o.key().sign(manifestBytes);
        byte[] sigFile = (Base64.getEncoder().encodeToString(signature) + "\n").getBytes(StandardCharsets.US_ASCII);

        // Write assets first, the signed manifest last, so a half-finished run never points to missing files.
        Path assetDir = o.siteDir().resolve("a");
        Files.createDirectories(assetDir);
        for (Asset a : assets.values()) {
            Path file = assetDir.resolve(a.sha256());
            if (!Files.exists(file)) writeAtomically(file, a.bytes());
        }
        Path noJekyll = o.siteDir().resolve(".nojekyll");
        if (!Files.exists(noJekyll)) Files.write(noJekyll, new byte[0]);
        writeAtomically(o.siteDir().resolve("manifest.json"), manifestBytes);
        writeAtomically(o.siteDir().resolve("manifest.json.sig"), sigFile);

        // Remove asset files no longer referenced (only files named like a hash; nothing else is touched).
        try (Stream<Path> s = Files.list(assetDir)) {
            for (Path f : s.toList()) {
                String name = f.getFileName().toString();
                if (Hashes.isSha256Hex(name) && !assets.containsKey(name)) Files.delete(f);
            }
        }

        return new Summary(version, expiresAt, entries.size(), warnings);
    }

    /** The optional {@code cosmetics/sets.json}, checked with the mod's own rules. */
    private static List<Object> readSets(Path file, List<Object> cosmetics, List<String> warnings) throws IOException {
        if (!Files.exists(file)) return List.of();
        List<Object> sets;
        try {
            sets = Json.asArray(StrictJsonParser.parse(Files.readAllBytes(file), 64 * 1024), SETS);
            if (sets.size() > CosmeticSet.MAX_SETS) throw new ValidationException("too many sets (max " + CosmeticSet.MAX_SETS + ")");
            List<Object> ids = new ArrayList<>();
            for (Object c : cosmetics) ids.add(((Map<?, ?>) c).get("id"));
            for (Object entry : sets) {
                CosmeticSet set = CosmeticSet.parseOne(entry);
                for (String piece : set.pieces()) {
                    if (!ids.contains(piece)) warnings.add(SETS + ": set \"" + set.id() + "\" names \"" + piece + "\", which is not in cosmetics/");
                }
            }
        } catch (ValidationException e) {
            throw new ToolException("cosmetics/" + SETS + ": " + e.getMessage());
        }
        return sets;
    }

    /**
     * Checks ONE cosmetic folder with exactly the same rules as {@link #build}, without a signing key and without
     * writing anything. Used by HtzCosmetics Studio to report problems per cosmetic.
     *
     * @return non-fatal warnings
     * @throws ToolException with the same message {@link #build} would stop with
     */
    public static List<String> checkCosmetic(String id, Path folder) throws IOException {
        List<String> warnings = new ArrayList<>();
        buildCosmetic(id, folder, new LinkedHashMap<>(), warnings);
        return warnings;
    }

    private static Map<String, Object> buildCosmetic(String id, Path folder, Map<String, Asset> assets,
                                                     List<String> warnings) throws IOException {
        String label = "cosmetics/" + id;
        if (!ID.matcher(id).matches()) {
            throw new ToolException(label + ": folder name must be 1-32 characters of a-z, 0-9 or _ (it is the cosmetic id)");
        }
        Path infoFile = folder.resolve("cosmetic.json");
        if (!Files.isRegularFile(infoFile)) throw new ToolException(label + ": missing cosmetic.json");

        Map<String, Object> info;
        Category category;
        Rarity rarity;
        Anchor anchor;
        Map<String, Object> names;
        Glow glow = null;
        Aura aura = null;
        Tint tint = null;
        boolean hideElytra;
        boolean hideCape;
        try {
            info = Json.asObject(StrictJsonParser.parse(Files.readAllBytes(infoFile), 64 * 1024), "cosmetic.json");
            category = parseEnum(Category.values(), Json.string(info, "category", 32), label, "category");
            rarity = parseEnum(Rarity.values(), Json.string(info, "rarity", 32), label, "rarity");
            anchor = Json.boolOr(info, "fixed", false) ? Anchor.ROOT
                : Json.has(info, "anchor") ? parseEnum(Anchor.values(), Json.string(info, "anchor", 32), label, "anchor")
                : category.defaultAnchor();
            names = Json.object(info, "name");
            if (Json.has(info, "glow")) {
                glow = Glow.parse(Json.object(info, "glow")); // same rules as the mod, with its exact message
            }
            if (Json.has(info, "aura")) {
                if (!category.isAura()) throw new ValidationException("\"aura\" is only for the AURA category");
                aura = Aura.parse(Json.object(info, "aura"));
            }
            if (Json.has(info, "tint")) tint = Tint.parse(Json.object(info, "tint"));
            hideElytra = Json.boolOr(info, "hideElytra", false);
            hideCape = Json.boolOr(info, "hideCape", CosmeticDefinition.defaultHideCape(category, hideElytra));
            if (category.isAura() && glow == null) {
                throw new ValidationException("AURA cosmetics need a \"glow\" block (its colours colour the aura)");
            }
        } catch (ValidationException e) {
            throw new ToolException(label + "/cosmetic.json: " + e.getMessage());
        }
        if (!category.allows(anchor)) {
            throw new ToolException(label + ": anchor " + anchor + " is not allowed for category " + category);
        }
        if (!names.containsKey("en_us")) throw new ToolException(label + ": \"name\" needs at least an \"en_us\" entry");

        // --- Model ---
        Path bbmodel = folder.resolve("model.bbmodel");
        Path htzmodel = folder.resolve("model.json");
        if (Files.exists(bbmodel) && Files.exists(htzmodel)) {
            throw new ToolException(label + ": needs only one of model.bbmodel or model.json");
        }
        boolean withModel = Files.exists(bbmodel) || Files.exists(htzmodel);
        if (!withModel && !category.isAura()) {
            throw new ToolException(label + ": needs model.bbmodel (or model.json)");
        }
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", id);
        entry.put("name", names);
        entry.put("category", category.name());
        entry.put("rarity", rarity.name());
        entry.put("anchor", anchor.name());
        boolean newFormat = !category.inFormat1() || glow != null || aura != null || tint != null;
        int modelFormat = 1;
        if (withModel) modelFormat = addModel(label, folder, category, anchor, tint != null, entry, assets, warnings);
        else if (Files.exists(folder.resolve(TINT_MASK))) warnings.add(label + ": " + TINT_MASK + " ignored (no model)");
        // Older mod builds skip entries newer than they understand instead of misreading them.
        boolean format5 = "ROOT".equals(entry.get("anchor")) || entry.containsKey("textureAnimation");
        entry.put("minFormat", format5 ? ManifestParser.ANIMATED_TEXTURE_FORMAT
            : category.isEmote() ? ManifestParser.EMOTE_FORMAT
            : modelFormat >= 3 ? 3 : newFormat || modelFormat >= 2 ? 2 : 1);
        if (glow != null) entry.put("glow", glowJson(glow));
        if (tint != null) entry.put("tint", tintJson(tint));
        if (hideElytra) entry.put("hideElytra", true);
        if (hideCape != CosmeticDefinition.defaultHideCape(category, hideElytra)) entry.put("hideCape", hideCape);
        if (category.isAura()) {
            Aura a = aura != null ? aura : Aura.DEFAULT;
            Map<String, Object> auraJson = new LinkedHashMap<>();
            auraJson.put("outline", a.outline());
            auraJson.put("outlineStrength", a.outlineStrength());
            auraJson.put("fill", a.fill());
            entry.put("aura", auraJson);
        }
        // Keep a stable key order: id, name, category, rarity, anchor, minFormat, model, texture, glow, aura.
        Map<String, Object> ordered = new LinkedHashMap<>();
        for (String k : List.of("id", "name", "category", "rarity", "anchor", "minFormat", "model", "texture", "textureAnimation", "glow", "aura", "tint", "hideElytra", "hideCape")) {
            if (entry.containsKey(k)) ordered.put(k, entry.get(k));
        }
        entry = ordered;

        // Check this single entry with the mod's own rules for a precise error message.
        Map<String, Object> single = new LinkedHashMap<>();
        single.put("format", 1);
        single.put("manifestVersion", 1);
        single.put("expiresAt", 32_000_000_000L);
        single.put("cosmetics", List.of(entry));
        try {
            if (ManifestParser.parseUnverified(JsonWriter.toBytes(single)).skippedEntries() != 0) {
                throw new ToolException(label + ": rejected by the mod rules. Check the names: language codes like "
                    + "en_us / es_es, max " + Limits.MAX_NAME_LENGTH + " characters, no § or invisible characters.");
            }
        } catch (ValidationException e) {
            throw new ToolException(label + ": " + e.getMessage());
        }
        return entry;
    }

    /**
     * Converts and checks the model and texture and adds them to {@code entry}.
     *
     * @return the model format (2: groups following several body parts, 3: per-face UV)
     */
    private static int addModel(String label, Path folder, Category category, Anchor anchor, boolean tinted,
                                    Map<String, Object> entry, Map<String, Asset> assets, List<String> warnings)
        throws IOException {
        Path bbmodel = folder.resolve("model.bbmodel");
        Path htzmodel = folder.resolve("model.json");
        byte[] modelBytes;
        byte[] embeddedTexture = null;
        Map<String, Object> textureSettings = null;
        if (Files.exists(bbmodel)) {
            BbmodelConverter.Result r = BbmodelConverter.convert(Files.readAllBytes(bbmodel), category, anchor, label);
            modelBytes = r.modelJson();
            embeddedTexture = r.embeddedTexture();
            textureSettings = r.textureSettings();
            if (r.anchor() != null && r.anchor() != anchor) entry.put("anchor", r.anchor().name()); // fixed in Blockbench
            for (String w : r.warnings()) warnings.add(label + ": " + w);
        } else {
            modelBytes = Files.readAllBytes(htzmodel);
        }
        CosmeticModel model;
        try {
            model = ModelParser.parse(modelBytes);
            ModelParser.checkAnchors(model, category);
        } catch (ValidationException e) {
            throw new ToolException(label + ": model rejected by the mod rules: " + e.getMessage()
                + "\n  (limits: " + Limits.MAX_BONES + " groups, " + Limits.MAX_CUBES + " cubes, cubes within "
                + (int) Limits.MAX_COORDINATE + " pixels of their group pivot)");
        }

        if (category.isEmote() && model.animations().stream().noneMatch(
            c -> c.trigger() == com.heytozzz.htzcosmetics.core.model.AnimationClip.Trigger.EMOTE)) {
            throw new ToolException(label + ": an emote needs an animation (Animate tab in Blockbench)");
        }

        // --- Texture ---
        Path textureFile = folder.resolve("texture.png");
        byte[] rawTexture = Files.exists(textureFile) ? Files.readAllBytes(textureFile) : embeddedTexture;
        if (rawTexture == null && model.cubeCount() == 0) {
            rawTexture = blankPng(model.textureWidth(), model.textureHeight()); // nothing is drawn with it
        }
        if (rawTexture == null) throw new ToolException(label + ": no texture.png and no texture embedded in the model");
        byte[] texture = PngNormalizer.normalize(rawTexture, label + " texture", true);
        DecodedImage image;
        try {
            image = SafePngDecoder.decode(texture, Limits.MAX_TEXTURE_DIMENSION, Limits.MAX_TEXTURE_SHEET_HEIGHT,
                Limits.MAX_ANIMATED_TEXTURE_BYTES);
        } catch (ValidationException e) {
            throw new ToolException(label + ": texture rejected: " + e.getMessage());
        }
        if (image.width() % model.textureWidth() != 0) {
            throw new ToolException(label + ": texture is " + image.width() + "x" + image.height()
                + " but the model expects " + model.textureWidth() + "x" + model.textureHeight() + " (or an exact multiple)");
        }
        int frameHeight = image.width() / model.textureWidth() * model.textureHeight();
        TextureAnimation animation = null;
        if (image.height() != frameHeight) {
            if (image.height() % frameHeight != 0) {
                throw new ToolException(label + ": texture is " + image.width() + "x" + image.height()
                    + " but the model expects " + model.textureWidth() + "x" + model.textureHeight()
                    + " (or an exact multiple), or for an animated texture frames of " + image.width() + "x"
                    + frameHeight + " stacked top to bottom");
            }
            animation = TextureFrames.animation(label, folder, Files.exists(textureFile), textureSettings,
                image.width(), image.height(), frameHeight, warnings);
        } else if (texture.length > Limits.MAX_TEXTURE_BYTES) {
            throw new ToolException(label + ": texture is still " + texture.length / 1024
                + " KB after compression (max " + Limits.MAX_TEXTURE_BYTES / 1024 + " KB)");
        }

        Path maskFile = folder.resolve(TINT_MASK);
        if (Files.exists(maskFile)) {
            if (!tinted) {
                warnings.add(label + ": " + TINT_MASK + " ignored: cosmetic.json has no \"tint\" block");
            } else {
                modelBytes = withTintMask(label, modelBytes, readTintMask(label, maskFile, image, frameHeight));
            }
        }

        entry.put("model", assetRef(modelBytes, assets));
        entry.put("texture", assetRef(texture, assets));
        if (animation != null) entry.put("textureAnimation", TextureFrames.json(animation));
        return model.format();
    }

    /** A fully transparent PNG, for emotes without props. */
    private static byte[] blankPng(int width, int height) throws IOException {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(width, height,
            java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    static TintMask readTintMask(String label, Path file, DecodedImage texture) throws IOException {
        return readTintMask(label, file, texture, texture.height());
    }

    /**
     * Reads {@code tint_mask.png}: same size as the texture (or, for an animated one, as one frame: used for every
     * frame); every visible pixel marks a pixel that takes the colour.
     */
    static TintMask readTintMask(String label, Path file, DecodedImage texture, int frameHeight) throws IOException {
        DecodedImage mask;
        try {
            mask = SafePngDecoder.decode(PngNormalizer.normalize(Files.readAllBytes(file), label + " " + TINT_MASK));
        } catch (ValidationException e) {
            throw new ToolException(label + ": " + TINT_MASK + " rejected: " + e.getMessage());
        }
        if (mask.width() != texture.width() || (mask.height() != texture.height() && mask.height() != frameHeight)) {
            throw new ToolException(label + ": " + TINT_MASK + " is " + mask.width() + "x" + mask.height()
                + " but the texture is " + texture.width() + "x" + texture.height()
                + ". Paint the mask again in HtzCosmetics Studio.");
        }
        boolean[] marked = new boolean[mask.width() * mask.height()];
        for (int y = 0; y < mask.height(); y++) {
            for (int x = 0; x < mask.width(); x++) marked[y * mask.width() + x] = mask.pixel(x, y) >>> 24 >= 128;
        }
        TintMask result = TintMask.of(mask.width(), mask.height(), marked);
        if (result.runs().size() > TintMask.MAX_RUNS * 2) {
            throw new ToolException(label + ": " + TINT_MASK + " is too scattered (max " + TintMask.MAX_RUNS
                + " separate strips of pixels). Mark bigger areas.");
        }
        return result;
    }

    /** Adds the mask to the model JSON (and checks the result with the mod's parser). */
    private static byte[] withTintMask(String label, byte[] modelBytes, TintMask mask) {
        try {
            Map<String, Object> model = Json.asObject(StrictJsonParser.parse(modelBytes, Limits.MAX_MODEL_BYTES), "model");
            Map<String, Object> json = new LinkedHashMap<>();
            json.put("width", mask.width());
            json.put("height", mask.height());
            json.put("runs", mask.runs());
            model.put("tintMask", json);
            byte[] out = JsonWriter.toBytes(model);
            if (out.length > Limits.MAX_MODEL_BYTES) throw new ToolException(label + ": model too large with the tint mask");
            ModelParser.parse(out);
            return out;
        } catch (ValidationException e) {
            throw new ToolException(label + ": " + TINT_MASK + " rejected by the mod rules: " + e.getMessage());
        }
    }

    private static Map<String, Object> tintJson(Tint t) {
        List<String> palette = new ArrayList<>();
        for (int c : t.palette()) palette.add(String.format("#%06X", c));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("default", String.format("#%06X", t.defaultColor()));
        out.put("palette", palette);
        out.put("free", t.free());
        out.put("glow", t.glow());
        return out;
    }

    /** Only the known, validated fields (in a fixed order) go into the signed manifest. */
    private static Map<String, Object> glowJson(Glow g) {
        List<String> colors = new ArrayList<>();
        for (int c : g.colors()) colors.add(String.format("#%06X", c));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("colors", colors);
        out.put("cycle", g.cycle());
        out.put("emissive", g.emissive());
        out.put("bloom", g.bloom());
        out.put("radius", g.radius());
        out.put("pulse", g.pulse());
        return out;
    }

    private static Map<String, Object> assetRef(byte[] bytes, Map<String, Asset> assets) {
        String sha = Hashes.sha256Hex(bytes);
        assets.putIfAbsent(sha, new Asset(sha, bytes));
        Map<String, Object> ref = new LinkedHashMap<>();
        ref.put("sha256", sha);
        ref.put("size", bytes.length);
        return ref;
    }

    private static <E extends Enum<E>> E parseEnum(E[] values, String text, String label, String field) {
        for (E e : values) {
            if (e.name().equals(text)) return e;
        }
        List<String> allowed = new ArrayList<>();
        for (E e : values) allowed.add(e.name());
        throw new ToolException(label + ": unknown " + field + " '" + text + "'. Allowed: " + String.join(", ", allowed));
    }

    private static long previousVersion(Path manifestFile) {
        if (!Files.exists(manifestFile)) return 0;
        try {
            return ManifestParser.parseUnverified(Files.readAllBytes(manifestFile)).manifestVersion();
        } catch (IOException | ValidationException e) {
            throw new ToolException("Existing " + manifestFile + " is unreadable (" + e.getMessage()
                + "). Fix or delete it; its version is needed to keep versions increasing.");
        }
    }

    private static void writeAtomically(Path file, byte[] bytes) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
