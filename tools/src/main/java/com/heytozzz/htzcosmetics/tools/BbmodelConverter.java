package com.heytozzz.htzcosmetics.tools;

import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;
import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.manifest.Category;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Converts a Blockbench {@code .bbmodel} file into our htzmodel v1 JSON.
 *
 * <p><b>How to model:</b> build the cosmetic on top of a normal player (feet at Y=0, head from Y=24 to 32)
 * using a "Modded Entity" / box-UV project. The converter makes everything relative to the anchor body part,
 * so a hat placed on the player's head in Blockbench appears on the head in game.
 *
 * <p>Converted: groups (bones), box-UV cubes, pivots, rotations, inflate, mirror, and animations named
 * idle / walk / sneak as plain keyframes (see {@link BbAnimationConverter}; Molang expressions are rejected).
 * Cubes may use box UV or per-face UV (each face its own rectangle, with its rotation; faces without a texture
 * are not drawn). Meshes are rejected with a clear message.
 *
 * <p><b>Clothing (several body parts):</b> name a top-level group after a body part ({@code head}, {@code body},
 * {@code left_arm}, {@code right_arm}, {@code left_leg}, {@code right_leg}; Spanish names such as
 * {@code brazo_izquierdo} also work) and everything inside it follows that part, e.g. the sleeves of a shirt move
 * with the arms. Only parts the category allows are used this way; other groups follow the cosmetic's anchor.
 *
 * <p><b>Fixed:</b> a top-level group named {@code fixed} / {@code fijo} follows only the player as a whole (where it
 * stands and which way it faces), not its head, body or limbs: crouching or walking do not move it. Marking the
 * whole cosmetic "fixed" in the HtzCosmetics plugin ({@code "htzcosmetics": {"fixed": true}} in the .bbmodel) does
 * the same for every group.
 *
 * <p><b>Moving the player:</b> groups named {@code player} (the whole player, pivot at the feet) and
 * {@code player_head}, {@code player_body}, {@code player_right_arm}... stand for the player's own body. They are
 * not part of the cosmetic: their animation keyframes move the player (emotes, or a hand reaching for a sword), and
 * anything put inside {@code player_right_arm} follows the right arm. Cubes directly inside them are ignored (the
 * HtzCosmetics plugin uses these groups to show the player's skin).
 *
 * <p>Coordinate conversion (same as Blockbench's own Java entity export): Blockbench uses Y up and the
 * opposite X direction, so x and y are negated, z is kept; rotations around X and Y are negated.
 */
public final class BbmodelConverter {
    /** Pivot of each anchor body part, in Blockbench coordinates of a standard player model. */
    static double[] anchorPivot(Anchor anchor) {
        return switch (anchor) {
            case HEAD, BODY, ROOT -> new double[]{0, 24, 0};
            case RIGHT_ARM -> new double[]{5, 22, 0};
            case LEFT_ARM -> new double[]{-5, 22, 0};
            case RIGHT_LEG -> new double[]{1.9, 12, 0};
            case LEFT_LEG -> new double[]{-1.9, 12, 0};
        };
    }

    /**
     * Result of a conversion. {@code embeddedTexture} is the first texture stored inside the .bbmodel, or null;
     * {@code textureSettings} that texture's Blockbench settings (animation: frame_time, frame_order_type...), or
     * null; {@code anchor} the anchor used ({@link Anchor#ROOT} if the model was marked "fixed" in Blockbench).
     */
    public record Result(byte[] modelJson, byte[] embeddedTexture, List<String> warnings,
                         Map<String, Object> textureSettings, Anchor anchor) {
        public Result(byte[] modelJson, byte[] embeddedTexture, List<String> warnings) {
            this(modelJson, embeddedTexture, warnings, null, null);
        }
    }

    private final String label;
    private Anchor anchor;
    private final Category category;
    private double[] anchorPivot;
    private boolean usesBoneAnchors;
    private boolean usesPerFace;
    /** Per-face UVs are written in the texture's own UV size; this scales them to the project resolution. */
    private double uvScaleX = 1;
    private double uvScaleY = 1;
    private final Map<String, Map<String, Object>> elementsByUuid = new HashMap<>();
    private final Map<String, Map<String, Object>> groupsByUuid = new HashMap<>();
    /** Blockbench group uuid -> our bone name (animations target groups by uuid). */
    private final Map<String, String> boneByGroupUuid = new HashMap<>();
    /** Blockbench group uuid -> part of the player it stands for ("root", "right_arm"...). */
    private final Map<String, String> playerPartByGroupUuid = new HashMap<>();
    /** The model's "playerRig": each player part's pivot and the part carrying it. */
    private final Map<String, Object> playerRig = new LinkedHashMap<>();
    private final List<Map<String, Object>> bones = new ArrayList<>();
    private final Set<String> usedNames = new HashSet<>();
    private final List<String> warnings = new ArrayList<>();
    private boolean defaultBoxUv;
    private int texWidth;
    private int texHeight;

    private BbmodelConverter(String label, Category category, Anchor anchor) {
        this.label = label;
        this.category = category;
        this.anchor = anchor;
        this.anchorPivot = anchorPivot(anchor);
    }

    /** Single-part conversion: every group follows {@code anchor}. */
    public static Result convert(byte[] bbmodel, Anchor anchor, String label) {
        return convert(bbmodel, null, anchor, label);
    }

    /**
     * @param category if not null, top-level groups named after a body part this category allows follow that part
     */
    public static Result convert(byte[] bbmodel, Category category, Anchor anchor, String label) {
        try {
            return new BbmodelConverter(label, category, anchor).run(bbmodel);
        } catch (ValidationException e) {
            throw new ToolException(label + ": " + e.getMessage());
        }
    }

    private Result run(byte[] bbmodel) throws ValidationException {
        // Owner's own file, but still parsed with our strict parser (just with bigger limits for embedded textures).
        Map<String, Object> root = Json.asObject(StrictJsonParser.parse(bbmodel, 64 << 20,
            256, 64 << 20, 1_000_000, 5_000_000), "bbmodel");

        // "Fixed" (ticked in the HtzCosmetics plugin): the whole cosmetic follows only the player, not its parts.
        if (Json.has(root, "htzcosmetics")
            && Json.boolOr(Json.object(root, "htzcosmetics"), "fixed", false)) {
            anchor = Anchor.ROOT;
            anchorPivot = anchorPivot(Anchor.ROOT);
        }
        Map<String, Object> meta = Json.has(root, "meta") ? Json.object(root, "meta") : Map.of();
        defaultBoxUv = Json.boolOr(meta, "box_uv", true);

        if (Json.has(root, "resolution")) {
            Map<String, Object> res = Json.object(root, "resolution");
            texWidth = (int) Json.integer(res, "width", 1, 4096);
            texHeight = (int) Json.integer(res, "height", 1, 4096);
        } else {
            texWidth = 64;
            texHeight = 64;
        }
        if (Json.has(root, "textures")) {
            List<Object> textures = Json.asArray(root.get("textures"), "textures");
            if (!textures.isEmpty()) {
                Map<String, Object> tex = Json.asObject(textures.get(0), "texture");
                if (Json.has(tex, "uv_width")) uvScaleX = texWidth / Json.number(tex, "uv_width", 1, 100_000);
                if (Json.has(tex, "uv_height")) uvScaleY = texHeight / Json.number(tex, "uv_height", 1, 100_000);
            }
        }


        if (Json.has(root, "elements")) {
            for (Object e : Json.asArray(root.get("elements"), "elements")) {
                Map<String, Object> el = Json.asObject(e, "element");
                if (Json.has(el, "uuid")) elementsByUuid.put(Json.asString(el.get("uuid"), "uuid", 64), el);
            }
        }
        if (Json.has(root, "groups")) { // Blockbench 5 stores groups separately from the outliner
            for (Object g : Json.asArray(root.get("groups"), "groups")) {
                Map<String, Object> group = Json.asObject(g, "group");
                if (Json.has(group, "uuid")) groupsByUuid.put(Json.asString(group.get("uuid"), "uuid", 64), group);
            }
        }

        List<Object> outliner = Json.has(root, "outliner") ? Json.asArray(root.get("outliner"), "outliner") : List.of();
        List<Map<String, Object>> looseCubes = new ArrayList<>();
        for (Object node : outliner) {
            if (node instanceof String uuid) {
                Map<String, Object> el = elementsByUuid.get(uuid);
                if (el != null) looseCubes.add(el);
            } else {
                Map<String, Object> group = Json.asObject(node, "outliner node");
                if (!convertPlayerGroup(group)) convertGroup(group, null, null, partFor(group));
            }
        }
        if (!looseCubes.isEmpty()) {
            // Cubes outside any group: attach them to a bone sitting exactly on the anchor pivot.
            Map<String, Object> bone = newBone("root", null, new double[3], new double[3]);
            for (Map<String, Object> el : looseCubes) addElement(bone, "root", el, anchorPivot);
        }
        bones.removeIf(b -> ((List<?>) b.get("cubes")).isEmpty() && !hasChildren(b));
        List<Object> animations = BbAnimationConverter.convert(root, boneByGroupUuid, playerPartByGroupUuid,
            category != null && category.isEmote(), label, warnings);
        boolean movesPlayer = animations.stream().anyMatch(a -> ((Map<?, ?>) a).containsKey("player"));
        if (bones.isEmpty() && !movesPlayer) {
            throw new ToolException(label + ": the model has no visible cubes"
                + (category != null && category.isEmote() ? " and its animation does not move the player" : ""));
        }

        Map<String, Object> model = new LinkedHashMap<>();
        // The lowest format that holds the model, so older mod builds can read it when possible.
        model.put("format", usesPerFace ? 3 : usesBoneAnchors ? 2 : 1);
        Map<String, Object> texture = new LinkedHashMap<>();
        texture.put("width", texWidth);
        texture.put("height", texHeight);
        model.put("texture", texture);
        model.put("bones", bones);
        if (!playerRig.isEmpty()) model.put("playerRig", playerRig); // older mod builds ignore it
        if (!animations.isEmpty()) model.put("animations", animations);
        return new Result(JsonWriter.toBytes(model), embeddedTexture(root), warnings, textureSettings(root), anchor);
    }

    /**
     * Body part a top-level group follows when its name is a body part the category allows and differs from the
     * cosmetic's own anchor; otherwise null (the group follows the cosmetic's anchor).
     */
    private Anchor partFor(Map<String, Object> node) throws ValidationException {
        if (category == null || anchor == Anchor.ROOT) return null; // fixed: every group follows the player only
        Map<String, Object> group = node;
        if (!Json.has(node, "name") && Json.has(node, "uuid")) group = groupsByUuid.get(Json.asString(node.get("uuid"), "uuid", 64));
        if (group == null || !Json.has(group, "name")) return null;
        Anchor named = bodyPartNamed(Json.asString(group.get("name"), "name", 256));
        return named != null && named != anchor && category.allows(named) ? named : null;
    }

    /** The player part a group named "player" / "player_right_arm" / "jugador_cabeza"... stands for, or null. */
    static String playerPartNamed(String name) {
        String n = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        String rest = n.startsWith("player") ? n.substring(6) : n.startsWith("jugador") ? n.substring(7) : null;
        if (rest == null) return null;
        if (rest.isEmpty()) return "root";
        Anchor part = bodyPartNamed(rest);
        return part == null ? null : part.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Handles a top-level group that stands for the player ("player" holding "player_head"... or a "player_..."
     * group on its own). @return false if it is an ordinary group
     */
    private boolean convertPlayerGroup(Map<String, Object> node) throws ValidationException {
        return convertPlayerGroup(node, null);
    }

    /** @param carrier the player part this group is inside ("body"...), or null (top level or inside "player") */
    private boolean convertPlayerGroup(Map<String, Object> node, String carrier) throws ValidationException {
        Map<String, Object> group = resolve(node);
        if (group == null || !Json.has(group, "name")) return false;
        String part = playerPartNamed(Json.asString(group.get("name"), "name", 256));
        if (part == null) return false;
        if (part.equals("root") && carrier != null) {
            throw new ToolException(label + ": the 'player' group must hold the body parts, not be inside one");
        }
        if (playerRig.containsKey(part)) {
            throw new ToolException(label + ": two groups stand for the player's " + part.replace('_', ' '));
        }
        String uuid = uuidOf(node, group);
        if (uuid != null) playerPartByGroupUuid.put(uuid, part);
        // Where it turns (Blockbench pivot -> Minecraft model space: the neck at 0, the feet at 24) and what carries it.
        double[] origin = vec(group, "origin");
        Map<String, Object> joint = new LinkedHashMap<>();
        joint.put("pivot", new double[]{-origin[0], 24 - origin[1], origin[2]});
        if (carrier != null) joint.put("parent", carrier);
        playerRig.put(part, joint);
        Anchor follows = part.equals("root") ? null : Anchor.valueOf(part.toUpperCase(Locale.ROOT));
        List<Object> children = Json.has(node, "children") ? Json.asArray(node.get("children"), "children") : List.of();
        for (Object child : children) {
            if (child instanceof String) continue; // the plugin's skin cubes, or stray cubes: not part of the cosmetic
            Map<String, Object> childGroup = Json.asObject(child, "group");
            if (follows == null) { // inside "player": the body parts, or ordinary groups
                if (!convertPlayerGroup(childGroup)) convertGroup(childGroup, null, null, partFor(childGroup));
                continue;
            }
            // Another body part inside this one (e.g. the head inside the body): it is carried along.
            if (convertPlayerGroup(childGroup, part)) continue;
            // Inside a body part: the group follows that part.
            if (category != null && !category.allows(follows)) {
                throw new ToolException(label + ": group '" + groupName(childGroup) + "' is inside '"
                    + Json.asString(group.get("name"), "name", 256) + "', but " + category
                    + " cosmetics cannot follow that body part");
            }
            convertGroup(childGroup, null, null, follows == anchor ? null : follows);
            if (follows != anchor) usesBoneAnchors = true;
        }
        return true;
    }

    private Map<String, Object> resolve(Map<String, Object> node) throws ValidationException {
        if (!Json.has(node, "name") && Json.has(node, "uuid")) return groupsByUuid.get(Json.asString(node.get("uuid"), "uuid", 64));
        return node;
    }

    private static String uuidOf(Map<String, Object> node, Map<String, Object> group) throws ValidationException {
        if (Json.has(node, "uuid")) return Json.asString(node.get("uuid"), "uuid", 64);
        return Json.has(group, "uuid") ? Json.asString(group.get("uuid"), "uuid", 64) : null;
    }

    private String groupName(Map<String, Object> node) throws ValidationException {
        Map<String, Object> group = resolve(node);
        return group != null && Json.has(group, "name") ? Json.asString(group.get("name"), "name", 256) : "?";
    }

    /** "left_arm", "LeftArm", "brazo izquierdo"... -> LEFT_ARM; null if the name is not a body part. */
    static Anchor bodyPartNamed(String name) {
        String n = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return switch (n) {
            case "head", "cabeza" -> Anchor.HEAD;
            case "body", "torso", "cuerpo" -> Anchor.BODY;
            case "leftarm", "brazoizquierdo", "brazoizq" -> Anchor.LEFT_ARM;
            case "rightarm", "brazoderecho", "brazoder" -> Anchor.RIGHT_ARM;
            case "leftleg", "piernaizquierda", "piernaizq" -> Anchor.LEFT_LEG;
            case "rightleg", "piernaderecha", "piernader" -> Anchor.RIGHT_LEG;
            case "fixed", "fijo", "root", "raiz" -> Anchor.ROOT;
            default -> null;
        };
    }

    private boolean hasChildren(Map<String, Object> bone) {
        for (Map<String, Object> b : bones) {
            if (bone.get("name").equals(b.get("parent"))) return true;
        }
        return false;
    }

    /**
     * @param parentName   name of the parent bone, or null for a root bone
     * @param parentOrigin parent pivot in Blockbench coordinates, or null (root: the anchor pivot)
     */
    private void convertGroup(Map<String, Object> node, String parentName, double[] parentOrigin, Anchor part)
        throws ValidationException {
        Map<String, Object> group = node;
        if (!Json.has(node, "name") && Json.has(node, "uuid")) {
            group = groupsByUuid.get(Json.asString(node.get("uuid"), "uuid", 64));
            if (group == null) return;
        }
        if (!Json.boolOr(group, "export", true) || !Json.boolOr(group, "visibility", true)) {
            warnings.add("skipped hidden/non-exported group '" + Json.asString(group.get("name"), "name", 256) + "'");
            return;
        }

        double[] origin = vec(group, "origin");
        double[] rotation = vec(group, "rotation");
        double[] relative = sub(origin, parentOrigin != null ? parentOrigin
            : part != null ? anchorPivot(part) : anchorPivot);
        String name = uniqueName(Json.has(group, "name") ? Json.asString(group.get("name"), "name", 256) : "bone");
        String groupUuid = Json.has(node, "uuid") ? Json.asString(node.get("uuid"), "uuid", 64)
            : (Json.has(group, "uuid") ? Json.asString(group.get("uuid"), "uuid", 64) : null);
        if (groupUuid != null) boneByGroupUuid.put(groupUuid, name);
        Map<String, Object> bone = newBone(name, parentName, toJava(relative), toJavaRotation(rotation));
        if (part != null && part != anchor) {
            bone.put("anchor", part.name());
            usesBoneAnchors = true;
        }

        List<Object> children = Json.has(node, "children") ? Json.asArray(node.get("children"), "children") : List.of();
        List<Map<String, Object>> childGroups = new ArrayList<>();
        for (Object child : children) {
            if (child instanceof String uuid) {
                Map<String, Object> el = elementsByUuid.get(uuid);
                if (el != null) addElement(bone, name, el, origin);
            } else {
                childGroups.add(Json.asObject(child, "group"));
            }
        }
        for (Map<String, Object> child : childGroups) convertGroup(child, name, origin, null);
    }

    @SuppressWarnings("unchecked")
    private void addElement(Map<String, Object> bone, String boneName, Map<String, Object> el, double[] boneOrigin)
        throws ValidationException {
        String elName = Json.has(el, "name") ? Json.asString(el.get("name"), "name", 256) : "cube";
        String type = Json.has(el, "type") ? Json.asString(el.get("type"), "type", 64) : "cube";
        if (type.equals("locator") || type.equals("null_object")) return;
        if (!type.equals("cube")) {
            throw new ToolException(label + ": element '" + elName + "' is a " + type
                + ". Only cubes are supported (no meshes).");
        }
        if (!Json.boolOr(el, "export", true) || !Json.boolOr(el, "visibility", true)) {
            warnings.add("skipped hidden/non-exported cube '" + elName + "'");
            return;
        }
        boolean boxUv = Json.boolOr(el, "box_uv", defaultBoxUv);

        double[] from = vec(el, "from");
        double[] to = vec(el, "to");
        double[] cubeOrigin = vec(el, "origin");
        double[] cubeRotation = vec(el, "rotation");

        Map<String, Object> target = bone;
        double[] localOrigin = boneOrigin;
        if (cubeRotation[0] != 0 || cubeRotation[1] != 0 || cubeRotation[2] != 0) {
            // Our format rotates bones, not single cubes: wrap a rotated cube in its own child bone.
            String childName = uniqueName(boneName + "_" + elName);
            target = newBone(childName, boneName, toJava(sub(cubeOrigin, boneOrigin)), toJavaRotation(cubeRotation));
            localOrigin = cubeOrigin;
        }

        Map<String, Object> cube = new LinkedHashMap<>();
        // Java origin = (-(to.x - o.x), -(to.y - o.y), from.z - o.z)
        cube.put("origin", new double[]{-(to[0] - localOrigin[0]), -(to[1] - localOrigin[1]), from[2] - localOrigin[2]});
        cube.put("size", new double[]{to[0] - from[0], to[1] - from[1], to[2] - from[2]});
        if (boxUv) {
            double[] uv = Json.has(el, "uv_offset") ? Json.numbers(el, "uv_offset", 2, 0, 4096, null) : new double[2];
            if (uv[0] != Math.rint(uv[0]) || uv[1] != Math.rint(uv[1])) {
                throw new ToolException(label + ": cube '" + elName + "' has a non-integer UV offset");
            }
            cube.put("uv", List.of((int) uv[0], (int) uv[1]));
        } else {
            Map<String, Object> faces = perFaceUv(el, elName);
            if (faces.isEmpty()) {
                warnings.add("skipped cube '" + elName + "': none of its faces has a texture");
                return;
            }
            cube.put("faces", faces);
            usesPerFace = true;
        }
        double inflate = Json.numberOr(el, "inflate", -1000, 1000, 0);
        if (inflate != 0) cube.put("inflate", inflate);
        if (boxUv && Json.boolOr(el, "mirror_uv", false)) cube.put("mirror", true);
        ((List<Object>) target.get("cubes")).add(cube);
    }

    /**
     * The faces of a per-face UV cube, with Blockbench's own names and numbers: {u1, v1, u2, v2} plus the rotation
     * when it is not 0. Faces without a texture are hidden in Blockbench and left out.
     */
    private Map<String, Object> perFaceUv(Map<String, Object> el, String elName) throws ValidationException {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!Json.has(el, "faces")) return out;
        Map<String, Object> faces = Json.object(el, "faces");
        boolean otherTexture = false;
        for (String name : com.heytozzz.htzcosmetics.core.model.Cube.FACE_NAMES) {
            if (!Json.has(faces, name)) continue;
            Map<String, Object> face = Json.object(faces, name);
            Object texture = face.get("texture");
            if (texture == StrictJsonParser.NULL) continue; // texture null: Blockbench does not draw the face
            if (texture instanceof Double d && d != 0) otherTexture = true;
            double[] uv = Json.numbers(face, "uv", 4, -100_000, 100_000, null);
            uv[0] *= uvScaleX;
            uv[2] *= uvScaleX;
            uv[1] *= uvScaleY;
            uv[3] *= uvScaleY;
            for (int i = 0; i < 4; i++) {
                double limit = i % 2 == 0 ? texWidth : texHeight;
                if (uv[i] < -1e-6 || uv[i] > limit + 1e-6) {
                    throw new ToolException(label + ": cube '" + elName + "', face " + name
                        + ": its UV goes outside the texture (" + texWidth + "x" + texHeight + ")");
                }
                uv[i] = Math.max(0, Math.min(limit, uv[i]));
            }
            double rotation = Json.numberOr(face, "rotation", -100_000, 100_000, 0);
            rotation = ((rotation % 360) + 360) % 360;
            if (rotation % 90 != 0) {
                throw new ToolException(label + ": cube '" + elName + "', face " + name + ": rotation must be 0, 90, 180 or 270");
            }
            List<Object> values = new ArrayList<>(List.of(uv[0], uv[1], uv[2], uv[3]));
            if (rotation != 0) values.add(rotation);
            out.put(name, values);
        }
        if (otherTexture) {
            warnings.add("cube '" + elName + "' uses a second texture on some faces; only the first texture is used");
        }
        return out;
    }

    private Map<String, Object> newBone(String name, String parent, double[] pivot, double[] rotation) {
        Map<String, Object> bone = new LinkedHashMap<>();
        bone.put("name", name);
        if (parent != null) bone.put("parent", parent);
        bone.put("pivot", pivot);
        bone.put("rotation", rotation);
        bone.put("cubes", new ArrayList<>());
        bones.add(bone);
        return bone;
    }

    private String uniqueName(String raw) {
        String base = raw.replaceAll("[^A-Za-z0-9_]", "_");
        if (base.isEmpty()) base = "bone";
        if (base.length() > 28) base = base.substring(0, 28);
        String name = base;
        for (int i = 2; usedNames.contains(name); i++) name = base + "_" + i;
        usedNames.add(name);
        return name;
    }

    /** The first texture's settings without its pixels, or null. */
    private static Map<String, Object> textureSettings(Map<String, Object> root) throws ValidationException {
        if (!Json.has(root, "textures")) return null;
        List<Object> textures = Json.asArray(root.get("textures"), "textures");
        if (textures.isEmpty()) return null;
        Map<String, Object> out = new LinkedHashMap<>(Json.asObject(textures.get(0), "texture"));
        out.remove("source");
        return out;
    }

    private byte[] embeddedTexture(Map<String, Object> root) throws ValidationException {
        if (!Json.has(root, "textures")) return null;
        List<Object> textures = Json.asArray(root.get("textures"), "textures");
        if (textures.isEmpty()) return null;
        if (textures.size() > 1) warnings.add("the model has " + textures.size() + " textures; only the first one is used");
        Map<String, Object> tex = Json.asObject(textures.get(0), "texture");
        if (!Json.has(tex, "source")) return null;
        String source = Json.asString(tex.get("source"), "source", 64 << 20);
        String prefix = "data:image/png;base64,";
        if (!source.startsWith(prefix)) return null;
        try {
            return Base64.getDecoder().decode(source.substring(prefix.length()));
        } catch (IllegalArgumentException e) {
            throw new ToolException(label + ": embedded texture is not valid Base64");
        }
    }

    private static double[] vec(Map<String, Object> obj, String key) throws ValidationException {
        return Json.numbers(obj, key, 3, -100_000, 100_000, new double[3]);
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] toJava(double[] v) {
        return new double[]{-v[0], -v[1], v[2]};
    }

    private static double[] toJavaRotation(double[] r) {
        return new double[]{-r[0], -r[1], r[2]};
    }
}
