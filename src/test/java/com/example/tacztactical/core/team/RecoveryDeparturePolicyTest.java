package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.tacztactical.core.team.RecoveryDeparturePolicy.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryDeparturePolicyTest {
    private static final Foot START = new Foot(-3, 64, 0), NEXT = new Foot(-2, 64, 0), END = new Foot(0, 64, 0);
    private static final Point POS = new Point(-2.08, 64, .9);
    private static final double OFFSET = Math.hypot(.42, .4);

    @Test void reproducesThe37Over32SignatureWithoutRaisingTheCeiling() {
        assertEquals(37, RecoveryDetourPolicy.eta(OFFSET + 3));
        assertFalse(RecoveryDetourPolicy.worthRetrying(RecoveryDetourPolicy.Failure.ETA, START, END, OFFSET, 32));
        assertTrue(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 0, POS, START, NEXT, OFFSET + 3));
        assertEquals(31, RecoveryDetourPolicy.eta(Math.hypot(.58, .4) + 2));
        var dest = new TeamSnapshot.Destination(END, 34, 31, true);
        assertTrue(RecoveryDetourPolicy.accepts(Origin.EXPOSED, Purpose.SEEK_COVER, dest, .8, 35));
        assertFalse(RecoveryDetourPolicy.accepts(Origin.EXPOSED, Purpose.SEEK_COVER,
                new TeamSnapshot.Destination(END, 34, 33, true), 0, 35));
    }

    @Test void keepsTheWholeTailAndDoesNotDiscountAnAlreadyActivePath() {
        assertFalse(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 0, POS, START, NEXT, 4 + OFFSET));
        assertFalse(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 1, POS, START, NEXT, 3 + OFFSET));
        assertFalse(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 0, POS, START, NEXT, 2 + OFFSET));
        assertFalse(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 0, new Point(-2.92, 64, .9), START, NEXT, 3 + OFFSET));
        assertFalse(candidate(Origin.SAFE, Purpose.SEEK_COVER, 0, POS, START, NEXT, 3 + OFFSET));
        assertFalse(candidate(Origin.EXPOSED, Purpose.RELAY, 0, POS, START, NEXT, 3 + OFFSET));
    }

    @Test void requiresExactFootingAndASingleVanillaNeighbour() {
        // Non-finite coordinates must fail before a Point can even reach candidate().
        assertThrows(IllegalArgumentException.class, () -> new Point(Double.NaN, 64, .9));
        for (var bad : List.of(new Point(-2, 64, .9), new Point(-2.08, 64.1, .9), new Point(-2.08, 64, 1)))
            assertFalse(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 0, bad, START, NEXT, 3 + OFFSET));
        for (var bad : List.of(START, END, new Foot(-2, 65, 0))) {
            assertFalse(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 0, POS, START, bad, 3 + OFFSET));
            assertFalse(corridor(START, bad, f -> true));
        }
        assertFalse(candidate(Origin.EXPOSED, Purpose.SEEK_COVER, 0, POS, START, NEXT, Double.NaN));
    }

    @Test void staysInsideTheCheckedDepartureCellsUntilCursorAdvances() {
        var diagonal = new Foot(-2, 64, 1);
        assertTrue(inside(START, diagonal, POS));
        assertTrue(inside(START, diagonal, NEXT.at(0)));
        assertTrue(inside(START, diagonal, new Point(-2.5, 64, 1.2)));
        assertTrue(inside(START, diagonal, diagonal.at(0)));
        assertFalse(inside(START, NEXT, diagonal.at(0)));
        assertFalse(inside(START, NEXT, END.at(0)));
        assertFalse(inside(START, NEXT, NEXT.at(.01)));
    }

    @Test void diagonalRequiresBothFlanksNotJustEndpointClearance() {
        var diagonal = new Foot(-2, 64, 1);
        assertTrue(corridor(START, diagonal, f -> true));
        for (var hazard : List.of(START, NEXT, new Foot(-3, 64, 1), diagonal))
            assertFalse(corridor(START, diagonal, f -> !f.equals(hazard)));
        assertTrue(corridor(START, NEXT, f -> f.equals(START) || f.equals(NEXT)));
    }

    @Test void exposureIsChargedOnTheRealFirstEdgeOnly() {
        assertTrue(exposure(1, 0));
        assertFalse(exposure(Math.nextUp(1.0), 0));
        assertFalse(exposure(.25, .01));
        assertFalse(exposure(0, Double.POSITIVE_INFINITY));
        assertFalse(exposure(Double.NaN, 0));
        assertFalse(RecoveryDetourPolicy.accepts(Origin.EXPOSED, Purpose.SEEK_COVER,
                new TeamSnapshot.Destination(END, 34, 31, false), 0, 35));
    }
}
