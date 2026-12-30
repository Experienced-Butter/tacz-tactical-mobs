package com.example.tacztactical.core.arena;

import com.example.tacztactical.core.arena.ArenaRules.Snapshot;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.arena.ArenaOutcome.*;
import static com.example.tacztactical.core.arena.ArenaRules.*;
import static org.junit.jupiter.api.Assertions.*;

class ArenaRulesTest {
    @Test void livingTeamsRemainActiveUntilTheDeadline() {
        assertEquals(ONGOING, evaluate(new Snapshot(1, 1, 7, 140, false, false, 0, 100)));
        assertEquals(ONGOING, evaluate(new Snapshot(1, 0, 1, 20, false, false, 99, 100)));
        assertFalse(finished(ONGOING));
        assertFalse(finished(null));
        assertTrue(finished(RED_WIN));
        assertTrue(finished(BLUE_WIN));
        assertTrue(finished(DRAW));
    }

    @Test void eliminationBeatsTheClockEvenWithStaleHealthTotals() {
        assertEquals(RED_WIN, evaluate(new Snapshot(1, 1, 0, 20, false, false, 100, 100)));
        assertEquals(BLUE_WIN, evaluate(new Snapshot(0, 20, 1, 1, false, false, 0, 100)));
    }

    @Test void withdrawalForfeitsRegardlessOfSurvivorsOrHealthLead() {
        assertEquals(BLUE_WIN, evaluate(new Snapshot(5, 80, 1, 2, true, false, 20, 100)));
        assertEquals(RED_WIN, evaluate(new Snapshot(1, 2, 5, 80, false, true, 101, 100)));
    }

    @Test void simultaneousLossOfBothTeamsIsAlwaysADraw() {
        assertEquals(DRAW, evaluate(new Snapshot(0, 0, 0, 0, false, false, 1, 100)));
        assertEquals(DRAW, evaluate(new Snapshot(2, 9, 1, 1, true, true, 100, 100)));
        assertEquals(DRAW, evaluate(new Snapshot(1, 9, 0, 0, true, false, 2, 100)));
        assertEquals(DRAW, evaluate(new Snapshot(0, 0, 1, 9, false, true, 2, 100)));
    }

    @Test void atOrAfterDeadlineTotalHealthDecidesNotHeadCount() {
        assertEquals(RED_WIN, evaluate(new Snapshot(1, 13.5, 3, 13, false, false, 100, 100)));
        assertEquals(BLUE_WIN, evaluate(new Snapshot(3, 13, 1, 13.5, false, false, Long.MAX_VALUE, 100)));
        assertEquals(DRAW, evaluate(new Snapshot(1, 20, 4, 20, false, false, Long.MAX_VALUE, Long.MAX_VALUE)));
    }

    @Test void healthTieToleranceIsAbsoluteInclusiveAndSymmetric() {
        assertEquals(DRAW, evaluate(new Snapshot(1, .1 + .2, 1, .3, false, false, 1, 1)));
        assertEquals(DRAW, evaluate(new Snapshot(1, 0, 1, 1e-6, false, false, 1, 1)));
        assertEquals(DRAW, evaluate(new Snapshot(1, 1e-6, 1, 0, false, false, 1, 1)));
        assertEquals(BLUE_WIN, evaluate(new Snapshot(1, 0, 1, Math.nextUp(1e-6), false, false, 1, 1)));
        assertEquals(RED_WIN, evaluate(new Snapshot(1, Math.nextUp(1e-6), 1, 0, false, false, 1, 1)));
    }

    @Test void invalidSnapshotInputsAreRejectedOnEitherTeam() {
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(-1, 1, 1, 1, false, false, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(1, 1, -1, 1, false, false, 1, 1));
        for (double health : new double[]{-.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new Snapshot(1, health, 1, 1, false, false, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> new Snapshot(1, 1, 1, health, false, false, 1, 1));
        }
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(1, 1, 1, 1, false, false, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(1, 1, 1, 1, false, false, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(1, 1, 1, 1, false, false, 0, -1));
    }
}
