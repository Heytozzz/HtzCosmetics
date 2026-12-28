package com.heytozzz.htzcosmetics.core.model;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;

import java.util.Map;

/**
 * How the player's body is arranged in a model's animations, when it differs from Minecraft's: where each part turns
 * (its pivot) and which part carries it (e.g. the head and arms inside the body, so bending the body moves them too).
 *
 * <pre>{@code
 * "playerRig": {
 *   "body": { "pivot": [0, 12, 0] },                      (turns at the waist instead of the neck)
 *   "head": { "pivot": [0, 0, 0], "parent": "body" },
 *   "root": { "pivot": [0, 24, 0] }
 * }
 * }</pre>
 * Pivots are model pixels in Minecraft's model space (the neck at 0, the feet at Y = 24). A part without an entry
 * keeps Minecraft's pivot and no parent. Older builds ignore this block.
 *
 * @param pivots  per {@link PlayerPart} ordinal: the pivot, or null for Minecraft's own
 * @param parents per ordinal: the parent's ordinal, or -1 (ROOT never needs to be named: it carries everything)
 */
public record PlayerRig(float[][] pivots, int[] parents) {
    private static final double MAX_PIVOT = 2 * Limits.MAX_COORDINATE;

    public static PlayerRig parse(Map<String, Object> obj) throws ValidationException {
        int n = PlayerPart.values().length;
        float[][] pivots = new float[n][];
        int[] parents = new int[n];
        java.util.Arrays.fill(parents, -1);
        for (Map.Entry<String, Object> e : obj.entrySet()) {
            PlayerPart part = PlayerPart.byKey(e.getKey());
            if (part == null) continue; // a part from a newer format version
            Map<String, Object> joint = Json.asObject(e.getValue(), "player joint");
            if (Json.has(joint, "pivot")) {
                double[] p = Json.numbers(joint, "pivot", 3, -MAX_PIVOT, MAX_PIVOT, null);
                pivots[part.ordinal()] = new float[]{(float) p[0], (float) p[1], (float) p[2]};
            }
            if (Json.has(joint, "parent")) {
                PlayerPart parent = PlayerPart.byKey(Json.string(joint, "parent", 16));
                if (parent == null) throw new ValidationException("unknown player parent");
                if (part == PlayerPart.ROOT) throw new ValidationException("the root has no parent");
                if (parent != PlayerPart.ROOT) parents[part.ordinal()] = parent.ordinal();
            }
        }
        // No loops: following the parents from any part must end within a few steps.
        for (int i = 0; i < n; i++) {
            int p = i;
            for (int steps = 0; p >= 0; steps++) {
                if (steps > n) throw new ValidationException("player parts carry each other in a loop");
                p = parents[p];
            }
        }
        return new PlayerRig(pivots, parents);
    }
}
