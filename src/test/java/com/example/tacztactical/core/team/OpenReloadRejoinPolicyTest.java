package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.team.OpenReloadRejoinPolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class OpenReloadRejoinPolicyTest {
    private static final XZ START = new XZ(0, 30), THREAT = new XZ(0, 0), BACK = new XZ(0, 45);
    private static final Route OUT = new Route(START, BACK, THREAT, 42);
    private static final Gate OK = new Gate(true, true, true, true, true, true, true, false, true, true);

    @Test void disabledAndCommandLossFailClosed() {
        assertSame(Decision.DISABLED, evaluate(100, 101, 1,
                new Gate(false, true, true, true, true, true, true, false, true, true), OUT));
        assertSame(Decision.COMMAND_LOST, evaluate(100, 101, 1,
                new Gate(true, false, true, true, true, true, true, false, true, true), OUT));
        assertSame(Decision.COMMAND_LOST, evaluate(100, 101, 1,
                new Gate(true, true, false, true, true, true, true, false, true, true), OUT));
    }

    @Test void onlySameGunTrulyRearmedMayReturn() {
        assertSame(Decision.NOT_REARMED, evaluate(100, 101, 1,
                new Gate(true, true, true, true, true, false, true, false, true, true), OUT));
        assertSame(Decision.NOT_REARMED, evaluate(100, 101, 1,
                new Gate(true, true, true, true, true, true, false, false, true, true), OUT));
    }

    @Test void unfitOrWithoutIndependentCoverCannotMove() {
        assertSame(Decision.UNFIT, evaluate(100, 101, 1,
                new Gate(true, true, true, false, true, true, true, false, true, true), OUT));
        assertSame(Decision.UNFIT, evaluate(100, 101, 1,
                new Gate(true, true, true, true, false, true, true, false, true, true), OUT));
        assertSame(Decision.UNFIT, evaluate(100, 101, 1,
                new Gate(true, true, true, true, true, true, true, true, true, true), OUT));
        assertSame(Decision.NO_COVER, evaluate(100, 101, 1,
                new Gate(true, true, true, true, true, true, true, false, true, false), OUT));
    }

    @Test void unsafeCorridorOrNonFiniteGeometryStopsReturn() {
        assertSame(Decision.ROUTE_UNSAFE, evaluate(100, 101, 1,
                new Gate(true, true, true, true, true, true, true, false, false, true), OUT));
        assertSame(Decision.ROUTE_UNSAFE, evaluate(100, 101, 1, OK,
                new Route(START, BACK, THREAT, Double.NaN)));
        assertSame(Decision.ROUTE_UNSAFE, evaluate(100, 101, 1, OK, null));
        assertThrows(IllegalArgumentException.class, () -> new XZ(Double.POSITIVE_INFINITY, 0));
    }

    @Test void returnsUntilBackInsideOwnEffectiveRangeThenStops() {
        assertSame(Decision.MOVING, evaluate(100, 110, 3, OK, OUT));
        assertSame(Decision.IN_RANGE, evaluate(100, 110, 4, OK, new Route(START, new XZ(0, 41), THREAT, 42)));
        // 42.5 is exactly the inclusive boundary (range + .5 margin <= weapon range).
        assertSame(Decision.IN_RANGE, evaluate(100, 110, 4, OK, new Route(START, new XZ(0, 41.5), THREAT, 42)));
        assertSame(Decision.MOVING, evaluate(100, 110, 4, OK, new Route(START, new XZ(0, 41.51), THREAT, 42)));
    }

    @Test void reachingOriginalPositionEndsWithoutGrantingFire() {
        Route home = new Route(START, new XZ(.2, 30.1), THREAT, 50);
        assertSame(Decision.ARRIVED, evaluate(100, 140, 5, OK, home));
        assertSame(Decision.ARRIVED, evaluate(100, 140, 5, OK,
                new Route(START, START, THREAT, 42)));
    }

    @Test void timeAndMeasuredDistanceAreHardCaps() {
        assertSame(Decision.TIMED_OUT, evaluate(100, 160, 1, OK, OUT));
        assertSame(Decision.MOVING, evaluate(100, 159, 1, OK, OUT));
        assertSame(Decision.DISTANCE_LIMIT, evaluate(100, 110, MAX_TRAVEL, OK, OUT));
        assertSame(Decision.MOVING, evaluate(100, 110, MAX_TRAVEL - .01, OK, OUT));
        assertEquals(MAX_TRAVEL, travelled(7.5, new XZ(0, 0), new XZ(0, .5)), 1e-9);
        assertTrue(Double.isNaN(travelled(-1, START, THREAT)));
        assertSame(Decision.ROUTE_UNSAFE, evaluate(105, 104, 1, OK, OUT));
    }
}
