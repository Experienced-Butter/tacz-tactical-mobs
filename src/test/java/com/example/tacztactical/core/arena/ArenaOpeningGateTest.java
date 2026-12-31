package com.example.tacztactical.core.arena;

import com.example.tacztactical.core.arena.ArenaOpeningGate.Roster;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.arena.ArenaOpeningGate.MAX_WAIT_TICKS;
import static com.example.tacztactical.core.arena.ArenaOpeningGate.Stage.*;
import static org.junit.jupiter.api.Assertions.*;

class ArenaOpeningGateTest {
    private static final long DUE = 845873;
    private static final Roster READY = new Roster(7, 7, 0, 0, 0, true);
    private static final Roster INVISIBLE = new Roster(7, 7, 7, 0, 0, true);
    private static final Roster PARTIAL = new Roster(7, 7, 1, 0, 0, true);
    private final ArenaOpeningGate gate = new ArenaOpeningGate(DUE);

    @Test void readySidesOpenOnTimeNotBeforeOrAfter() {
        assertEquals(COUNTDOWN, gate.sample(DUE - 1, READY, READY));
        assertEquals(OPEN, gate.sample(DUE, READY, READY));
        assertEquals(0, gate.elapsed(DUE));
        assertEquals(31, gate.elapsed(DUE + 31));
    }

    @Test void unresolvableBlueRosterIsNotAnEliminationSnapshot() {
        // The same totals ARE an elimination in combat. The fix must precede adjudication.
        var totals = new ArenaRules.Snapshot(7, 168, 0, 0, false, false, 0, 12000);
        assertEquals(ArenaOutcome.RED_WIN, ArenaRules.evaluate(totals));
        assertEquals(WAITING, gate.sample(DUE, READY, INVISIBLE));
        assertEquals(WAITING, gate.sample(DUE + 1, READY, PARTIAL));
        assertEquals(0, gate.elapsed(DUE + 3));
        assertEquals(OPEN, gate.sample(DUE + 4, READY, READY));
        assertEquals(0, gate.elapsed(DUE + 4));
        assertEquals(31, gate.elapsed(DUE + 35));
    }

    @Test void simultaneousReadinessRequiredIncludingEntityTicking() {
        var notTicking = new Roster(7, 7, 0, 0, 1, true);
        assertEquals(WAITING, gate.sample(DUE, INVISIBLE, INVISIBLE));
        assertEquals(WAITING, gate.sample(DUE + 1, INVISIBLE, READY));
        assertEquals(WAITING, gate.sample(DUE + 2, READY, notTicking));
        assertEquals(WAITING, gate.sample(DUE + 3, PARTIAL, READY));
        assertEquals(OPEN, gate.sample(DUE + 4, READY, READY));
    }

    @Test void changingDeficitsCannotPostponeDeadlineOrReopenAbortedMatch() {
        for (int i = 0; i < MAX_WAIT_TICKS; i++)
            assertEquals(WAITING, gate.sample(DUE + i, READY, i % 2 == 0 ? PARTIAL : INVISIBLE));
        assertEquals(TIMED_OUT, gate.sample(DUE + MAX_WAIT_TICKS, READY, PARTIAL));
        assertEquals(TIMED_OUT, gate.sample(DUE + MAX_WAIT_TICKS + 1, READY, READY));
        assertEquals(0, gate.elapsed(DUE + 12000));
        var retry = new ArenaOpeningGate(DUE + 420);
        assertEquals(OPEN, retry.sample(DUE + 420, READY, READY));
    }

    @Test void deadlineIsLastChanceEvenWithSkippedSamplesAndDelayedStartGetsFullClock() {
        long last = DUE + MAX_WAIT_TICKS;
        assertEquals(WAITING, gate.sample(DUE, READY, INVISIBLE));
        assertEquals(OPEN, gate.sample(last, READY, READY));
        assertEquals(ArenaOutcome.ONGOING, ArenaRules.evaluate(new ArenaRules.Snapshot(7, 168, 6, 144,
                false, false, gate.elapsed(last + 11999), 12000)));
        assertEquals(ArenaOutcome.RED_WIN, ArenaRules.evaluate(new ArenaRules.Snapshot(7, 168, 6, 144,
                false, false, gate.elapsed(last + 12000), 12000)));
        var overdue = new ArenaOpeningGate(DUE);
        assertEquals(WAITING, overdue.sample(DUE, PARTIAL, READY));
        assertEquals(TIMED_OUT, overdue.sample(last + 1, READY, READY));
    }

    @Test void brokenRostersTakePriorityOverTransientMissingEntities() {
        for (var broken : new Roster[] {new Roster(7, 6, 0, 0, 0, true), new Roster(7, 0, 0, 0, 0, false),
                new Roster(7, 7, 0, 1, 0, true), new Roster(7, 7, 0, 0, 0, false),
                new Roster(0, 0, 0, 0, 0, true), new Roster(6, 6, 0, 0, 0, true)}) {
            var opening = new ArenaOpeningGate(DUE);
            assertEquals(WAITING, opening.sample(DUE, PARTIAL, READY));
            assertEquals(INVALID_ROSTER, opening.sample(DUE + 1, broken, INVISIBLE));
            assertEquals(INVALID_ROSTER, opening.sample(DUE + 2, READY, READY));
            assertEquals(INVALID_ROSTER, new ArenaOpeningGate(DUE).sample(DUE, INVISIBLE, broken));
        }
    }

    @Test void combatLossCannotRestartCountdownOrResetClock() {
        var one = new Roster(1, 1, 0, 0, 0, true);
        assertEquals(OPEN, gate.sample(DUE, one, one));
        assertEquals(OPEN, gate.sample(DUE + 9, new Roster(1, 0, 0, 0, 0, false), one));
        assertEquals(9, gate.elapsed(DUE + 9));
        assertEquals(ArenaOutcome.BLUE_WIN, ArenaRules.evaluate(new ArenaRules.Snapshot(0, 0, 1, 24,
                false, false, gate.elapsed(DUE + 9), 12000, true)));
    }

    @Test void rejectOverlappingOrNegativeDiagnosticCounts() {
        assertThrows(IllegalArgumentException.class, () -> new Roster(7, 7, 5, 1, 2, true));
        assertThrows(IllegalArgumentException.class, () -> new Roster(7, 7, -1, 0, 0, true));
        assertThrows(IllegalArgumentException.class, () -> new Roster(7, 7, Integer.MAX_VALUE, 1, 1, true));
    }
}
