package com.heytozzz.htzcosmetics.core.model;

/**
 * A textured box. Coordinates are in model pixels, relative to the owning bone, Y pointing down (Minecraft convention).
 *
 * <p>Two texture layouts, like Blockbench:
 * <ul>
 *   <li><b>Box UV</b> ({@code faces == null}): the vanilla entity layout starting at ({@code u}, {@code v}).
 *   Sizes may have decimals; like Blockbench, the layout then uses each side rounded down ({@link #uvSpan}): a 3.55
 *   wide cube takes 3 texture pixels, stretched over its real width.</li>
 *   <li><b>Per-face UV</b> ({@code faces != null}): each face has its own rectangle of the texture, in the order of
 *   {@link #FACE_NAMES} (Blockbench's face names), null for a face that is not drawn.</li>
 * </ul>
 *
 * @param origin  minimum corner (x, y, z)
 * @param size    width, height, depth (0 allowed for flat planes)
 * @param u       texture X of the box UV layout (box UV only)
 * @param v       texture Y of the box UV layout (box UV only)
 * @param inflate grows the box in every direction without changing UVs
 * @param mirror  mirrors the texture horizontally (box UV only)
 * @param faces   per-face UV: {u1, v1, u2, v2, rotation} per face (rotation 0, 90, 180 or 270), or null for box UV
 */
public record Cube(double[] origin, double[] size, int u, int v, double inflate, boolean mirror, double[][] faces) {
    /** Face names as Blockbench writes them; the index is the position in {@link #faces()}. */
    public static final String[] FACE_NAMES = {"north", "east", "south", "west", "up", "down"};

    /** A box UV cube. */
    public Cube(double[] origin, double[] size, int u, int v, double inflate, boolean mirror) {
        this(origin, size, u, v, inflate, mirror, null);
    }

    /** True if every face has its own texture rectangle (Blockbench "per-face UV"). */
    public boolean perFace() {
        return faces != null;
    }

    /** Texture pixels one side of a box UV layout takes: the size rounded down, as Blockbench does. */
    public static int uvSpan(double size) {
        return (int) Math.floor(size + 1e-4); // tolerance for values such as 2.99999 saved by Blockbench
    }

    /** {@link #uvSpan} of the width, height and depth. */
    public int[] uvSize() {
        return new int[]{uvSpan(size[0]), uvSpan(size[1]), uvSpan(size[2])};
    }

    /** True if every side is a whole number of pixels (texture and geometry line up exactly). */
    public boolean wholeSize() {
        int[] s = uvSize();
        for (int i = 0; i < 3; i++) {
            if (Math.abs(size[i] - s[i]) > 1e-4) return false;
        }
        return true;
    }

    /**
     * Texture coordinates of the 4 corners of a per-face rectangle, after its rotation, exactly as Blockbench
     * assigns them: {top-left, top-right, bottom-left, bottom-right} of the face as Blockbench shows it, each {u, v}.
     */
    public static double[][] corners(double[] face) {
        double[][] m = {{face[0], face[1]}, {face[2], face[1]}, {face[0], face[3]}, {face[2], face[3]}};
        for (int r = (int) face[4]; r > 0; r -= 90) { // same loop as Blockbench's cube UV update
            double[] a = m[0];
            m[0] = m[2];
            m[2] = m[3];
            m[3] = m[1];
            m[1] = a;
        }
        return m;
    }
}
