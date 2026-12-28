package com.heytozzz.htzcosmetics.tools;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;
import com.heytozzz.htzcosmetics.core.json.StrictJsonParser;
import com.heytozzz.htzcosmetics.core.manifest.TextureAnimation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Reads how an animated texture (frames stacked top to bottom) plays, like Minecraft does:
 * <ol>
 *   <li>a {@code .mcmeta} file next to it ({@code texture.png.mcmeta}, or the only {@code .mcmeta} in the folder):
 *   {@code {"animation": {"frametime": 2, "interpolate": true, "frames": [0, 1, {"index": 2, "time": 5}]}}};</li>
 *   <li>otherwise the texture's own animation settings in Blockbench (frame time, order, interpolation);</li>
 *   <li>otherwise every frame in order, one game tick each.</li>
 * </ol>
 */
final class TextureFrames {
    private TextureFrames() {
    }

    static TextureAnimation animation(String label, Path folder, boolean ownFile, Map<String, Object> blockbench,
                                      int width, int height, int frameHeight, List<String> warnings) throws IOException {
        int count = height / frameHeight;
        Path mcmeta = findMcmeta(label, folder, ownFile);
        try {
            if (mcmeta != null) return fromMcmeta(label, mcmeta, width, frameHeight, count);
            if (blockbench != null) return fromBlockbench(blockbench, frameHeight, count);
        } catch (ValidationException e) {
            throw new ToolException(label + ": texture animation: " + e.getMessage());
        }
        warnings.add(label + ": animated texture without a .mcmeta file: each of its " + count
            + " frames lasts 1 tick");
        return build(frameHeight, count, sequence(count), 1, null, false);
    }

    private static Path findMcmeta(String label, Path folder, boolean ownFile) throws IOException {
        for (String name : List.of("texture.png.mcmeta", "texture.mcmeta")) {
            Path p = folder.resolve(name);
            if (Files.isRegularFile(p)) return p;
        }
        List<Path> all;
        try (Stream<Path> files = Files.list(folder)) {
            all = files.filter(p -> p.getFileName().toString().endsWith(".mcmeta")).sorted().toList();
        }
        if (all.isEmpty()) return null;
        if (all.size() > 1) {
            throw new ToolException(label + ": several .mcmeta files; name the one for the texture texture.png.mcmeta");
        }
        return all.get(0);
    }

    private static TextureAnimation fromMcmeta(String label, Path file, int width, int frameHeight, int count)
        throws IOException, ValidationException {
        Map<String, Object> root = Json.asObject(StrictJsonParser.parse(Files.readAllBytes(file), 64 * 1024), ".mcmeta");
        if (!Json.has(root, "animation")) throw new ValidationException(file.getFileName() + " has no \"animation\" block");
        Map<String, Object> a = Json.object(root, "animation");
        if (Json.has(a, "height") && Json.integer(a, "height", 1, 100_000) != frameHeight) {
            throw new ValidationException("the .mcmeta says frames are " + Json.integer(a, "height", 1, 100_000)
                + " pixels tall, but the model's texture size makes them " + frameHeight);
        }
        if (Json.has(a, "width") && Json.integer(a, "width", 1, 100_000) != width) {
            throw new ValidationException("the .mcmeta frame width must be the texture's width (" + width + ")");
        }
        int frametime = (int) Math.round(Json.numberOr(a, "frametime", 1, Limits.MAX_FRAME_TICKS, 1));
        boolean interpolate = Json.boolOr(a, "interpolate", false);
        if (!Json.has(a, "frames")) return build(frameHeight, count, sequence(count), frametime, null, interpolate);
        List<Object> list = Json.array(a, "frames", Limits.MAX_TEXTURE_FRAMES);
        List<Integer> frames = new ArrayList<>();
        List<Integer> times = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?>) {
                Map<String, Object> f = Json.asObject(o, "frame");
                frames.add((int) Json.integer(f, "index", 0, count - 1));
                times.add(Json.has(f, "time") ? (int) Json.integer(f, "time", 1, Limits.MAX_FRAME_TICKS) : frametime);
            } else {
                frames.add((int) Json.asInteger(o, "frame", 0, count - 1));
                times.add(frametime);
            }
        }
        return build(frameHeight, count, frames, frametime, times, interpolate);
    }

    private static TextureAnimation fromBlockbench(Map<String, Object> t, int frameHeight, int count)
        throws ValidationException {
        int frametime = (int) Math.max(1, Math.min(Limits.MAX_FRAME_TICKS,
            Math.round(Json.numberOr(t, "frame_time", 0, 100_000, 1))));
        boolean interpolate = Json.boolOr(t, "frame_interpolate", false);
        String type = Json.has(t, "frame_order_type") ? Json.asString(t.get("frame_order_type"), "frame_order_type", 32)
            : "loop";
        List<Integer> frames = new ArrayList<>();
        switch (type) {
            case "backwards" -> {
                for (int i = count - 1; i >= 0; i--) frames.add(i);
            }
            case "back_and_forth" -> {
                for (int i = 0; i < count; i++) frames.add(i);
                for (int i = count - 2; i > 0; i--) frames.add(i);
            }
            case "custom" -> {
                String order = Json.has(t, "frame_order") ? Json.asString(t.get("frame_order"), "frame_order", 4096) : "";
                for (String part : order.trim().split("[\\s,]+")) {
                    if (part.isEmpty()) continue;
                    try {
                        int i = Integer.parseInt(part);
                        if (i < 0 || i >= count) throw new ValidationException("frame " + i + " does not exist");
                        frames.add(i);
                    } catch (NumberFormatException e) {
                        throw new ValidationException("custom frame order \"" + order + "\" is not a list of numbers");
                    }
                }
                if (frames.isEmpty()) frames = sequence(count);
            }
            default -> frames = sequence(count);
        }
        return build(frameHeight, count, frames, frametime, null, interpolate);
    }

    private static List<Integer> sequence(int count) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(i);
        return out;
    }

    private static TextureAnimation build(int frameHeight, int count, List<Integer> frames, int frametime,
                                          List<Integer> times, boolean interpolate) {
        if (frames.size() > Limits.MAX_TEXTURE_FRAMES) {
            throw new ToolException("animated texture: at most " + Limits.MAX_TEXTURE_FRAMES + " frames");
        }
        int[] f = new int[frames.size()];
        int[] t = new int[frames.size()];
        for (int i = 0; i < f.length; i++) {
            f[i] = frames.get(i);
            t[i] = times != null ? times.get(i) : frametime;
        }
        return new TextureAnimation(frameHeight, f, t, interpolate);
    }

    /** The manifest's {@code "textureAnimation"} block. */
    static Map<String, Object> json(TextureAnimation a) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("frameHeight", a.frameHeight());
        List<Object> frames = new ArrayList<>();
        for (int i = 0; i < a.frames().length; i++) frames.add(List.of(a.frames()[i], a.ticks()[i]));
        out.put("frames", frames);
        if (a.interpolate()) out.put("interpolate", true);
        return out;
    }
}
