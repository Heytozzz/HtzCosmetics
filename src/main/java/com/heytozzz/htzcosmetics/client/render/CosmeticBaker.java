package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.manifest.Anchor;
import com.heytozzz.htzcosmetics.core.model.Bone;
import com.heytozzz.htzcosmetics.core.model.CosmeticModel;
import com.heytozzz.htzcosmetics.core.model.Cube;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a validated {@link CosmeticModel} into vanilla {@link ModelPart}s, so cosmetics are drawn by the same code
 * path as vanilla entity models (which is what Sodium and Iris expect).
 */
public final class CosmeticBaker {
    private static final Set<Direction> ALL_FACES = EnumSet.allOf(Direction.class);
    /**
     * Vanilla face of each Blockbench face name ({@link Cube#FACE_NAMES} order). Models are converted with X and Y
     * negated, so Blockbench's east is vanilla's west and its up is vanilla's down.
     */
    private static final Direction[] VANILLA_FACE = {Direction.NORTH, Direction.WEST, Direction.SOUTH, Direction.EAST,
        Direction.DOWN, Direction.UP};
    /**
     * For each vertex of a vanilla face, the Blockbench corner ({@link Cube#corners}: top-left, top-right,
     * bottom-left, bottom-right) it sits on. Found by matching vanilla's box UV with Blockbench's.
     */
    private static final int[] SIDE_CORNERS = {1, 0, 2, 3};
    private static final int[] TOP_BOTTOM_CORNERS = {2, 3, 1, 0};

    private CosmeticBaker() {
    }

    /**
     * One body part's share of a cosmetic: the root holding every top-level bone that follows {@code anchor}, and the
     * boxes its glow is drawn around.
     */
    public record Piece(Anchor anchor, ModelPart root, List<CubeGlow> glows, List<FaceQuads> faces) {
    }

    /**
     * The per-face-UV cubes of one bone, drawn by the mod itself rather than as vanilla cubes: renderers such as
     * Sodium draw vanilla cubes from their box-UV layout and would ignore per-face UV.
     *
     * @param chain the bones from the top-level one down to this bone (indices into {@link Tree#bones()})
     * @param data  per face: 4 corners of (x, y, z in model units, u, v), then the normal (x, y, z)
     */
    public record FaceQuads(int[] chain, float[] data) {
        public static final int FACE_FLOATS = 4 * 5 + 3;
    }

    /**
     * One cube, for the cosmetic's own glow: the bones from the top-level one down to the cube's bone (indices into
     * {@link Tree#bones()}), and the cube's centre and half size (with inflate) in that bone's space, in pixels.
     */
    public record CubeGlow(int[] chain, float[] center, float[] half) {
    }

    /** A complete copy of the model tree (pieces plus each bone's part, same order as the model's bones). */
    public record Tree(List<Piece> pieces, ModelPart[] bones) {
    }

    /**
     * Result of baking: the model and its approximate bounding box
     * in model pixels (used to frame menu thumbnails), with every piece at its body part's rest position.
     */
    public record Baked(Tree main, float[] center, float size) {
    }

    /**
     * @param anchor      the cosmetic's own anchor (for top-level bones that name none)
     */
    public static Baked bake(CosmeticModel model, Anchor anchor) {
        Tree main = tree(model, anchor, 0);
        return new Baked(main, bounds(model, anchor, 0), bounds(model, anchor, 1)[0]);
    }

    private static Tree tree(CosmeticModel model, Anchor anchor, float grow) {
        List<Bone> bones = model.bones();
        int n = bones.size();
        ModelPart[] parts = new ModelPart[n];
        float[][] faceData = new float[n][];
        // Parents always come before children, so building in reverse order has every child ready first.
        for (int i = n - 1; i >= 0; i--) {
            Bone bone = bones.get(i);
            Map<String, ModelPart> children = new HashMap<>();
            for (int j = i + 1; j < n; j++) {
                if (bones.get(j).parentIndex() == i) children.put(bones.get(j).name(), parts[j]);
            }
            List<ModelPart.Cube> cubes = new ArrayList<>();
            int stretched = 0;
            List<Float> faces = new ArrayList<>();
            for (Cube c : bone.cubes()) {
                if (c.perFace()) {
                    addFaces(perFace(c, model.textureWidth(), model.textureHeight(), grow), faces);
                } else if (c.wholeSize()) {
                    cubes.add(toVanilla(c, model.textureWidth(), model.textureHeight(), grow));
                } else {
                    children.put("htz_uv" + (stretched++), stretchedCube(c, model.textureWidth(), model.textureHeight(), grow));
                }
            }

            ModelPart part = new ModelPart(cubes, children);
            part.setPos((float) bone.pivot()[0], (float) bone.pivot()[1], (float) bone.pivot()[2]);
            part.setRotation((float) Math.toRadians(bone.rotation()[0]), (float) Math.toRadians(bone.rotation()[1]),
                (float) Math.toRadians(bone.rotation()[2]));
            part.setInitialPose(part.storePose()); // rest pose, restored before every animated frame
            parts[i] = part;
            if (!faces.isEmpty()) {
                float[] data = new float[faces.size()];
                for (int k = 0; k < data.length; k++) data[k] = faces.get(k);
                faceData[i] = data;
            }
        }
        Map<Anchor, Map<String, ModelPart>> roots = new EnumMap<>(Anchor.class);
        int[] rootOf = new int[n]; // index of each bone's top-level ancestor
        for (int i = 0; i < n; i++) {
            Bone b = bones.get(i);
            rootOf[i] = b.parentIndex() < 0 ? i : rootOf[b.parentIndex()];
            Bone root = bones.get(rootOf[i]);
            Anchor part = root.anchor() != null ? root.anchor() : anchor;
            if (b.parentIndex() < 0) roots.computeIfAbsent(part, a -> new HashMap<>()).put(b.name(), parts[i]);
        }
        Map<Anchor, List<CubeGlow>> glowsByPart = new EnumMap<>(Anchor.class);
        Map<Anchor, List<FaceQuads>> facesByPart = new EnumMap<>(Anchor.class);
        for (int i = 0; i < n; i++) {
            Bone b = bones.get(i);
            if (b.cubes().isEmpty()) continue;
            Bone top = bones.get(rootOf[i]);
            Anchor part = top.anchor() != null ? top.anchor() : anchor;
            List<Integer> chain = new ArrayList<>();
            for (int k = i; k >= 0; k = bones.get(k).parentIndex()) chain.add(0, k);
            int[] chainArray = chain.stream().mapToInt(Integer::intValue).toArray();
            if (faceData[i] != null) {
                facesByPart.computeIfAbsent(part, x -> new ArrayList<>()).add(new FaceQuads(chainArray, faceData[i]));
            }
            for (Cube c : b.cubes()) {
                float[] center = new float[3];
                float[] half = new float[3];
                for (int a = 0; a < 3; a++) {
                    center[a] = (float) (c.origin()[a] + c.size()[a] / 2);
                    half[a] = (float) Math.max(0, c.size()[a] / 2 + c.inflate()) + grow;
                }
                glowsByPart.computeIfAbsent(part, x -> new ArrayList<>()).add(new CubeGlow(chainArray, center, half));
            }
        }
        List<Piece> pieces = new ArrayList<>();
        roots.forEach((a, r) -> pieces.add(new Piece(a, new ModelPart(List.of(), r),
            List.copyOf(glowsByPart.getOrDefault(a, List.of())), List.copyOf(facesByPart.getOrDefault(a, List.of())))));
        return new Tree(List.copyOf(pieces), parts);
    }

    /**
     * Rest position of a body part relative to another, in model pixels (vanilla player model layout).
     * Used to lay out multi-part cosmetics where no player is drawn (thumbnails).
     */
    public static float[] restOffset(Anchor part, Anchor from) {
        float[] a = restPivot(part);
        float[] b = restPivot(from);
        return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static float[] restPivot(Anchor anchor) {
        return switch (anchor) {
            case HEAD, BODY, ROOT -> new float[]{0, 0, 0};
            case RIGHT_ARM -> new float[]{-5, 2, 0};
            case LEFT_ARM -> new float[]{5, 2, 0};
            case RIGHT_LEG -> new float[]{-1.9F, 12, 0};
            case LEFT_LEG -> new float[]{1.9F, 12, 0};
        };
    }

    /** mode 0: center (x, y, z); mode 1: {largest side}. Bone rotations are ignored (good enough for framing). */
    private static float[] bounds(CosmeticModel model, Anchor anchor, int mode) {
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        List<Bone> bones = model.bones();
        float[][] offset = new float[bones.size()][3];
        for (int i = 0; i < bones.size(); i++) {
            Bone b = bones.get(i);
            float[] base = b.parentIndex() >= 0 ? offset[b.parentIndex()]
                : restOffset(b.anchor() != null ? b.anchor() : anchor, anchor);
            for (int a = 0; a < 3; a++) offset[i][a] = (float) b.pivot()[a] + base[a];
            for (Cube c : b.cubes()) {
                for (int a = 0; a < 3; a++) {
                    min[a] = Math.min(min[a], offset[i][a] + (float) (c.origin()[a] - c.inflate()));
                    max[a] = Math.max(max[a], offset[i][a] + (float) (c.origin()[a] + c.size()[a] + c.inflate()));
                }
            }
        }
        if (min[0] > max[0]) return mode == 0 ? new float[3] : new float[]{16};
        if (mode == 0) return new float[]{(min[0] + max[0]) / 2, (min[1] + max[1]) / 2, (min[2] + max[2]) / 2};
        return new float[]{Math.max(1, Math.max(max[0] - min[0], Math.max(max[1] - min[1], max[2] - min[2])))};
    }

    /**
     * A cube with decimal sizes, drawn like Blockbench: its box UV uses the sizes rounded down
     * ({@link Cube#uvSpan}) and that box is stretched to the real size. Vanilla cubes take their UV from their
     * size, so the cube is built at the rounded size inside its own part, scaled up to the real one.
     */
    private static ModelPart stretchedCube(Cube c, int texWidth, int texHeight, float extraGrow) {
        int[] uv = c.uvSize();
        float[] built = new float[3];
        float[] scale = new float[3];
        float[] grow = new float[3];
        float g = (float) c.inflate() + extraGrow;
        for (int a = 0; a < 3; a++) {
            float real = (float) c.size()[a];
            // A side thinner than a pixel has no texture width to stretch: keep it as it is.
            built[a] = uv[a] > 0 ? uv[a] : real;
            scale[a] = uv[a] > 0 ? real / uv[a] : 1;
            grow[a] = g / scale[a]; // inflate stays in real pixels after scaling
        }
        ModelPart.Cube cube = new ModelPart.Cube(c.u(), c.v(), 0, 0, 0, built[0], built[1], built[2],
            grow[0], grow[1], grow[2], c.mirror(), texWidth, texHeight, ALL_FACES);
        ModelPart part = new ModelPart(List.of(cube), Map.of());
        part.setPos((float) c.origin()[0], (float) c.origin()[1], (float) c.origin()[2]);
        part.xScale = scale[0];
        part.yScale = scale[1];
        part.zScale = scale[2];
        return part;
    }

    /**
     * A per-face UV cube: a vanilla cube with only the faces that have a texture, each given its own corners
     * (including Blockbench's face rotation).
     */
    /** Appends the faces of a built cube to {@code out} in {@link FaceQuads} layout. */
    private static void addFaces(ModelPart.Cube cube, List<Float> out) {
        for (ModelPart.Polygon polygon : cube.polygons) {
            for (ModelPart.Vertex v : polygon.vertices()) {
                //? if >=1.21.9 {
                /*out.add(v.worldX());
                out.add(v.worldY());
                out.add(v.worldZ());
                *///?} else {
                out.add(v.pos().x() / 16.0F);
                out.add(v.pos().y() / 16.0F);
                out.add(v.pos().z() / 16.0F);
                //?}
                out.add(v.u());
                out.add(v.v());
            }
            out.add(polygon.normal().x());
            out.add(polygon.normal().y());
            out.add(polygon.normal().z());
        }
    }

    private static ModelPart.Cube perFace(Cube c, int texWidth, int texHeight, float extraGrow) {
        Set<Direction> visible = EnumSet.noneOf(Direction.class);
        for (int i = 0; i < VANILLA_FACE.length; i++) {
            if (c.faces()[i] != null) visible.add(VANILLA_FACE[i]);
        }
        float grow = (float) c.inflate() + extraGrow;
        ModelPart.Cube cube = new ModelPart.Cube(0, 0,
            (float) c.origin()[0], (float) c.origin()[1], (float) c.origin()[2],
            (float) c.size()[0], (float) c.size()[1], (float) c.size()[2],
            grow, grow, grow, false, texWidth, texHeight, visible);
        for (int p = 0; p < cube.polygons.length; p++) {
            ModelPart.Polygon polygon = cube.polygons[p];
            int face = faceIndex(polygon.normal().x(), polygon.normal().y(), polygon.normal().z());
            double[][] corners = Cube.corners(c.faces()[face]);
            int[] map = face >= 4 ? TOP_BOTTOM_CORNERS : SIDE_CORNERS;
            ModelPart.Vertex[] in = polygon.vertices();
            ModelPart.Vertex[] out = new ModelPart.Vertex[in.length];
            for (int k = 0; k < in.length; k++) {
                double[] uv = corners[map[k]];
                out[k] = in[k].remap((float) (uv[0] / texWidth), (float) (uv[1] / texHeight));
            }
            cube.polygons[p] = new ModelPart.Polygon(out, polygon.normal());
        }
        return cube;
    }

    /** Index in {@link Cube#FACE_NAMES} of the vanilla face with this normal. */
    private static int faceIndex(float x, float y, float z) {
        Direction d = Direction.getApproximateNearest(x, y, z);
        for (int i = 0; i < VANILLA_FACE.length; i++) {
            if (VANILLA_FACE[i] == d) return i;
        }
        return 0;
    }

    private static ModelPart.Cube toVanilla(Cube c, int texWidth, int texHeight, float extraGrow) {
        float grow = (float) c.inflate() + extraGrow;
        return new ModelPart.Cube(c.u(), c.v(),
            (float) c.origin()[0], (float) c.origin()[1], (float) c.origin()[2],
            (float) c.size()[0], (float) c.size()[1], (float) c.size()[2],
            grow, grow, grow, c.mirror(), texWidth, texHeight, ALL_FACES);
    }
}
