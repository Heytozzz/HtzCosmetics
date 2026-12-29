package com.heytozzz.htzcosmetics.core.model;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * The glow around the visible pixels of one textured rectangle, as flat quads in that rectangle's plane.
 *
 * <p>Many cubes have see-through pixels that give them another shape (a feathered wing, a torn cape). Their glow must
 * follow that shape, not the cube. Every corner of the quads carries how far the nearest visible pixel is, sideways
 * and up or down, as coordinates of the round soft glow texture: 0.5 = touching it, 1 = as far as the glow reaches.
 * A fully visible rectangle gives the classic nine-slice frame.
 */
public final class GlowMesh {
    /** Floats per quad: a0, b0, a1, b1, then (u, v) of the corners (a0,b0), (a0,b1), (a1,b1), (a1,b0). */
    public static final int QUAD_FLOATS = 12;
    private static final float EPS = 1e-4F;
    /** Shapes with more outline positions than this per direction use whole pixels instead of exact glow borders. */
    private static final int SIMPLE_EDGES = 4;

    private GlowMesh() {
    }

    /**
     * @param visible which pixels show, row by row ({@code nx} per row)
     * @param lenA    size of the rectangle along a row
     * @param lenB    size of the rectangle across the rows
     * @param width   how far the glow reaches, in the same unit
     * @return quads ({@link #QUAD_FLOATS} each) around the visible pixels, never over them
     */
    public static float[] build(boolean[] visible, int nx, int ny, float lenA, float lenB, float width) {
        float cellA = lenA / nx;
        float cellB = lenB / ny;
        float[] as = lines(edges(visible, nx, ny, true), nx, cellA, width);
        float[] bs = lines(edges(visible, nx, ny, false), ny, cellB, width);
        int cols = as.length - 1;
        int rows = bs.length - 1;
        if (cols < 1 || rows < 1) return new float[0];

        float[] u = new float[as.length * bs.length];
        float[] v = new float[u.length];
        for (int y = 0; y < bs.length; y++) {
            for (int x = 0; x < as.length; x++) {
                nearest(visible, nx, ny, cellA, cellB, as[x], bs[y], width, u, v, y * as.length + x);
            }
        }

        // Neighbouring cells whose values change evenly become one quad: first along the row...
        List<int[]> open = new ArrayList<>(); // runs of the previous row: x0, x1, y0
        List<float[]> quads = new ArrayList<>();
        for (int y = 0; y <= rows; y++) {
            List<int[]> runs = new ArrayList<>();
            if (y < rows) {
                for (int x = 0; x < cols; x++) {
                    if (!glows(visible, nx, ny, cellA, cellB, as, bs, u, v, x, y)) continue;
                    int[] last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
                    if (last != null && last[1] == x && evenAcross(as, u, v, as.length, last[0], x, y)) last[1] = x + 1;
                    else runs.add(new int[]{x, x + 1, y});
                }
            }
            // ...then the same run of consecutive rows.
            List<int[]> next = new ArrayList<>();
            for (int[] run : runs) {
                int[] above = null;
                for (int[] o : open) if (o[0] == run[0] && o[1] == run[1]) above = o;
                if (above != null && evenDown(bs, u, v, as.length, run[0], run[1], above[2], y)) {
                    run[2] = above[2];
                    open.remove(above);
                }
                next.add(run);
            }
            for (int[] o : open) quads.add(quad(as, bs, u, v, o[0], o[1], o[2], y));
            open = next;
        }

        float[] out = new float[quads.size() * QUAD_FLOATS];
        for (int i = 0; i < quads.size(); i++) System.arraycopy(quads.get(i), 0, out, i * QUAD_FLOATS, QUAD_FLOATS);
        return out;
    }

    private static boolean at(boolean[] visible, int nx, int ny, int x, int y) {
        return x >= 0 && y >= 0 && x < nx && y < ny && visible[y * nx + x];
    }

    /** Pixel borders where something visible starts or ends, along the rows or across them. */
    private static TreeSet<Integer> edges(boolean[] visible, int nx, int ny, boolean alongRow) {
        TreeSet<Integer> out = new TreeSet<>();
        int n = alongRow ? nx : ny;
        int m = alongRow ? ny : nx;
        for (int i = 0; i <= n; i++) {
            for (int j = 0; j < m; j++) {
                boolean before = alongRow ? at(visible, nx, ny, i - 1, j) : at(visible, nx, ny, j, i - 1);
                boolean after = alongRow ? at(visible, nx, ny, i, j) : at(visible, nx, ny, j, i);
                if (before != after) {
                    out.add(i);
                    break;
                }
            }
        }
        return out;
    }

    /** The grid lines in one direction. */
    private static float[] lines(TreeSet<Integer> edges, int n, float cell, float width) {
        if (edges.isEmpty()) return new float[0];
        List<Float> raw = new ArrayList<>();
        int first = edges.first();
        int last = edges.last();
        raw.add(first * cell - width);
        raw.add(last * cell + width);
        if (edges.size() <= SIMPLE_EDGES) {
            Integer before = null;
            for (int e : edges) {
                raw.add(e * cell);
                if (before != null) {
                    float gap = (e - before) * cell;
                    if (gap < 2 * width) raw.add((e + before) * cell / 2); // halfway: where both sides are as near
                    else {
                        raw.add(before * cell + width);
                        raw.add(e * cell - width);
                    }
                }
                before = e;
            }
        } else {
            for (int i = first; i <= last; i++) raw.add(i * cell);
            for (float d = cell; d < width - cell * 0.25F; d += cell) {
                raw.add(first * cell - d);
                raw.add(last * cell + d);
            }
        }
        raw.sort(null);
        List<Float> out = new ArrayList<>();
        for (float f : raw) {
            if (out.isEmpty() || f - out.get(out.size() - 1) > EPS * cell) out.add(f);
        }
        float[] result = new float[out.size()];
        for (int i = 0; i < result.length; i++) result[i] = out.get(i);
        return result;
    }

    /** Texture coordinates for the point (a, b): the distances to the nearest visible pixel. */
    private static void nearest(boolean[] visible, int nx, int ny, float cellA, float cellB, float a, float b,
                                float width, float[] u, float[] v, int index) {
        int x0 = Math.max(0, (int) Math.floor((a - width) / cellA) - 1);
        int x1 = Math.min(nx - 1, (int) Math.ceil((a + width) / cellA));
        int y0 = Math.max(0, (int) Math.floor((b - width) / cellB) - 1);
        int y1 = Math.min(ny - 1, (int) Math.ceil((b + width) / cellB));
        float best = Float.MAX_VALUE;
        float bestA = width;
        float bestB = width;
        for (int y = y0; y <= y1; y++) {
            float db = Math.max(0, Math.max(y * cellB - b, b - (y + 1) * cellB));
            for (int x = x0; x <= x1; x++) {
                if (!visible[y * nx + x]) continue;
                float da = Math.max(0, Math.max(x * cellA - a, a - (x + 1) * cellA));
                float d = da * da + db * db;
                if (d < best - EPS * EPS) {
                    best = d;
                    bestA = da;
                    bestB = db;
                }
            }
        }
        u[index] = 0.5F + 0.5F * Math.min(1, bestA / width);
        v[index] = 0.5F + 0.5F * Math.min(1, bestB / width);
    }

    /** False for cells over visible pixels and for cells out of the glow's reach. */
    private static boolean glows(boolean[] visible, int nx, int ny, float cellA, float cellB, float[] as, float[] bs,
                                 float[] u, float[] v, int x, int y) {
        int px = (int) Math.floor((as[x] + as[x + 1]) / 2 / cellA);
        int py = (int) Math.floor((bs[y] + bs[y + 1]) / 2 / cellB);
        if (at(visible, nx, ny, px, py)) return false;
        for (int corner = 0; corner < 4; corner++) {
            int i = (y + (corner >> 1)) * as.length + x + (corner & 1);
            float du = u[i] * 2 - 1;
            float dv = v[i] * 2 - 1;
            if (du * du + dv * dv < 1 - EPS) return true;
        }
        return false;
    }

    /** The values go on changing evenly when the run starting at column {@code from} takes in column {@code x}. */
    private static boolean evenAcross(float[] as, float[] u, float[] v, int stride, int from, int x, int y) {
        for (int row = y; row <= y + 1; row++) {
            int o = row * stride;
            if (!even(as[from], as[x], as[x + 1], u[o + from], u[o + x], u[o + x + 1])
                || !even(as[from], as[x], as[x + 1], v[o + from], v[o + x], v[o + x + 1])) return false;
        }
        return true;
    }

    private static boolean evenDown(float[] bs, float[] u, float[] v, int stride, int x0, int x1, int from, int y) {
        for (int x : new int[]{x0, x1}) {
            int i = from * stride + x;
            int j = y * stride + x;
            int k = j + stride;
            if (!even(bs[from], bs[y], bs[y + 1], u[i], u[j], u[k]) || !even(bs[from], bs[y], bs[y + 1], v[i], v[j], v[k])) {
                return false;
            }
        }
        return true;
    }

    private static boolean even(float p0, float p1, float p2, float f0, float f1, float f2) {
        return Math.abs(f0 + (f2 - f0) * (p1 - p0) / (p2 - p0) - f1) < 1e-3F;
    }

    private static float[] quad(float[] as, float[] bs, float[] u, float[] v, int x0, int x1, int y0, int y1) {
        int s = as.length;
        int a = y0 * s + x0;
        int b = y1 * s + x0;
        int c = y1 * s + x1;
        int d = y0 * s + x1;
        return new float[]{as[x0], bs[y0], as[x1], bs[y1], u[a], v[a], u[b], v[b], u[c], v[c], u[d], v[d]};
    }
}
