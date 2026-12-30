package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ContactManeuverPolicyTest {
    @Test void onlyImmediatePistolAdvantageDistanceMayStopMovementForFire() {
        assertEquals(8.0, ContactManeuverPolicy.PISTOL_ADVANTAGE_BLOCKS);
        assertTrue(ContactManeuverPolicy.mayStopMovementToFire(0));
        assertTrue(ContactManeuverPolicy.mayStopMovementToFire(6));
        assertTrue(ContactManeuverPolicy.mayStopMovementToFire(8.0));
        assertFalse(ContactManeuverPolicy.mayStopMovementToFire(8.01));
    }

    @Test void rifleAndMachineGunRangesDoNotAuthorizeStoppingManeuver() {
        // These are real firing envelopes, but no longer permission to interrupt positioning.
        for (double distance : new double[]{12, 15, 21, 32, 42, 56, 80})
            assertFalse(ContactManeuverPolicy.mayStopMovementToFire(distance), Double.toString(distance));
        assertFalse(ContactManeuverPolicy.mayStopMovementToFire(-1));
        assertFalse(ContactManeuverPolicy.mayStopMovementToFire(Double.NaN));
        assertFalse(ContactManeuverPolicy.mayStopMovementToFire(Double.POSITIVE_INFINITY));
    }
}
