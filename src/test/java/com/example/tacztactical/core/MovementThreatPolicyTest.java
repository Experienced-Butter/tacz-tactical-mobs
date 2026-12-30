package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MovementThreatPolicyTest {
    @Test void healthySuppressedSquadMemberWalksOnlyWhileKeepingFireOnTheThreat() {
        assertEquals(MovementThreatPolicy.Mode.SUPPRESSIVE_WALK,
                MovementThreatPolicy.choose(true, true, 1, false, 0, 28));
        assertEquals(MovementThreatPolicy.Mode.RUN_TO_COVER,
                MovementThreatPolicy.choose(false, true, 1, false, 0, 28));
        assertEquals(MovementThreatPolicy.Mode.RUN_TO_COVER,
                MovementThreatPolicy.choose(true, false, 1, false, 0, 28));
    }

    @Test void incomingBulletsWoundsLowHealthAndCloseThreatSwitchToRunning() {
        assertEquals(MovementThreatPolicy.Mode.RUN_TO_COVER,
                MovementThreatPolicy.choose(true, true, 1, false, 1.5, 28));
        assertEquals(MovementThreatPolicy.Mode.RUN_TO_COVER,
                MovementThreatPolicy.choose(true, true, 1, true, 0, 28));
        assertEquals(MovementThreatPolicy.Mode.RUN_TO_COVER,
                MovementThreatPolicy.choose(true, true, .54, false, 0, 28));
        assertEquals(MovementThreatPolicy.Mode.RUN_TO_COVER,
                MovementThreatPolicy.choose(true, true, 1, false, 0, 12));
        assertEquals(MovementThreatPolicy.Mode.SUPPRESSIVE_WALK,
                MovementThreatPolicy.choose(true, true, .8, false, 1.49, 12.01));
    }
}
