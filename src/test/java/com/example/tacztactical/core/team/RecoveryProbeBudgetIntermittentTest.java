package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class RecoveryProbeBudgetIntermittentTest {
    private static final UUID A = new UUID(1, 1), B = new UUID(1, 2);
    private final RecoveryProbeBudget budget = new RecoveryProbeBudget();
    private record Checks(List<Integer> primary, List<Integer> spare, List<Integer> departure) {}

    // Match tryRecovery: stream first, resolve even when the deferred ordinal wasn't reached,
    // then charge either the deferred primary or the spare window before calling departures.
    private Checks round(UUID focus, int p, int s, int d, boolean inventory, boolean primarySuccess) {
        budget.begin(focus);
        var primary = new ArrayList<Integer>();
        int deferred = -1;
        for (int i = 0; i < p; i++) {
            if (budget.primary(i)) primary.add(i);
            else if (inventory && budget.deferredPrimary(i)) {
                assertEquals(-1, deferred);
                assertEquals(2, primary.size());
                deferred = i;
            }
        }
        boolean reclaim = inventory && budget.resolvePools(s, d) && deferred >= 0;
        if (reclaim) primary.add(deferred);
        var sw = budget.spares(p, primary.size(), s, d, primarySuccess);
        var spare = IntStream.range(0, s).filter(sw::includes).boxed().toList();
        if (reclaim) assertTrue(spare.isEmpty());
        var dw = budget.departures(d, primary.size() + spare.size(), primarySuccess);
        var departure = IntStream.range(0, d).filter(dw::includes).boxed().toList();
        assertEquals(sw.count(), spare.size());
        assertEquals(dw.count(), departure.size());
        assertTrue(primary.size() + spare.size() + departure.size() <= 3);
        budget.finish(primarySuccess, s > 0 && spare.isEmpty(), d > 0 && departure.isEmpty());
        return new Checks(primary, spare, departure);
    }

    private Checks miss(int p, int s, int d) { return round(A, p, s, d, true, false); }

    @Test void originalStreamingContractStillReleasesOnDisappearance() {
        round(A, 3, 0, 1, false, false);
        assertEquals(List.of(0, 1), round(A, 3, 0, 0, false, false).primary());
        assertEquals(List.of(2), round(A, 3, 0, 0, false, false).primary());
        assertEquals(List.of(0, 1, 2), round(A, 3, 0, 0, false, false).primary());
    }

    @Test void intermittentDepartureGetsARealTurnWithoutHoldingAnAbsentSlot() {
        assertTrue(miss(3, 0, 1).departure().isEmpty());
        for (int gap = 0; gap < 5; gap++) assertEquals(List.of(0, 1, 2), miss(3, 0, 0).primary());
        var served = miss(3, 0, 1);
        assertEquals(List.of(0, 1), served.primary());
        assertEquals(List.of(0), served.departure());
        assertEquals(List.of(2), miss(3, 0, 0).primary());
    }

    @Test void competingQueuesKeepTheirOwnDebtAndCursorsAcrossGaps() {
        var s = new HashSet<Integer>();
        var d = new HashSet<Integer>();
        for (int i = 0; i < 100; i++) {
            var result = miss(6, i % 3 == 0 ? 7 : 0, i % 2 == 0 ? 5 : 0);
            s.addAll(result.spare());
            d.addAll(result.departure());
        }
        assertEquals(7, s.size());
        assertEquals(5, d.size());
    }

    @Test void departureAlreadyOwedTakesPrecedenceOverSpareThatAppearedDuringGap() {
        miss(3, 0, 1);
        assertEquals(List.of(0, 1, 2), miss(3, 4, 0).primary());
        assertEquals(List.of(0), miss(3, 4, 1).departure());
        assertFalse(miss(3, 4, 1).spare().isEmpty());
    }

    @Test void primarySuccessClearsDormantAndCompetingDebtWithoutServingEither() {
        miss(3, 4, 1);
        var success = round(A, 2, 4, 0, true, true);
        assertTrue(success.spare().isEmpty());
        assertTrue(success.departure().isEmpty());
        assertEquals(List.of(0, 1, 2), miss(3, 4, 1).primary());
    }

    @Test void alternatingFocusDoesNotConsumeAnotherFocusDebt() {
        miss(3, 0, 1);
        assertEquals(3, round(B, 3, 0, 1, true, true).primary().size());
        assertEquals(3, miss(3, 0, 0).primary().size());
        assertEquals(3, round(B, 3, 0, 1, true, false).primary().size());
        assertEquals(List.of(0), miss(3, 0, 1).departure());
        assertEquals(List.of(0), round(B, 3, 0, 1, true, false).departure());
    }

    @Test void skipsAndShrinksNeverSpendAFourthCheck() {
        for (int p = 0; p <= 12; p++) for (int s = 0; s <= 6; s++) for (int d = 0; d <= 6; d++) {
            miss(p, s, d);
            miss(12 - p, 0, 0);
            miss(p, s, d);
        }
    }
}
