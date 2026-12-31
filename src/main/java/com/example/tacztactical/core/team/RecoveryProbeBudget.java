package com.example.tacztactical.core.team;

import java.util.UUID;

import static com.example.tacztactical.core.team.RecoveryDetourPolicy.SEARCHES;
import static com.example.tacztactical.core.team.RecoveryDetourPolicy.SpareWindow;
import static com.example.tacztactical.core.team.RecoveryDetourPolicy.spare;

/** Per squad. Carry only search cursors and a missed turn, never a route or a grant. */
public final class RecoveryProbeBudget {
    private enum Due { NONE, SPARE, DEPARTURE }
    private UUID focus;
    private Due due = Due.NONE;
    private int primaryOffset, spareOffset, departureOffset;

    public void begin(UUID currentFocus) {
        if (currentFocus == null || !currentFocus.equals(focus)) {
            focus = currentFocus;
            primaryOffset = spareOffset = departureOffset = 0;
            due = Due.NONE;
        }
    }

    public boolean primary(int ordinal) {
        return RecoveryDetourPolicy.probe(primaryOffset, ordinal)
                && (due == Due.NONE || ordinal - primaryOffset < SEARCHES - 1);
    }

    /** Primary candidates are streamed. Advance by the checks actually made, not a fixed three:
     * the deferred last candidate must lead the next window, even if the other pool vanished. */
    public SpareWindow spares(int primarySize, int primaryChecks, int size, int departures, boolean found) {
        int next = primaryOffset + primaryChecks;
        primaryOffset = primaryChecks > 0 && next < primarySize ? next : 0;
        int held = due == Due.DEPARTURE && departures > 0 ? 1 : 0;
        var window = spare(spareOffset, size, primaryChecks + held, found);
        spareOffset = window.next();
        return window;
    }

    public SpareWindow departures(int size, int detourChecks, boolean found) {
        var window = spare(departureOffset, size, detourChecks, found);
        departureOffset = window.next();
        return window;
    }

    /** Only a fruitless decision can owe a turn. With both queues full the unserved one
     * gets the next turn. An already accepted route always takes precedence. */
    public void finish(boolean found, boolean spareSkipped, boolean departureSkipped) {
        due = found ? Due.NONE : spareSkipped ? Due.SPARE : departureSkipped ? Due.DEPARTURE : Due.NONE;
    }
}
