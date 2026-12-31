package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.TeamSnapshot.Destination;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static com.example.tacztactical.core.team.RecoveryDetourPolicy.*;
import static com.example.tacztactical.core.team.RecoveryDetourPolicy.Failure.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoverySpareDetourTest {
    private static final Foot START = new Foot(0, 64, 0), END = new Foot(4, 64, 0);

    @Test void onlyReplaceableFailureOnCompleteFlatEndpointRouteEntersPool() {
        assertEquals(FIXED, nodeFailure(START, END, START));
        assertEquals(FIXED, nodeFailure(START, END, END));
        assertEquals(INTERIOR, nodeFailure(START, END, new Foot(2, 65, 0)));
        for (var reason : Failure.values()) {
            assertEquals(reason == ETA || reason == INTERIOR, worthRetrying(reason, START, END, .1, 48));
            assertFalse(worthRetrying(reason, START, START, 0, 48));
            assertFalse(worthRetrying(reason, START, new Foot(4, 65, 0), 0, 48));
        }
        assertFalse(worthRetrying(null, START, END, 0, 48));
    }

    @Test void optimisticEtaStillChargesCenteringDiagonalAndExactDeadline() {
        var diagonal = new Foot(-2, 64, 2);
        assertTrue(worthRetrying(INTERIOR, START, diagonal, 0, 32));
        assertFalse(worthRetrying(INTERIOR, START, diagonal, .2, 32));
        var straight = new Foot(7, 64, 0);
        assertEquals(61, eta(7));
        assertTrue(worthRetrying(ETA, START, straight, 0, 61));
        assertFalse(worthRetrying(ETA, START, straight, .01, 61));
        assertFalse(worthRetrying(ETA, START, straight, 0, 60));
        for (double k : new double[]{-.01, Double.NaN, Double.POSITIVE_INFINITY, Double.MAX_VALUE})
            assertFalse(worthRetrying(ETA, START, END, k, 80));
    }

    @Test void sharedBudgetCoversStablePoolsIncludingWrapWithOneOrTwoPrimarySearches() {
        for (int used = 0; used < SEARCHES; used++) for (int size = 1; size <= 32; size++) {
            int offset = 0, capacity = SEARCHES - used;
            var seen = new HashSet<Integer>();
            for (int round = 0; round < (size + capacity - 1) / capacity; round++) {
                var window = spare(offset, size, used, false);
                int count = 0;
                assertFalse(window.includes(-1));
                assertFalse(window.includes(size));
                for (int i = 0; i < size; i++) if (window.includes(i)) {
                    count++;
                    seen.add(i);
                }
                assertEquals(Math.min(size, capacity), count);
                assertTrue(count + used <= 3);
                offset = window.next();
            }
            assertEquals(size, seen.size());
        }
    }

    @Test void priorChoiceFullBudgetAndShrinkingPoolsDoNotOverbook() {
        assertEquals(0, spare(2, 4, 0, true).count());
        assertFalse(spare(0, 0, 0, false).includes(0));
        for (int used : new int[]{-1, 3, 4}) {
            var w = spare(2, 4, used, false);
            assertEquals(0, w.count());
            assertEquals(2, w.next());
        }
        assertTrue(spare(6, 2, 2, false).includes(0));
        assertTrue(spare(3, 4, 1, false).includes(0));
    }

    @Test void spareSearchIsNotAnExposureOrHardCoverWaiver() {
        assertTrue(worthRetrying(INTERIOR, START, END, 0, 48));
        var hidden = new Destination(END, 30, 48, true);
        for (var origin : List.of(SAFE, SCREENED)) {
            assertTrue(accepts(origin, FORWARD, hidden, 0, 34));
            assertFalse(accepts(origin, FORWARD, hidden, .001, 34));
            assertFalse(accepts(origin, FORWARD, hidden, Double.POSITIVE_INFINITY, 34));
            assertFalse(accepts(origin, FORWARD, new Destination(END, 30, 48, false), 0, 34));
            assertFalse(accepts(origin, RELAY, new Destination(END, 30, 81, true), 0, 34));
        }
        assertFalse(accepts(EXPOSED, SEEK_COVER, hidden, 0, 34));
    }
}
