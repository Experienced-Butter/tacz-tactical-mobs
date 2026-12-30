package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SquadCoordinationPolicyTest {
    @Test void livingCaptainCommandsAcrossTheWholeSquadPerceptionEnvelope() {
        double range = SquadCoordinationPolicy.PERCEPTION_RANGE_BLOCKS;
        assertEquals(80.0, range);
        assertTrue(SquadCoordinationPolicy.inCommandRange(true, 0));
        assertTrue(SquadCoordinationPolicy.inCommandRange(true, 40 * 40));
        assertTrue(SquadCoordinationPolicy.inCommandRange(true, 56 * 56));
        assertTrue(SquadCoordinationPolicy.inCommandRange(true, range * range));
        assertFalse(SquadCoordinationPolicy.inCommandRange(true, (range + .01) * (range + .01)));
    }

    @Test void deadCaptainOrInvalidDistanceGetsNoCommandAuthority() {
        assertFalse(SquadCoordinationPolicy.inCommandRange(false, 0));
        assertFalse(SquadCoordinationPolicy.inCommandRange(false, 4));
        assertFalse(SquadCoordinationPolicy.inCommandRange(true, -1));
        assertFalse(SquadCoordinationPolicy.inCommandRange(true, Double.NaN));
        assertFalse(SquadCoordinationPolicy.inCommandRange(true, Double.POSITIVE_INFINITY));
    }
}
