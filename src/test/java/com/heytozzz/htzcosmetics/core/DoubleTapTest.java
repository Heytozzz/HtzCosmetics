package com.heytozzz.htzcosmetics.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DoubleTapTest {
    private final DoubleTap tap = new DoubleTap();

    @Test
    void countsWhenLettingGoTheSecondTime() {
        assertFalse(tap.update(true, 1000));
        assertFalse(tap.update(false, 1100));
        assertFalse(tap.update(true, 1250));
        assertFalse(tap.update(true, 1300));
        assertTrue(tap.update(false, 1350));
        assertFalse(tap.update(false, 1400));
    }

    @Test
    void holdingTheSecondPressDoesNotCount() {
        tap.update(true, 1000);
        tap.update(false, 1100);
        tap.update(true, 1250);
        assertFalse(tap.update(false, 3000));
        // Nor is that long press the first tap of another pair.
        tap.update(true, 3100);
        assertFalse(tap.update(false, 3200));
    }

    @Test
    void slowTapsDoNotCount() {
        tap.update(true, 1000);
        tap.update(false, 1100);
        tap.update(true, 1600);
        assertFalse(tap.update(false, 1700));
        // The late one is a new first tap.
        tap.update(true, 1800);
        assertTrue(tap.update(false, 1900));
    }

    @Test
    void sneakingBeforeDoesNotCountAsATap() {
        tap.update(true, 1000);
        tap.update(false, 2000);
        tap.update(true, 2100);
        assertFalse(tap.update(false, 2200));
    }

    @Test
    void aThirdTapStartsAgain() {
        tap.update(true, 1000);
        tap.update(false, 1100);
        tap.update(true, 1200);
        assertTrue(tap.update(false, 1300));
        tap.update(true, 1400);
        assertFalse(tap.update(false, 1500));
    }

    @Test
    void aPressUnderWayAtTheResetIsIgnored() {
        tap.reset(true);
        assertFalse(tap.update(false, 1000));
        tap.update(true, 1100);
        assertFalse(tap.update(false, 1200));
    }

    @Test
    void toggledKeyCountsEveryChange() {
        assertFalse(tap.updateToggle(true, 1000));
        assertTrue(tap.updateToggle(false, 1300));
        assertFalse(tap.updateToggle(true, 3000));
        assertFalse(tap.updateToggle(false, 5000));
    }
}
