package com.heytozzz.htzcosmetics.core.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReactionTest {
    /** Two seconds of moving like that: long enough to settle. */
    private static Reaction after(AnimationClip.React react, float forward, float left, float up) {
        Reaction r = new Reaction();
        for (int i = 0; i < 120; i++) r.update(react, forward, left, up, 1 / 60.0F);
        return r;
    }

    @Test
    void leansTowardsTheMovement() {
        assertTrue(after(AnimationClip.React.LEAN, 0.2F, 0, 0).tiltForward() > 15);
        assertTrue(after(AnimationClip.React.LEAN, -0.2F, 0, 0).tiltForward() < -15);
        assertTrue(after(AnimationClip.React.LEAN, 0, 0.2F, 0).tiltLeft() > 15);
        assertTrue(after(AnimationClip.React.LEAN, 0, -0.2F, 0).tiltLeft() < -15);
        assertEquals(0, after(AnimationClip.React.LEAN, 0, 0, 0.5F).tiltForward(), 1e-3F);
        assertTrue(after(AnimationClip.React.LEAN, 9, 0, 0).tiltForward() < 30, "limited");
    }

    @Test
    void aimsUpAndDown() {
        assertEquals(-45, after(AnimationClip.React.AIM, 0.4F, 0, 0.4F).tiltForward(), 0.5F);
        assertEquals(45, after(AnimationClip.React.AIM, 0.4F, 0, -0.4F).tiltForward(), 0.5F);
        assertEquals(0, after(AnimationClip.React.AIM, 0.4F, 0, 0).tiltForward(), 1e-3F);
    }

    @Test
    void turnsAndGoesBackwards() {
        Reaction left = after(AnimationClip.React.TURN, 0, 0.2F, 0);
        assertEquals(90, left.yaw(), 0.5F);
        assertFalse(left.backwards());
        Reaction back = after(AnimationClip.React.TURN, -0.2F, 0, 0);
        assertEquals(0, back.yaw(), 0.5F);
        assertTrue(back.backwards());
    }

    @Test
    void standsStraightAgainAfterwards() {
        Reaction r = after(AnimationClip.React.LEAN, 0.2F, 0.1F, 0);
        for (int i = 0; i < 120; i++) r.update(AnimationClip.React.NONE, 0.2F, 0.1F, 0, 1 / 60.0F);
        assertEquals(0, r.tiltForward(), 0.01F);
        assertEquals(0, r.tiltLeft(), 0.01F);
    }
}
