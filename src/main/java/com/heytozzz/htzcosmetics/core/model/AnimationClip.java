package com.heytozzz.htzcosmetics.core.model;

import java.util.List;

/**
 * A purely declarative animation: keyframes per bone, nothing is ever evaluated as code.
 *
 * @param trigger when it plays
 * @param length  length in seconds
 * @param loop    what happens when it reaches the end
 * @param tracks  animated bones (bones without a track keep their rest pose)
 * @param player  animated parts of the player's own body (empty for most cosmetics)
 * @param rig     how the model arranges the player's body (pivots, parts carrying others), or null for Minecraft's
 * @param react   how the player also turns with the direction they move in (emotes only)
 */
public record AnimationClip(Trigger trigger, float length, Loop loop, List<BoneTrack> tracks, List<PlayerTrack> player,
                            PlayerRig rig, React react) {
    /** A clip that does not react to the direction of movement. */
    public AnimationClip(Trigger trigger, float length, Loop loop, List<BoneTrack> tracks, List<PlayerTrack> player,
                         PlayerRig rig) {
        this(trigger, length, loop, tracks, player, rig, React.NONE);
    }

    /** A looping clip (the default before loop modes existed). */
    public AnimationClip(Trigger trigger, float length, List<BoneTrack> tracks) {
        this(trigger, length, Loop.LOOP, tracks, List.of(), null);
    }

    /** A clip that does not move the player. */
    public AnimationClip(Trigger trigger, float length, Loop loop, List<BoneTrack> tracks) {
        this(trigger, length, loop, tracks, List.of(), null);
    }

    /** A clip that moves the player's body as Minecraft arranges it. */
    public AnimationClip(Trigger trigger, float length, Loop loop, List<BoneTrack> tracks, List<PlayerTrack> player) {
        this(trigger, length, loop, tracks, player, null);
    }

    /**
     * When a clip plays. A situation without its own clip uses its fallback (SPRINT uses WALK), and in the end IDLE;
     * without IDLE the cosmetic stays in its rest pose. EMOTE is the main clip of an emote (played from the wheel); an
     * emote that also has clips for moving goes on while the player moves (see {@link #goesOnMoving}).
     */
    public enum Trigger {
        IDLE(null), WALK(IDLE), SNEAK(IDLE), SPRINT(WALK), JUMP(IDLE), GLIDE(IDLE), SWIM(IDLE), FLY(IDLE), RIDE(IDLE),
        EMOTE(null);

        private final Trigger fallback;

        Trigger(Trigger fallback) {
            this.fallback = fallback;
        }

        /** The clip to try when this one is missing (null after IDLE). */
        public Trigger fallback() {
            return fallback;
        }
    }

    /**
     * True if an emote with these clips goes on while the player walks, jumps, flies...: it has a clip for at least one
     * of those. An emote with only its EMOTE clip ends when the player moves.
     */
    public static boolean goesOnMoving(List<AnimationClip> clips) {
        for (AnimationClip c : clips) {
            if (c.trigger() != Trigger.EMOTE && c.trigger() != Trigger.IDLE) return true;
        }
        return false;
    }

    /**
     * The clip an emote plays while the player does {@code motion}: that situation's own (sprint may use walk), else
     * the EMOTE clip. Null if these are not an emote's clips.
     */
    public static AnimationClip emoteClip(List<AnimationClip> clips, Trigger motion) {
        for (Trigger t = motion; t != null && t != Trigger.IDLE; t = t.fallback()) {
            for (AnimationClip c : clips) {
                if (c.trigger() == t) return c;
            }
        }
        for (AnimationClip c : clips) {
            if (c.trigger() == Trigger.EMOTE) return c;
        }
        return null;
    }

    /** How an emote's clip follows the direction the player moves in (see {@link Reaction}). */
    public enum React {
        NONE,
        /** Leans towards where the player goes: forwards, backwards or sideways (a tornado). */
        LEAN,
        /** Points up or down while the player rises or falls, and banks sideways (a plane). */
        AIM,
        /** Faces where the player goes; going backwards plays the clip in reverse (a rolling ball). */
        TURN
    }

    /** Blockbench's loop modes. */
    public enum Loop {
        /** Starts over at the end. */
        LOOP,
        /** Plays once, then the bones go back to their rest pose. */
        ONCE,
        /** Plays once and stays on the last frame. */
        HOLD
    }

    /**
     * The time to sample after {@code elapsed} seconds of playing, or a negative number when the clip is over
     * (ONCE) and the rest pose shows.
     */
    public float sampleTime(float elapsed) {
        if (elapsed < 0) elapsed = 0;
        return switch (loop) {
            case LOOP -> elapsed % length;
            case ONCE -> elapsed < length ? elapsed : -1;
            case HOLD -> Math.min(elapsed, length);
        };
    }

    /** Same as {@link #sampleTime}, for a clock that may also run backwards (then a loop goes on from its end). */
    public float sampleSigned(float elapsed) {
        if (loop != Loop.LOOP || elapsed >= 0) return sampleTime(elapsed);
        float t = elapsed % length;
        return t < 0 ? t + length : t;
    }

    /**
     * Keyframed offsets for one bone, added on top of its rest pose. Any channel may be null.
     *
     * @param rotation degrees around X, Y, Z (added)
     * @param position model pixels (added)
     * @param scale    multipliers (1 = unchanged)
     */
    public record BoneTrack(int boneIndex, Channel rotation, Channel position, Channel scale) {
    }

    /** Keyframed offsets for one part of the player's body, same units as {@link BoneTrack}. */
    public record PlayerTrack(PlayerPart part, Channel rotation, Channel position, Channel scale) {
    }
}
