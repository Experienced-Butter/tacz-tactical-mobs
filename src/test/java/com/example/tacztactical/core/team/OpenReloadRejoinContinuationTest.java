package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadRejoinContinuation.canPause;
import static com.example.tacztactical.core.team.OpenReloadRejoinPolicy.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhaseValidity.PLAN_EXPIRED;
import static org.junit.jupiter.api.Assertions.*;

class OpenReloadRejoinContinuationTest {
    private final UUID captain = new UUID(0, 1), mover = new UUID(0, 2);
    private final Set<UUID> members = Set.of(captain, mover, new UUID(0, 3));
    private final OpenReloadRejoinContinuation next = new OpenReloadRejoinContinuation(118804, 118852, captain, members);
    private final Route route = new Route(new XZ(40, 0), new XZ(44.25, 0), new XZ(0, 0), 42);
    private final Gate waiting = new Gate(true, true, true, true, true, true, true, false, true, false);

    @Test void onlyExactNaturalExpiryOfAnExistingWalk() {
        assertTrue(canPause(true, PLAN_EXPIRED, 118804, 48, 118852, true, false));
        assertFalse(canPause(false, PLAN_EXPIRED, 118804, 48, 118852, true, false));
        assertFalse(canPause(true, PLAN_EXPIRED, 118804, 48, 118852, false, false));
        assertFalse(canPause(true, PLAN_EXPIRED, 118804, 48, 118852, true, true));
        assertFalse(canPause(true, PLAN_EXPIRED, 118804, 48, 118853, true, false));
        for (var v : TeamPhaseValidity.values()) if (v != PLAN_EXPIRED)
            assertFalse(canPause(true, v, 118804, 48, 118852, true, false));
    }

    @Test void onlyAdjacentNonFireHoldNotASecondSuccessor() {
        for (var duty : TeamPhasePlan.Duty.values())
            assertEquals(duty == OVERWATCH, next.accepts(118853, captain, members, HOLD_FIRE, duty, false));
        for (long issued : new long[]{118804, 118852, 118854, 118902})
            assertFalse(next.accepts(issued, captain, members, HOLD_FIRE, OVERWATCH, false));
        assertFalse(next.accepts(118853, captain, members, LIMITED_ADVANCE, OVERWATCH, false));
        assertFalse(next.accepts(118853, captain, members, HOLD_FIRE, OVERWATCH, true));
    }

    @Test void rosterIsFrozenAndCommanderMustMatch() {
        var linked = new HashSet<>(members);
        var frozen = new OpenReloadRejoinContinuation(118804, 118852, captain, linked);
        linked.remove(mover);
        assertFalse(frozen.accepts(118853, captain, linked, HOLD_FIRE, OVERWATCH, false));
        assertFalse(frozen.accepts(118853, mover, members, HOLD_FIRE, OVERWATCH, false));
        assertTrue(frozen.accepts(118853, captain, members, HOLD_FIRE, OVERWATCH, false));
    }

    @Test void noReceiptMeansStationaryForAtMostEightTicksNeverRewaitAfterResuming() {
        for (long now = 118852; now <= 118861; now++) {
            assertEquals(now > 118852 && now <= 118860, next.mayWait(false, 118844, now, .91, waiting, route));
            assertEquals(Decision.NO_COVER, evaluate(118844, now, .91, waiting, route));
            assertFalse(next.mayWait(true, 118844, now, .91, waiting, route));
        }
    }

    @Test void noNewBudgetForDriftTimeoutOrUnsafeRoute() {
        assertFalse(next.mayWait(false, 118844, 118853, 3.76, waiting, route));
        assertFalse(next.mayWait(false, 118844, 118853, Double.NaN, waiting, route));
        assertFalse(next.mayWait(false, 118793, 118853, .91, waiting, route));
        assertFalse(next.mayWait(false, 118844, 118853, .91, waiting, null));
        var unsafe = new Gate(true, true, true, true, true, true, true, false, false, false);
        assertFalse(next.mayWait(false, 118844, 118853, .91, unsafe, route));
    }

    @Test void noWaitingThroughLostCommandInjuryPinOrSwap() {
        for (var gate : new Gate[]{new Gate(true, false, true, true, true, true, true, false, true, false),
                new Gate(true, true, true, false, true, true, true, false, true, false),
                new Gate(true, true, true, true, true, true, true, true, true, false),
                new Gate(true, true, true, true, true, false, true, false, true, false)})
            assertFalse(next.mayWait(false, 118844, 118853, .91, gate, route));
    }

    @Test void syntheticMovementStillUsesOriginalClockAndTravelLedger() {
        var armed = new Gate(true, true, true, true, true, true, true, false, true, true);
        assertFalse(next.mayWait(false, 118844, 118854, .91, armed, route));
        assertEquals(Decision.MOVING, evaluate(118844, 118854, .91, armed, route));
        assertEquals(Decision.TIMED_OUT, evaluate(118844, 118904, .91, armed, route));
        assertEquals(Decision.DISTANCE_LIMIT, evaluate(118844, 118860, 8, armed, route));
        var arrived = new Route(route.start(), new XZ(41.5, 0), route.threat(), 42);
        assertEquals(Decision.IN_RANGE, evaluate(118844, 118882,
                travelled(.91, route.position(), arrived.position()), armed, arrived));
    }
}
