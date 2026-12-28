package com.heytozzz.htzcosmetics.core.manifest;

import com.heytozzz.htzcosmetics.core.Limits;
import com.heytozzz.htzcosmetics.core.ValidationException;
import com.heytozzz.htzcosmetics.core.json.Json;

import java.util.List;
import java.util.Map;

/**
 * An animated texture (content format 5), like Minecraft's {@code .mcmeta} animations: the PNG holds the frames
 * stacked top to bottom, each {@code frameHeight} pixels tall, and they are shown in the order of {@code frames},
 * each for its own number of game ticks (20 per second). Every player sees the same frame at the same time.
 *
 * <pre>{@code "textureAnimation": { "frameHeight": 48, "frames": [[0, 7], [1, 7], [2, 7]], "interpolate": true }}</pre>
 *
 * @param frameHeight height of one frame in PNG pixels
 * @param frames      frame index of each step
 * @param ticks       how long each step lasts, in game ticks (at least 1)
 * @param interpolate blend smoothly into the next frame
 */
public record TextureAnimation(int frameHeight, int[] frames, int[] ticks, boolean interpolate) {
    /** Total length of one loop, in ticks. */
    public int length() {
        int sum = 0;
        for (int t : ticks) sum += t;
        return sum;
    }

    /** Number of frames a PNG of {@code height} pixels holds. */
    public int frameCount(int height) {
        return height / frameHeight;
    }

    /** Checks the animation against its PNG: whole frames, and every step names a frame that exists. */
    public void check(int imageHeight) throws ValidationException {
        if (imageHeight % frameHeight != 0) throw new ValidationException("texture height is not a whole number of frames");
        int count = frameCount(imageHeight);
        for (int f : frames) if (f >= count) throw new ValidationException("texture animation names a missing frame");
    }

    /**
     * What to show {@code time} ticks in (any value, it loops): {@code out[0]} = frame, {@code out[1]} = next frame;
     * returns how far into the blend towards the next frame (0 without interpolation).
     */
    public float sample(double time, int[] out) {
        int length = length();
        double t = ((time % length) + length) % length;
        for (int i = 0; i < frames.length; i++) {
            if (t < ticks[i] || i == frames.length - 1) {
                out[0] = frames[i];
                out[1] = frames[(i + 1) % frames.length];
                return interpolate ? (float) Math.min(1, t / ticks[i]) : 0;
            }
            t -= ticks[i];
        }
        out[0] = out[1] = frames[0];
        return 0;
    }

    public static TextureAnimation parse(Map<String, Object> obj) throws ValidationException {
        int frameHeight = (int) Json.integer(obj, "frameHeight", 1, Limits.MAX_TEXTURE_DIMENSION);
        List<Object> list = Json.array(obj, "frames", Limits.MAX_TEXTURE_FRAMES);
        if (list.isEmpty()) throw new ValidationException("texture animation without frames");
        int[] frames = new int[list.size()];
        int[] ticks = new int[list.size()];
        int maxFrame = Limits.MAX_TEXTURE_SHEET_HEIGHT / frameHeight - 1;
        for (int i = 0; i < frames.length; i++) {
            List<Object> step = Json.asArray(list.get(i), "frame");
            if (step.size() != 2) throw new ValidationException("a texture frame is [index, ticks]");
            frames[i] = (int) Json.asInteger(step.get(0), "frame index", 0, maxFrame);
            ticks[i] = (int) Json.asInteger(step.get(1), "frame ticks", 1, Limits.MAX_FRAME_TICKS);
        }
        return new TextureAnimation(frameHeight, frames, ticks, Json.boolOr(obj, "interpolate", false));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TextureAnimation a && a.frameHeight == frameHeight && a.interpolate == interpolate
            && java.util.Arrays.equals(a.frames, frames) && java.util.Arrays.equals(a.ticks, ticks);
    }

    @Override
    public int hashCode() {
        return java.util.Arrays.hashCode(frames) * 31 + java.util.Arrays.hashCode(ticks) + frameHeight;
    }
}
