package com.heytozzz.htzcosmetics.core;

/** Hard limits for every piece of downloaded data. Anything above them is rejected. */
public final class Limits {
    // --- Files ---
    public static final int MAX_MANIFEST_BYTES = 512 * 1024;
    public static final int MAX_SIGNATURE_FILE_BYTES = 256;
    public static final int MAX_MODEL_BYTES = 128 * 1024;
    public static final int MAX_TEXTURE_BYTES = 256 * 1024;

    // --- JSON structure ---
    public static final int MAX_JSON_DEPTH = 32;
    public static final int MAX_JSON_STRING_LENGTH = 256;
    public static final int MAX_JSON_CONTAINER_ENTRIES = 4096;
    public static final int MAX_JSON_TOTAL_VALUES = 100_000;

    // --- Manifest ---
    public static final int MAX_COSMETICS = 2000;
    public static final int MAX_NAME_LENGTH = 48;
    public static final int MAX_NAME_LANGUAGES = 16;

    // --- Textures ---
    public static final int MAX_TEXTURE_DIMENSION = 256;
    public static final int MAX_PNG_CHUNKS = 1024;
    /** Animated textures: frames stacked top to bottom (like Minecraft's), each at most 256 x 256. */
    public static final int MAX_ANIMATED_TEXTURE_BYTES = 1024 * 1024;
    public static final int MAX_TEXTURE_SHEET_HEIGHT = 4096;
    public static final int MAX_TEXTURE_FRAMES = 256; // entries in the frame order
    public static final int MAX_FRAME_TICKS = 1200;

    // --- Models (units = model pixels; a player head is 8 pixels wide) ---
    public static final int MAX_BONES = 32;
    public static final int MAX_CUBES = 256;
    public static final double MAX_COORDINATE = 32.0;
    public static final double MAX_CUBE_SIZE = 32.0;
    public static final double MAX_INFLATE = 4.0;
    public static final double MAX_ROTATION_DEGREES = 360.0;

    // --- Animations (declarative keyframes only; seconds, degrees, model pixels) ---
    public static final int MAX_ANIMATIONS = 12;
    public static final int MAX_KEYFRAMES_PER_CHANNEL = 64;
    public static final int MAX_TOTAL_KEYFRAMES = 4096;
    public static final double MIN_ANIMATION_LENGTH = 0.05;
    public static final double MAX_ANIMATION_LENGTH = 60.0;
    public static final double MAX_ANIMATION_ROTATION = 720.0;
    public static final double MAX_ANIMATION_OFFSET = 32.0;
    public static final double MAX_ANIMATION_SCALE = 4.0;

    // --- Emotes ---
    /** Emotes on one page of the emote wheel. */
    public static final int EMOTE_SLOTS = 8;
    public static final int EMOTE_PAGES = 5;
    /** Slots of the whole wheel, page after page. */
    public static final int EMOTE_WHEEL = EMOTE_SLOTS * EMOTE_PAGES;

    private Limits() {
    }
}
