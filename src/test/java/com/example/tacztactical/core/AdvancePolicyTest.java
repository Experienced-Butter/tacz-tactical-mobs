package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdvancePolicyTest {
    @Test void quotaIsOneOrTwoForSmallSquadsAndSmallProportionalForLargeOnes() {
        assertEquals(1, AdvancePolicy.moverQuota(1));
        assertEquals(1, AdvancePolicy.moverQuota(2));
        assertEquals(1, AdvancePolicy.moverQuota(3));
        assertEquals(1, AdvancePolicy.moverQuota(4));
        assertEquals(1, AdvancePolicy.moverQuota(5));
        assertEquals(1, AdvancePolicy.moverQuota(7));
        assertEquals(2, AdvancePolicy.moverQuota(8));
        assertEquals(2, AdvancePolicy.moverQuota(9));
        assertEquals(2, AdvancePolicy.moverQuota(11));
        assertEquals(3, AdvancePolicy.moverQuota(12));
        assertEquals(4, AdvancePolicy.moverQuota(16));
        assertEquals(0, AdvancePolicy.moverQuota(0));
        for (int alive = 4; alive <= 128; alive++) {
            double share = AdvancePolicy.moverQuota(alive) / (double) alive;
            assertTrue(share <= .25, alive + " movers share " + share);
        }
    }

    @Test void rifleLineOnlyPressesPastItsRealWeaponRangeOrAfterMutualSilence() {
        double rifleRange = 42;
        assertFalse(AdvancePolicy.mayBoundForward(40, rifleRange, 0));
        assertFalse(AdvancePolicy.mayBoundForward(42, rifleRange, 159));
        assertTrue(AdvancePolicy.mayBoundForward(42.01, rifleRange, 0));
        assertEquals(160, AdvancePolicy.MUTUAL_QUIET_TICKS);
        assertTrue(AdvancePolicy.mayBoundForward(25, rifleRange, 160));
        assertTrue(AdvancePolicy.mayBoundForward(5, rifleRange, 160));
    }

    @Test void closeRolesStopAtTheirOwnEnvelopeAndInvalidEvidenceNeverMoves() {
        assertTrue(AdvancePolicy.mayBoundForward(21.01, 21, 0));
        assertFalse(AdvancePolicy.mayBoundForward(9, 21, 0));
        assertFalse(AdvancePolicy.mayBoundForward(Double.NaN, 21, 200));
        assertFalse(AdvancePolicy.mayBoundForward(30, 0, 200));
        assertFalse(AdvancePolicy.mayBoundForward(30, 42, -1));
        assertFalse(AdvancePolicy.mayBoundForward(-1, 42, 200));
    }
}
