package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.runtime.ThreatPriority.Contact;
import com.example.tacztactical.runtime.ThreatPriority.Sample;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AssaultFocusTest {
    private static final UUID NEAR = new UUID(0, 1), OLD = new UUID(0, 2);
    private static final Sample FAR = new Sample(28, 100);
    private static final Contact HELD = new Contact(OLD, new Sample(20, 100), null, true);

    private static UUID acquire(Sample focus, Contact c) {
        return ThreatPriority.chooseLocal(Role.ASSAULTER, 100, 21, focus, null, -1, List.of(c));
    }

    private static UUID challenge(Contact c) {
        return ThreatPriority.chooseLocal(Role.ASSAULTER, 100, 21, FAR, OLD, 98, List.of(HELD, c));
    }

    @Test void onlyAnUnassignedAssaulterCanStartAimAtTheBrakeEdgeOnFirstSight() {
        var brake = new Contact(NEAR, new Sample(12.33, 100), null, true);
        assertEquals(NEAR, acquire(FAR, brake));
        for (Role role : Role.values()) if (role != Role.ASSAULTER)
            assertNull(ThreatPriority.chooseLocal(role, 100, 21, FAR, null, -1, List.of(brake)));
        assertNull(OverwatchOpportunity.close(100, 21, FAR, null, -1, List.of(brake)));
        assertNull(ThreatPriority.chooseLocal(Role.ASSAULTER, 100, 12, FAR, null, -1, List.of(brake)));
        assertEquals(OLD, challenge(brake));
    }

    @Test void noExtraPrivilegeForStaleFocusBlockedSightOrSimilarDistance() {
        var edge = new Contact(NEAR, new Sample(14, 100), null, true);
        assertEquals(NEAR, acquire(new Sample(22, 88), edge));
        assertNull(acquire(new Sample(21.99, 100), edge));
        assertNull(acquire(new Sample(28, 87), edge));
        assertNull(acquire(null, edge));
        assertNull(acquire(FAR, new Contact(NEAR, new Sample(14.01, 100), null, true)));
        assertNull(acquire(FAR, new Contact(NEAR, edge.sight(), null, false)));
        assertNull(acquire(FAR, new Contact(NEAR, new Sample(13, 99), null, true)));
        assertNull(acquire(FAR, new Contact(NEAR, new Sample(13, 100, true), null, true)));
    }

    @Test void onlyMeasuredFrontalRushCanInterruptOrdinaryHold() {
        var sight = new Sample(12, 100);
        var rush = new Contact(NEAR, sight, new Sample(13, 96), true);
        assertEquals(NEAR, challenge(rush));
        assertEquals(OLD, ThreatPriority.choose(100, 21, FAR, OLD, 98, List.of(HELD, rush)));
        assertEquals(OLD, challenge(new Contact(NEAR, sight, null, true)));
        for (Sample old : List.of(new Sample(12, 96), new Sample(13, 87), new Sample(13, 99),
                new Sample(13, 96, true), new Sample(22, 96)))
            assertEquals(OLD, challenge(new Contact(NEAR, sight, old, true)));
        assertEquals(OLD, challenge(new Contact(NEAR, sight, rush.earlier(), false)));
        assertEquals(OLD, challenge(new Contact(NEAR, new Sample(12.01, 100), rush.earlier(), true)));
    }

    @Test void confirmedRushCannotOutrankAnExistingPointBlankEmergencyInEitherRosterOrder() {
        var emergency = new Contact(new UUID(0, 3), new Sample(6, 100), null, true);
        var rush = new Contact(NEAR, new Sample(7, 100), new Sample(8, 96), true);
        for (var roster : List.of(List.of(HELD, rush, emergency), List.of(emergency, rush, HELD))) {
            assertEquals(emergency.id(), ThreatPriority.choose(100, 21, FAR, OLD, 98, roster));
            assertEquals(emergency.id(), ThreatPriority.chooseLocal(Role.ASSAULTER, 100, 21, FAR, OLD, 98, roster));
        }
    }

    @Test void interruptedAimHasNoMemoryOnlyTargetAndCannotFollowAnExitOrOcclusion() {
        var sight = new Sample(13, 100);
        assertEquals(NEAR, acquire(FAR, new Contact(NEAR, sight, null, true)));
        for (var lost : List.of(new Contact(NEAR, sight, null, true),
                new Contact(NEAR, new Sample(13, 101), sight, false),
                new Contact(NEAR, new Sample(21.01, 101), sight, true))) {
            assertNull(ThreatPriority.chooseLocal(Role.ASSAULTER, 101, 21, FAR, NEAR, 100, List.of(lost)));
        }
        assertNull(ThreatPriority.chooseLocal(Role.ASSAULTER, 101, 21, FAR, NEAR, 100, List.of()));
    }
}
