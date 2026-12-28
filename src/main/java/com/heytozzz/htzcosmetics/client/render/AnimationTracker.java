package com.heytozzz.htzcosmetics.client.render;

import com.heytozzz.htzcosmetics.core.model.AnimationClip;
import com.heytozzz.htzcosmetics.core.model.Reaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Per-player animation clocks: for each worn cosmetic, which clip plays and since when, so a clip starts from its first
 * frame when the player starts doing something (needed for "once" and "hold" clips: a jump plays from the take-off).
 *
 * <p>Render thread only. Kept per entity in a weak map, so it goes away with the entity.
 */
public final class AnimationTracker {
    private static final Map<LivingEntity, AnimationTracker> TRACKERS = new WeakHashMap<>();
    /** Walk speed (from the limb swing) above which a player counts as moving. */
    private static final float WALK_THRESHOLD = 0.1F;
    /** Ticks off the ground before a fall counts as a jump (so stepping down a stair or slab does not). */
    private static final int AIR_TICKS = 3;
    /** Upwards speed (blocks per tick) that means a real take-off, shown at once. */
    private static final double TAKE_OFF_SPEED = 0.05;

    private final Map<String, Playing> playing = new HashMap<>();
    private final PlayerPose pose = new PlayerPose();
    private int lastGroundTick;

    // The emote: when it started, the clip it plays now and since when, and the clip it is fading from.
    private long emoteStart;
    private AnimationClip emoteClip;
    private float emoteClock;
    private final Reaction reaction = new Reaction();
    private float reactHeight;
    private float emoteSeen;
    private AnimationClip fadeClip;
    private float fadeTime;
    private float fadeStart;

    /** {@code seen}: when it was last drawn, to notice when it stopped being drawn (first person, out of sight). */
    private record Playing(AnimationClip clip, float start, float seen) {
    }

    /** A clip not drawn for this long starts again from its first frame. */
    private static final float GAP_SECONDS = 0.25F;

    /** An emote fades in, and from one of its clips to the next, over this long. */
    private static final float FADE_SECONDS = 0.15F;

    private AnimationTracker() {
    }

    /**
     * Adds an emote to this player's pose, turned with the direction {@code entity} moves in if the clip asks for it.
     *
     * @param clip   the clip for what the player does now (see {@link com.heytozzz.htzcosmetics.client.Emotes#clip})
     * @param moving the emote goes on while moving: each clip starts from its first frame when it takes over
     * @return the seconds into {@code clip} to draw the emote's props at
     */
    public float playEmote(LivingEntity entity, com.heytozzz.htzcosmetics.client.Emotes.Playing playing,
                           AnimationClip clip, boolean moving, float now) {
        boolean unseen = now < emoteSeen || now - emoteSeen > GAP_SECONDS;
        if (emoteClip == null || emoteStart != playing.start() || unseen) {
            emoteStart = playing.start();
            emoteClip = clip;
            emoteClock = playing.seconds();
            fadeClip = null;
            fadeStart = now - emoteClock; // fades in only if it has just started
            reaction.reset();
        } else {
            float passed = now - emoteSeen;
            emoteClock += reaction.backwards() ? -passed : passed;
            react(entity, passed);
            if (emoteClip != clip) {
                fadeClip = emoteClip;
                fadeTime = emoteClip.sampleSigned(emoteClock);
                fadeStart = now;
                emoteClip = clip;
                emoteClock = 0;
            }
        }
        emoteSeen = now;
        // A plane turns around its middle; anything standing on the ground, around the feet.
        if (clip.react() != AnimationClip.React.NONE) reactHeight = clip.react() == AnimationClip.React.AIM ? 14 : 0;
        pose.react(reaction, reactHeight);
        float time = moving ? clip.sampleSigned(emoteClock) : clip.sampleTime(playing.seconds());
        float weight = Math.min(1, Math.max(0, (now - fadeStart) / FADE_SECONDS));
        weight = weight * weight * (3 - 2 * weight);
        pose.add(fadeClip, fadeTime, true, 1 - weight);
        pose.add(clip, time, true, weight);
        return time;
    }

    /** Follows the direction {@code entity} moves in, relative to its body. */
    private void react(LivingEntity entity, float seconds) {
        double dx = entity.getX() - entity.xo;
        double dy = entity.getY() - entity.yo;
        double dz = entity.getZ() - entity.zo;
        double yaw = Math.toRadians(entity.yBodyRot);
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        reaction.update(emoteClip.react(), (float) (dz * cos - dx * sin), (float) (dx * cos + dz * sin), (float) dy, seconds);
    }

    /** How animations move this player's body this frame (see {@link PlayerAnimator}). */
    public PlayerPose pose() {
        return pose;
    }

    /** The tracker of {@code entity} (created on first use). */
    public static AnimationTracker of(LivingEntity entity) {
        return TRACKERS.computeIfAbsent(entity, e -> new AnimationTracker());
    }

    /** What {@code entity} is doing, for choosing its cosmetics' animations. Called once per frame. */
    public static AnimationClip.Trigger motion(LivingEntity entity, float walkSpeed) {
        AnimationTracker tracker = of(entity);
        boolean grounded = entity.onGround() || entity.isInWater() || entity.isInLava() || entity.onClimbable();
        if (grounded) tracker.lastGroundTick = entity.tickCount;

        if (entity.isPassenger()) return AnimationClip.Trigger.RIDE;
        if (entity.isFallFlying()) return AnimationClip.Trigger.GLIDE;
        if (entity.isVisuallySwimming()) return AnimationClip.Trigger.SWIM;
        if (entity instanceof Player p && p.getAbilities().flying) return AnimationClip.Trigger.FLY;
        if (entity.isCrouching()) return AnimationClip.Trigger.SNEAK;
        boolean rising = entity.getY() - entity.yo > TAKE_OFF_SPEED;
        if (!grounded && (rising || entity.tickCount - tracker.lastGroundTick > AIR_TICKS)) {
            return AnimationClip.Trigger.JUMP;
        }
        if (walkSpeed > WALK_THRESHOLD) {
            return entity.isSprinting() ? AnimationClip.Trigger.SPRINT : AnimationClip.Trigger.WALK;
        }
        return AnimationClip.Trigger.IDLE;
    }

    /** True if {@code entity} stays where it is, standing or sneaking. */
    public static boolean still(LivingEntity entity, float walkSpeed) {
        AnimationClip.Trigger motion = motion(entity, walkSpeed);
        return motion == AnimationClip.Trigger.IDLE
            || motion == AnimationClip.Trigger.SNEAK && walkSpeed <= WALK_THRESHOLD;
    }

    /**
     * Seconds that cosmetic {@code id} has been playing {@code clip}, at time {@code now}. A clip starts from zero when
     * it was not the one playing last time (including after the rest pose, {@code clip == null}) or when it was not
     * drawn for a moment.
     */
    public float elapsed(String id, AnimationClip clip, float now) {
        if (clip == null) {
            playing.remove(id);
            return 0;
        }
        Playing p = playing.get(id);
        if (p == null || p.clip() != clip || now < p.seen() || now - p.seen() > GAP_SECONDS) {
            p = new Playing(clip, now, now);
        } else {
            p = new Playing(clip, p.start(), now);
        }
        playing.put(id, p);
        return now - p.start();
    }
}
