package com.example.tacztactical.core.team;

import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.example.tacztactical.core.team.RecoveryDetourPolicy.SEARCHES;
import static com.example.tacztactical.core.team.RecoveryDetourPolicy.SpareWindow;
import static com.example.tacztactical.core.team.RecoveryDetourPolicy.spare;

/** Per squad. Carry only search cursors and missed turns, never a route or a grant. */
public final class RecoveryProbeBudget {
    private enum Due { NONE, SPARE, DEPARTURE }
    /** Remember a few recently used focuses, not just the last one. Alternating targets must not
     * reset each other's cursors every tick; evicting the oldest keeps this memory bounded. */
    private static final int REMEMBERED_FOCUSES = 4;
    private static final class State {
        private int primaryOffset, spareOffset, departureOffset;
        private Due due = Due.NONE;
        private boolean both;

        boolean owes(Due pool) { return both || due == pool; }
    }
    private final Map<UUID, State> states = new LinkedHashMap<>();
    private UUID focus;
    private State state = new State();
    private boolean spareAbsent, departureAbsent;

    public void begin(UUID currentFocus) {
        // Streaming callers without a final inventory retain the original one-round contract.
        spareAbsent = departureAbsent = false;
        if (currentFocus == null) {
            focus = null;
            state = new State();
            return;
        }
        if (currentFocus.equals(focus)) return;
        focus = currentFocus;
        state = states.get(currentFocus);
        if (state != null) return;
        if (states.size() >= REMEMBERED_FOCUSES) {
            states.remove(states.keySet().iterator().next());
        }
        state = new State();
        states.put(currentFocus, state);
    }

    public boolean primary(int ordinal) {
        return RecoveryDetourPolicy.probe(state.primaryOffset, ordinal)
                && (state.due == Due.NONE || ordinal - state.primaryOffset < SEARCHES - 1);
    }

    /** At most this one item may be held locally until the two fallback pools are known. */
    public boolean deferredPrimary(int ordinal) {
        return state.due != Due.NONE && ordinal >= state.primaryOffset && ordinal - state.primaryOffset == SEARCHES - 1;
    }

    /** Optional, once per round after streaming and before spares(), even with no deferred item.
     * Return the last slot to primary if no owed queue is present. Absence retains the turn
     * and cursor, not a reservation. A competing queue can still use any remaining capacity. */
    public boolean resolvePools(int spares, int departures) {
        spareAbsent = spares == 0;
        departureAbsent = departures == 0;
        return state.due != Due.NONE && (spareAbsent || !state.owes(Due.SPARE))
                && (departureAbsent || !state.owes(Due.DEPARTURE));
    }

    /** Primary candidates are streamed. Advance by the checks actually made, not a fixed three:
     * the deferred last candidate must lead the next window, even if the other pool vanished. */
    public SpareWindow spares(int primarySize, int primaryChecks, int size, int departures, boolean found) {
        if (primarySize <= 0) {
            state.primaryOffset = 0;
        } else if (primaryChecks > 0) {
            int next = state.primaryOffset + primaryChecks;
            state.primaryOffset = next < primarySize ? next : 0;
        } else if (state.primaryOffset >= primarySize) {
            // The streamed pool shrank under an old cursor. This round cannot see its tail;
            // rotate by one so the next larger/mobile pool starts inside the valid range.
            state.primaryOffset = (state.primaryOffset % primarySize + 1) % primarySize;
        }
        // Only a present departure queue reserves a slot; this keeps the original sharing rule.
        int held = state.due == Due.DEPARTURE && departures > 0 ? 1 : 0;
        var window = spare(state.spareOffset, size, primaryChecks + held, found);
        if (!spareAbsent || found) state.spareOffset = window.next();
        return window;
    }

    public SpareWindow departures(int size, int detourChecks, boolean found) {
        var window = spare(state.departureOffset, size, detourChecks, found);
        if (!departureAbsent || found) state.departureOffset = window.next();
        return window;
    }

    /** Only a fruitless decision can owe a turn. With both queues full the unserved one
     * gets the next turn. An already accepted route always takes precedence. */
    public void finish(boolean found, boolean spareSkipped, boolean departureSkipped) {
        boolean spare = !found && (spareSkipped || spareAbsent && state.owes(Due.SPARE));
        boolean departure = !found && (departureSkipped || departureAbsent && state.owes(Due.DEPARTURE));
        state.both = spare && departure;
        // Keep the older turn ahead if a second debt arose while its queue was absent.
        if (state.both && (spareAbsent || departureAbsent) && state.due != Due.NONE) return;
        state.due = spare ? Due.SPARE : departure ? Due.DEPARTURE : Due.NONE;
    }
}
