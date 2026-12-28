package com.heytozzz.htzcosmetics.core.model;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;
import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.manifest.Category;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Parses the HtzCosmetics model format ("htzmodel", format 1). Pure data: no expressions, no scripts.
 *
 * <pre>{@code
 * {
 *   "format": 1,
 *   "texture": { "width": 64, "height": 64 },
 *   "bones": [
 *     { "name": "hat", "parent": null, "pivot": [0, 0, 0], "rotation": [0, 0, 0],
 *       "cubes": [ { "origin": [-4, -16, -4], "size": [8, 8, 8], "uv": [0, 0], "inflate": 0.5, "mirror": false } ] }
 *   ]
 * }
 * }</pre>
 * Format 2: a root bone may name the body part it follows with {@code "anchor": "LEFT_ARM"} (HEAD, BODY, LEFT_ARM,
 * RIGHT_ARM, LEFT_LEG, RIGHT_LEG); its pivot is then relative to that part. Whether a cosmetic may use a part is
 * decided by its category ({@link com.heytozzz.htzcosmetics.core.manifest.Category#allows}).
 * Format 3: a cube may have "faces" instead of "uv" (Blockbench per-face UV), see {@link #parseFaces}.
 * An optional "animations" block holds declarative keyframes (see {@link AnimationParser}), and an optional
 * "tintMask" the pixels that take the player's colour (see {@link TintMask}), and an optional "playerRig" (see
 * {@link PlayerRig}). Unknown keys are ignored.
 */
public final class ModelParser {
    /**
     * 2 added the optional "anchor" of root bones (multi-part cosmetics such as clothing); 3 added per-face UV
     * ("faces" in cubes).
     */
    public static final int SUPPORTED_FORMAT = 3;
    private static final Pattern BONE_NAME = Pattern.compile("[A-Za-z0-9_]{1,32}");

    private ModelParser() {
    }

    public static CosmeticModel parse(byte[] json) throws ValidationException {
        Map<String, Object> root = Json.asObject(StrictJsonParser.parse(json, Limits.MAX_MODEL_BYTES), "model");

        int format = (int) Json.integer(root, "format", 1, 1000);
        if (format > SUPPORTED_FORMAT) throw new ValidationException("model format " + format + " not supported");

        Map<String, Object> texture = Json.object(root, "texture");
        int texWidth = (int) Json.integer(texture, "width", 1, Limits.MAX_TEXTURE_DIMENSION);
        int texHeight = (int) Json.integer(texture, "height", 1, Limits.MAX_TEXTURE_DIMENSION);

        List<Object> boneList = Json.array(root, "bones", Limits.MAX_BONES);

        List<Bone> bones = new ArrayList<>();
        Map<String, Integer> indexByName = new HashMap<>();
        int totalCubes = 0;

        for (Object boneValue : boneList) {
            Map<String, Object> b = Json.asObject(boneValue, "bone");

            String name = Json.string(b, "name", 32);
            if (!BONE_NAME.matcher(name).matches()) throw new ValidationException("invalid bone name");
            if (indexByName.containsKey(name)) throw new ValidationException("duplicate bone '" + name + "'");

            int parentIndex = -1;
            if (Json.has(b, "parent")) {
                String parent = Json.string(b, "parent", 32);
                Integer idx = indexByName.get(parent);
                // Parents must be declared earlier: this makes cycles impossible.
                if (idx == null) throw new ValidationException("bone '" + name + "' has unknown or later parent");
                parentIndex = idx;
            }

            Anchor anchor = null;
            if (Json.has(b, "anchor")) {
                if (format < 2) throw new ValidationException("bone anchors need model format 2");
                if (parentIndex >= 0) throw new ValidationException("only top-level bones can have an anchor");
                String text = Json.string(b, "anchor", 16);
                for (Anchor a : Anchor.values()) {
                    if (a.name().equals(text)) anchor = a;
                }
                if (anchor == null) throw new ValidationException("unknown bone anchor");
            }

            double[] pivot = Json.numbers(b, "pivot", 3, -Limits.MAX_COORDINATE, Limits.MAX_COORDINATE, new double[3]);
            double[] rotation = Json.numbers(b, "rotation", 3, -Limits.MAX_ROTATION_DEGREES, Limits.MAX_ROTATION_DEGREES,
                new double[3]);

            List<Cube> cubes = new ArrayList<>();
            if (Json.has(b, "cubes")) {
                for (Object cubeValue : Json.array(b, "cubes", Limits.MAX_CUBES)) {
                    if (++totalCubes > Limits.MAX_CUBES) throw new ValidationException("too many cubes");
                    cubes.add(parseCube(Json.asObject(cubeValue, "cube"), texWidth, texHeight, format));
                }
            }

            indexByName.put(name, bones.size());
            bones.add(new Bone(name, parentIndex, pivot, rotation, Collections.unmodifiableList(cubes), anchor));
        }
        List<Bone> boneList2 = Collections.unmodifiableList(bones);
        PlayerRig rig = Json.has(root, "playerRig") ? PlayerRig.parse(Json.object(root, "playerRig")) : null;
        List<AnimationClip> clips = AnimationParser.parse(root, boneList2, rig);
        // Only a model that moves the player (an emote) may have nothing to draw.
        if (totalCubes == 0 && clips.stream().allMatch(c -> c.player().isEmpty())) {
            throw new ValidationException(bones.isEmpty() ? "model has no bones" : "model has no cubes");
        }
        TintMask mask = Json.has(root, "tintMask") ? TintMask.parse(Json.object(root, "tintMask")) : null;
        return new CosmeticModel(format, texWidth, texHeight, boneList2, totalCubes, clips, mask);
    }

    /**
     * Checks that every body part the model's top-level groups follow is allowed for the cosmetic's category
     * (e.g. no sleeves on a hat). Used by the mod and by the site builder.
     */
    public static void checkAnchors(CosmeticModel model, Category category) throws ValidationException {
        for (Bone bone : model.bones()) {
            if (bone.anchor() != null && !category.allows(bone.anchor())) {
                throw new ValidationException("group '" + bone.name() + "' follows " + bone.anchor()
                    + ", which " + category + " cosmetics cannot use");
            }
        }
    }

    private static Cube parseCube(Map<String, Object> c, int texWidth, int texHeight, int format)
        throws ValidationException {
        double max = Limits.MAX_COORDINATE;
        double[] origin = Json.numbers(c, "origin", 3, -max, max, null);
        double[] size = Json.numbers(c, "size", 3, 0, Limits.MAX_CUBE_SIZE, null);
        for (int i = 0; i < 3; i++) {
            if (origin[i] + size[i] > max) throw new ValidationException("cube exceeds the allowed volume");
        }
        double inflate = Json.numberOr(c, "inflate", -Limits.MAX_INFLATE, Limits.MAX_INFLATE, 0);
        if (Json.has(c, "faces")) {
            if (format < 3) throw new ValidationException("per-face UV needs model format 3");
            return new Cube(origin, size, 0, 0, inflate, false, parseFaces(Json.object(c, "faces"), texWidth, texHeight));
        }

        double[] uv = Json.numbers(c, "uv", 2, 0, Limits.MAX_TEXTURE_DIMENSION, null);
        if (uv[0] != Math.rint(uv[0]) || uv[1] != Math.rint(uv[1])) throw new ValidationException("uv must be integers");
        int u = (int) uv[0];
        int v = (int) uv[1];

        // Box UV footprint: (2*depth + 2*width) x (depth + height) pixels must fit inside the texture
        // (sides rounded down, see Cube#uvSpan).
        int w = Cube.uvSpan(size[0]);
        int h = Cube.uvSpan(size[1]);
        int d = Cube.uvSpan(size[2]);
        if (u + 2 * (w + d) > texWidth || v + d + h > texHeight) {
            throw new ValidationException("cube UV is outside the texture");
        }

        boolean mirror = Json.boolOr(c, "mirror", false);
        return new Cube(origin, size, u, v, inflate, mirror);
    }

    /**
     * Per-face UV, as Blockbench stores it: {@code "faces": {"north": [u1, v1, u2, v2], "up": [u1, v1, u2, v2, 90]}}.
     * Keys are Blockbench's face names ({@link Cube#FACE_NAMES}); a missing face is not drawn. Coordinates are texture
     * pixels inside the texture (decimals allowed; u1 > u2 flips the face); the optional fifth number turns the
     * texture by 0, 90, 180 or 270 degrees.
     */
    static double[][] parseFaces(Map<String, Object> obj, int texWidth, int texHeight) throws ValidationException {
        double[][] faces = new double[Cube.FACE_NAMES.length][];
        int count = 0;
        for (String key : obj.keySet()) {
            int index = -1;
            for (int i = 0; i < Cube.FACE_NAMES.length; i++) {
                if (Cube.FACE_NAMES[i].equals(key)) index = i;
            }
            if (index < 0) throw new ValidationException("unknown cube face");
            List<Object> values = Json.array(obj, key, 5);
            if (values.size() < 4) throw new ValidationException("a face needs u1, v1, u2, v2");
            double[] f = new double[5];
            for (int i = 0; i < values.size(); i++) {
                f[i] = Json.asNumber(values.get(i), "face value", -1e6, 1e6);
            }
            for (int i = 0; i < 4; i++) {
                double limit = i % 2 == 0 ? texWidth : texHeight;
                if (f[i] < 0 || f[i] > limit) throw new ValidationException("cube face UV is outside the texture");
            }
            if (f[4] != 0 && f[4] != 90 && f[4] != 180 && f[4] != 270) {
                throw new ValidationException("face rotation must be 0, 90, 180 or 270");
            }
            faces[index] = f;
            count++;
        }
        if (count == 0) throw new ValidationException("cube has no faces");
        return faces;
    }
}
