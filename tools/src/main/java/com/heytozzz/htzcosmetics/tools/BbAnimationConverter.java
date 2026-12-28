package com.heytozzz.htzcosmetics.tools;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Converts Blockbench animations into our plain keyframe format.
 *
 * <ul>
 *   <li>Only animations named after a situation are used: {@code idle}, {@code walk}, {@code sneak} ({@code crouch}),
 *       {@code sprint} ({@code run}), {@code jump} ({@code fall}), {@code glide} ({@code elytra}), {@code swim},
 *       {@code fly} and {@code ride}; a prefix such as {@code animation.model.} is fine. Others are skipped with a
 *       warning. A situation without its own animation uses idle (sprint uses walk first).</li>
 *   <li>Loop mode is kept: loop, play once (then the rest pose) or hold on last frame.</li>
 *   <li>Every keyframe value must be a plain number. Molang expressions ({@code math.sin(...)}, {@code query.*} ...)
 *       stop the build with a clear message: they would be code, and the mod never runs code from downloads.</li>
 *   <li>Coordinates are converted the same way as the model (x and y flipped for rotation and position).</li>
 *   <li>Interpolation: linear, step, catmullrom (smooth). Bezier becomes linear (warning).</li>
 * </ul>
 */
final class BbAnimationConverter {
    /** The animation names that are used, in the order shown in messages. */
    static final List<String> TRIGGER_NAMES = List.of("idle", "walk", "sneak", "sprint", "jump", "glide", "swim", "fly", "ride");
    private static final Pattern PLAIN_NUMBER = Pattern.compile("\\s*-?(\\d+(\\.\\d*)?|\\.\\d+)\\s*");

    private BbAnimationConverter() {
    }

    /** Old entry point: no player groups, not an emote. */
    static List<Object> convert(Map<String, Object> root, Map<String, String> boneByGroupUuid, String label,
                                List<String> warnings) throws ValidationException {
        return convert(root, boneByGroupUuid, Map.of(), false, label, warnings);
    }

    /**
     * @param playerPartByGroupUuid groups that stand for the player's body: their keyframes go to the clip's
     *                              {@code "player"} block
     * @param emote                 an emote: its animation (named "emote", or else the first one) becomes the
     *                              "emote" clip; others are kept only if named after something the player does
     *                              while moving (walk, jump, fly...), which makes the emote go on while moving
     */
    static List<Object> convert(Map<String, Object> root, Map<String, String> boneByGroupUuid,
                                Map<String, String> playerPartByGroupUuid, boolean emote, String label,
                                List<String> warnings) throws ValidationException {
        List<Object> out = new ArrayList<>();
        if (!Json.has(root, "animations")) {
            if (emote) throw new ToolException(label + ": an emote needs an animation (Animate tab)");
            return out;
        }
        Map<String, Boolean> usedTriggers = new HashMap<>();
        List<Object> all = Json.asArray(root.get("animations"), "animations");
        int emoteIndex = 0;
        if (emote) {
            for (int i = 0; i < all.size(); i++) {
                Map<String, Object> anim = Json.asObject(all.get(i), "animation");
                String n = Json.has(anim, "name") ? Json.asString(anim.get("name"), "name", 256) : "";
                if ("emote".equals(trigger(n))) {
                    emoteIndex = i;
                    break;
                }
            }
        }

        for (int index = 0; index < all.size(); index++) {
            Map<String, Object> anim = Json.asObject(all.get(index), "animation");
            String name = Json.has(anim, "name") ? Json.asString(anim.get("name"), "name", 256) : "";
            String trigger = emote && index == emoteIndex ? "emote" : trigger(name);
            if (emote && index != emoteIndex && (trigger == null || trigger.equals("emote") || trigger.equals("idle"))) {
                warnings.add("animation '" + name + "' skipped: an emote plays the one named emote, and optionally "
                    + "walk, sneak, sprint, jump, glide, swim, fly or ride while the player does that");
                continue;
            }
            if ("emote".equals(trigger) && !emote) trigger = null; // only emotes have an "emote" clip
            if (trigger == null) {
                warnings.add("animation '" + name + "' skipped: name it " + String.join(", ", TRIGGER_NAMES)
                    + " to use it");
                continue;
            }
            if (usedTriggers.put(trigger, true) != null) {
                throw new ToolException(label + ": two animations are both '" + trigger + "'");
            }
            String loop = Json.has(anim, "loop") ? Json.asString(anim.get("loop"), "loop", 16) : "loop";
            if (!List.of("loop", "once", "hold").contains(loop)) {
                warnings.add("animation '" + name + "' has an unknown loop mode '" + loop + "'; it will loop");
                loop = "loop";
            }

            Map<String, Object> bones = new LinkedHashMap<>();
            Map<String, Object> player = new LinkedHashMap<>();
            double maxTime = 0;
            Map<String, Object> animators = Json.has(anim, "animators") ? Json.object(anim, "animators") : Map.of();
            for (Map.Entry<String, Object> e : animators.entrySet()) {
                Map<String, Object> animator = Json.asObject(e.getValue(), "animator");
                String type = Json.has(animator, "type") ? Json.asString(animator.get("type"), "type", 32) : "bone";
                if (!type.equals("bone")) {
                    warnings.add("animation '" + name + "': " + type + " tracks (sounds, particles...) are ignored");
                    continue;
                }
                String bone = boneByGroupUuid.get(e.getKey());
                String playerPart = playerPartByGroupUuid.get(e.getKey());
                if (bone == null && playerPart == null) continue; // animator for a hidden/removed group
                Map<String, Object> channels = new LinkedHashMap<>();
                for (String channel : List.of("rotation", "position", "scale")) {
                    ChannelResult c = channel(animator, channel, label, name, warnings);
                    if (c == null) continue;
                    channels.put(channel, c.json());
                    maxTime = Math.max(maxTime, c.lastTime());
                }
                if (channels.isEmpty()) continue;
                if (bone != null) bones.put(bone, channels);
                else player.put(playerPart, channels);
            }
            if (bones.isEmpty() && player.isEmpty()) {
                warnings.add("animation '" + name + "' has no keyframes on visible groups; skipped");
                continue;
            }
            double length = Json.has(anim, "length") ? Json.asNumber(anim.get("length"), "length", 0, 1e6) : 0;
            if (length < maxTime) length = maxTime;
            length = Math.max(Limits.MIN_ANIMATION_LENGTH, length);
            if (length > Limits.MAX_ANIMATION_LENGTH) {
                throw new ToolException(label + ": animation '" + name + "' is longer than "
                    + (int) Limits.MAX_ANIMATION_LENGTH + " seconds");
            }
            Map<String, Object> clip = new LinkedHashMap<>();
            clip.put("trigger", trigger);
            clip.put("length", length);
            if (!loop.equals("loop")) clip.put("loop", loop); // older mod builds ignore it and loop
            clip.put("bones", bones); // always written: older mod builds need it, even empty
            if (!player.isEmpty()) clip.put("player", player); // older mod builds ignore it
            String react = reaction(name);
            if (react != null && !emote) {
                warnings.add("animation '" + name + "': only emotes react to the direction (+" + react + " ignored)");
            } else if (react != null && REACTIONS.contains(react)) {
                clip.put("react", react); // older mod builds ignore it
            } else if (react != null) {
                warnings.add("animation '" + name + "': unknown reaction '+" + react + "'; use +"
                    + String.join(", +", REACTIONS));
            }
            out.add(clip);
        }
        return out;
    }

    private record ChannelResult(Map<String, Object> json, double lastTime) {
    }

    private static ChannelResult channel(Map<String, Object> animator, String channel, String label, String anim,
                                         List<String> warnings) throws ValidationException {
        if (!Json.has(animator, "keyframes")) return null;
        TreeMap<Double, double[]> frames = new TreeMap<>();
        Map<String, Integer> interpolationVotes = new HashMap<>();
        for (Object k : Json.asArray(animator.get("keyframes"), "keyframes")) {
            Map<String, Object> kf = Json.asObject(k, "keyframe");
            if (!Json.has(kf, "channel") || !Json.asString(kf.get("channel"), "channel", 32).equals(channel)) continue;
            double time = Json.asNumber(kf.get("time"), "time", 0, 1e6);
            List<Object> points = Json.asArray(kf.get("data_points"), "data_points");
            if (points.isEmpty()) continue;
            // With two points (pre/post), Blockbench shows the second one from this keyframe on.
            Map<String, Object> p = Json.asObject(points.get(points.size() - 1), "data point");
            double x = number(p.get("x"), label, anim, channel);
            double y = number(p.get("y"), label, anim, channel);
            double z = number(p.get("z"), label, anim, channel);
            double[] v = switch (channel) {
                case "rotation", "position" -> new double[]{-x, -y, z}; // Blockbench -> Minecraft model space
                default -> new double[]{x, y, z};
            };
            frames.put(time, v);
            String interp = Json.has(kf, "interpolation") ? Json.asString(kf.get("interpolation"), "interpolation", 32) : "linear";
            interpolationVotes.merge(interp, 1, Integer::sum);
        }
        if (frames.isEmpty()) return null;
        if (frames.size() > Limits.MAX_KEYFRAMES_PER_CHANNEL) {
            throw new ToolException(label + ": animation '" + anim + "' has more than "
                + Limits.MAX_KEYFRAMES_PER_CHANNEL + " " + channel + " keyframes on one group");
        }
        String interpolation = "linear";
        int best = -1;
        for (Map.Entry<String, Integer> v : interpolationVotes.entrySet()) {
            if (v.getValue() > best) {
                best = v.getValue();
                interpolation = v.getKey();
            }
        }
        if (interpolationVotes.size() > 1) {
            warnings.add("animation '" + anim + "': mixed interpolation on one channel; using " + interpolation);
        }
        String ours = switch (interpolation) {
            case "step" -> "step";
            case "catmullrom" -> "smooth";
            case "linear" -> "linear";
            default -> {
                warnings.add("animation '" + anim + "': '" + interpolation + "' interpolation becomes linear");
                yield "linear";
            }
        };
        List<Object> keyframes = new ArrayList<>();
        for (Map.Entry<Double, double[]> f : frames.entrySet()) {
            keyframes.add(List.of(f.getKey(), f.getValue()[0], f.getValue()[1], f.getValue()[2]));
        }
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("interpolation", ours);
        json.put("keyframes", keyframes);
        return new ChannelResult(json, frames.lastKey());
    }

    /** A keyframe value must be a number, or a string that is just a number. Anything else is Molang: rejected. */
    private static double number(Object value, String label, String anim, String channel) {
        if (value instanceof Double d) return d;
        if (value instanceof String s && PLAIN_NUMBER.matcher(s).matches()) {
            double d = Double.parseDouble(s.trim());
            if (Double.isFinite(d)) return d;
        }
        String shown = String.valueOf(value);
        if (shown.length() > 40) shown = shown.substring(0, 40) + "...";
        throw new ToolException(label + ": animation '" + anim + "' (" + channel + ") uses the expression \""
            + shown + "\". Only plain numbers are allowed (no Molang): bake it into keyframes in Blockbench.");
    }

    /** Reactions to the direction the player moves in, written after the name: "fly+aim". */
    private static final List<String> REACTIONS = List.of("lean", "aim", "turn");

    /** What follows the "+" in an animation's name, or null. */
    private static String reaction(String name) {
        int plus = name.indexOf('+');
        return plus < 0 ? null : name.substring(plus + 1).trim().toLowerCase(Locale.ROOT);
    }

    private static String trigger(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        int plus = n.indexOf('+');
        if (plus >= 0) n = n.substring(0, plus);
        int dot = n.lastIndexOf('.');
        if (dot >= 0) n = n.substring(dot + 1);
        return switch (n.trim()) {
            case "idle" -> "idle";
            case "walk", "walking" -> "walk";
            case "sneak", "sneaking", "crouch", "crouching" -> "sneak";
            case "sprint", "sprinting", "run", "running" -> "sprint";
            case "jump", "jumping", "fall", "falling" -> "jump";
            case "glide", "gliding", "elytra" -> "glide";
            case "swim", "swimming" -> "swim";
            case "fly", "flying" -> "fly";
            case "ride", "riding" -> "ride";
            case "emote" -> "emote";
            default -> null;
        };
    }
}
