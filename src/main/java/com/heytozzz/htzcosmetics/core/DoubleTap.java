package com.heytozzz.htzcosmetics.core;

/**
 * Recognises a key tapped twice in a row: press, release, press, release, each part quick. It counts when the key is
 * let go for the second time, so pressing twice and holding does not count.
 */
public final class DoubleTap {
    /** A press longer than this is holding the key, not a tap. */
    private static final long MAX_TAP_MS = 300;
    /** At most this long between letting go of the first tap and the second press. */
    private static final long MAX_GAP_MS = 350;

    private boolean wasDown;
    private long pressedAt;
    private long tappedAt; // end of the first tap
    private boolean oneTap;
    private boolean second; // the press under way came soon enough after the first tap

    /** Call often (every tick) with the state of the key. @return true once, when the second tap ends */
    public boolean update(boolean down, long nowMs) {
        if (down == wasDown) return false;
        wasDown = down;
        if (down) {
            second = oneTap && nowMs - tappedAt <= MAX_GAP_MS;
            oneTap = false;
            pressedAt = nowMs;
            return false;
        }
        return tap(nowMs - pressedAt <= MAX_TAP_MS, nowMs);
    }

    /**
     * The same for a key that switches on and off with each press ("Sneak: Toggle"): there is no letting go to see, so
     * every change is a tap.
     */
    public boolean updateToggle(boolean on, long nowMs) {
        if (on == wasDown) return false;
        wasDown = on;
        second = oneTap && nowMs - tappedAt <= MAX_TAP_MS + MAX_GAP_MS;
        return tap(true, nowMs);
    }

    private boolean tap(boolean quick, long nowMs) {
        boolean both = quick && second;
        oneTap = quick && !both;
        second = false;
        tappedAt = nowMs;
        return both;
    }

    /** Forgets earlier taps; {@code down} is the state of the key now. */
    public void reset(boolean down) {
        wasDown = down;
        oneTap = false;
        second = false;
        pressedAt = Long.MIN_VALUE / 2; // a press already under way is not a tap
    }
}
