package com.heytozzz.htzcosmetics.core.model;

/**
 * How an emote turns the whole player with the direction they move in, eased from frame to frame. Speeds are in blocks
 * per tick, relative to the player's body; angles are in degrees.
 */
public final class Reaction {
    private static final float MAX_LEAN = 28;
    /** Degrees of lean per block per tick: walking leans about 22, sprinting reaches the maximum. */
    private static final float LEAN_PER_SPEED = 100;
    private static final float MAX_AIM = 60;
    private static final float MAX_BANK = 25;
    private static final float BANK_PER_SPEED = 70;
    /** Slower than this counts as standing still. */
    private static final float STILL = 0.03F;
    /** Rising straight up points as if also going forwards this fast, so small bobs do not tip the player over. */
    private static final float MIN_FORWARD = 0.15F;
    /** How quickly it follows a change of direction (per second). */
    private static final float EASE = 8;

    private float tiltForward;
    private float tiltLeft;
    private float yaw;
    private boolean backwards;

    /** Stands straight at once. */
    public void reset() {
        tiltForward = tiltLeft = yaw = 0;
        backwards = false;
    }

    /**
     * Moves on by {@code seconds}.
     *
     * @param forward speed towards where the body faces (negative: backwards)
     * @param left    speed towards the player's left
     * @param up      speed upwards
     */
    public void update(AnimationClip.React react, float forward, float left, float up, float seconds) {
        if (seconds <= 0) return;
        float speed = (float) Math.hypot(forward, left);
        float toForward = 0;
        float toLeft = 0;
        float toYaw = 0;
        switch (react) {
            case LEAN -> {
                if (speed > STILL) {
                    float angle = Math.min(MAX_LEAN, speed * LEAN_PER_SPEED);
                    toForward = angle * forward / speed;
                    toLeft = angle * left / speed;
                }
            }
            case AIM -> {
                if (Math.abs(up) > STILL) {
                    float pitch = (float) Math.toDegrees(Math.atan2(up, Math.max(speed, MIN_FORWARD)));
                    toForward = -clamp(pitch, MAX_AIM); // leaning back = the nose of a flying player goes up
                }
                toLeft = clamp(left * BANK_PER_SPEED, MAX_BANK);
            }
            case TURN -> {
                toYaw = yaw;
                if (speed > STILL) {
                    float heading = (float) Math.toDegrees(Math.atan2(left, forward));
                    // Some margin around straight sideways, so it does not flicker between both ways.
                    backwards = Math.abs(heading) > (backwards ? 80 : 100);
                    toYaw = backwards ? wrap(heading - 180) : heading;
                }
            }
            case NONE -> {
            }
        }
        if (react != AnimationClip.React.TURN) backwards = false;
        float k = 1 - (float) Math.exp(-seconds * EASE);
        tiltForward += (toForward - tiltForward) * k;
        tiltLeft += (toLeft - tiltLeft) * k;
        yaw = wrap(yaw + wrap(toYaw - yaw) * k);
    }

    private static float clamp(float value, float max) {
        return Math.max(-max, Math.min(max, value));
    }

    private static float wrap(float degrees) {
        return degrees - 360 * Math.round(degrees / 360);
    }

    /** Degrees the top of the player leans forwards (negative: backwards). */
    public float tiltForward() {
        return tiltForward;
    }

    /** Degrees the top of the player leans to their left. */
    public float tiltLeft() {
        return tiltLeft;
    }

    /** Degrees the player is turned to their left. */
    public float yaw() {
        return yaw;
    }

    /** True if the clip should run backwards. */
    public boolean backwards() {
        return backwards;
    }
}
