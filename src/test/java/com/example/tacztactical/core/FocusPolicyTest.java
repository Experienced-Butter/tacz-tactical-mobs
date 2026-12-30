package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FocusPolicyTest {
    @Test void recentPrimarySightingKeepsTheSquadOnOneTarget() {
        long seenAt = 100;
        assertFalse(FocusPolicy.maySwitchArenaTarget(seenAt, seenAt));
        assertFalse(FocusPolicy.maySwitchArenaTarget(seenAt + FocusPolicy.ARENA_SWITCH_HOLD_TICKS - 1, seenAt));
    }

    @Test void sustainedLossOfPrimaryAllowsSwitchingToAnotherObservedEnemy() {
        long seenAt = 100;
        assertTrue(FocusPolicy.maySwitchArenaTarget(seenAt + FocusPolicy.ARENA_SWITCH_HOLD_TICKS, seenAt));
        assertEquals(60, FocusPolicy.ARENA_SWITCH_HOLD_TICKS);
    }

    @Test void missingOrInvalidTimestampNeverPinsTheFocus() {
        assertTrue(FocusPolicy.maySwitchArenaTarget(100, -1));
        assertTrue(FocusPolicy.maySwitchArenaTarget(100, 101));
    }

    @Test void closeVisibleEnemyCannotBeIgnoredAsSecondaryWhileWalkingPast() {
        assertEquals(12.0, FocusPolicy.IMMEDIATE_THREAT_RANGE_BLOCKS);
        assertTrue(FocusPolicy.immediateThreat(0));
        assertTrue(FocusPolicy.immediateThreat(12));
        assertFalse(FocusPolicy.immediateThreat(12.01));
        assertFalse(FocusPolicy.immediateThreat(Double.NaN));
    }
}
