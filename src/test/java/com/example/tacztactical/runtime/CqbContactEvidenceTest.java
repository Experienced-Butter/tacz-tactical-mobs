package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import static com.example.tacztactical.runtime.CoverConflictDirector.*;
import static com.example.tacztactical.runtime.CoverConflictDirector.Evidence.*;
import static org.junit.jupiter.api.Assertions.*;

class CqbContactEvidenceTest {
    @Test void twoNeighboursShareAColumnThenStepApart() {
        // Feet (0.5,64,0.5) and (1.5,64,0.5); hard column beside both at (1,64,1).
        assertEquals(COMMON_OBSTACLE, evidence(1, 0, false, false, true));
        assertEquals(COMMON_OBSTACLE, evidence(4, -1, false, false, true));
        assertEquals("evidence_lost", pairEnd(true, 4, -1));
        assertNull(evidence(Math.nextUp(4.0), 0, false, false, true));
        assertEquals("separated", pairEnd(true, Math.nextUp(4.0), 0));
        assertEquals("separated", pairEnd(true, 1, -Math.nextUp(1.0)));
    }

    @Test void proximityAndCancelledPeekAreNotSharedObstacleOrSeparation() {
        assertNull(evidence(1, 0, false, false, false));
        assertEquals(ASSIGNED_HIDE, evidence(1, 0, false, true, false));
        assertEquals("evidence_lost", pairEnd(true, 1, 0));
        assertEquals(BODY_CONTACT, evidence(0, 0, true, true, true));
        assertNull(evidence(1, 1.01, true, true, true));
        assertNull(evidence(1600, 0, false, true, true));
    }

    @Test void missingOrInvalidObservationsNeverCountAsClear() {
        assertEquals("participant_lost", pairEnd(false, 9, 0));
        assertEquals("participant_lost", pairEnd(true, Double.NaN, 0));
        assertEquals("participant_lost", pairEnd(true, -1, 0));
        assertEquals("participant_lost", pairEnd(true, 1, Double.POSITIVE_INFINITY));
    }
}
