package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class RecoveryProbeBudgetTest {
    private final RecoveryProbeBudget budget = new RecoveryProbeBudget();
    private static final UUID FOCUS = new UUID(0, 1);

    private record Checks(List<Integer> primary, List<Integer> spare, List<Integer> departure) {}

    private static List<Integer> chosen(int n, IntPredicate predicate) {
        return IntStream.range(0, n).filter(predicate).boxed().toList();
    }

    private Checks miss(int primary, int spare, int departure) {
        budget.begin(FOCUS);
        var p = chosen(primary, budget::primary);
        var s = budget.spares(primary, p.size(), spare, departure, false);
        var selected = chosen(spare, s::includes);
        var d = budget.departures(departure, p.size() + selected.size(), false);
        var checked = chosen(departure, d::includes);
        assertEquals(s.count(), selected.size());
        assertEquals(d.count(), checked.size());
        assertTrue(p.size() + selected.size() + checked.size() <= 3);
        budget.finish(false, spare > 0 && selected.isEmpty(), departure > 0 && checked.isEmpty());
        return new Checks(p, selected, checked);
    }

    @Test void redTailContainsThreeRejectedPrimariesAndOneUncheckedDeparture() {
        int checks = 0;
        for (int round = 0; round < 138; round++) {
            var result = miss(3, 0, 1);
            assertEquals(switch (round % 3) {
                case 0 -> List.of(0, 1, 2);
                case 1 -> List.of(0, 1);
                default -> List.of(2);
            }, result.primary());
            checks += result.departure().size();
        }
        assertEquals(92, checks); // checks only, not accepted routes
    }

    @Test void blueTailWithoutFallbacksKeepsOriginalThreeThenTwoProbes() {
        for (int i = 0; i < 70; i++) {
            assertEquals(List.of(0, 1, 2), miss(5, 0, 0).primary());
            assertEquals(List.of(3, 4), miss(5, 0, 0).primary());
        }
    }

    @Test void fullSpareWindowCannotConsumeTheLastSlotForever() {
        assertEquals(List.of(0), miss(2, 4, 3).spare());
        assertEquals(List.of(0), miss(2, 4, 3).departure());
        assertEquals(List.of(1), miss(2, 4, 3).spare());
        assertEquals(List.of(1), miss(2, 4, 3).departure());
    }

    @Test void allStableQueuesProgressUnderOneSharedLimit() {
        for (int n = 0; n <= 12; n++) {
            var p = new HashSet<Integer>();
            var s = new HashSet<Integer>();
            var d = new HashSet<Integer>();
            for (int round = 0; round < 32; round++) {
                var r = miss(n, 7, 9);
                p.addAll(r.primary());
                s.addAll(r.spare());
                d.addAll(r.departure());
            }
            assertEquals(n, p.size());
            assertEquals(7, s.size());
            assertEquals(9, d.size());
        }
    }

    @Test void disappearingDepartureDoesNotDiscardDeferredPrimary() {
        miss(3, 0, 1);
        assertEquals(List.of(0, 1), miss(3, 0, 0).primary());
        assertEquals(List.of(2), miss(3, 0, 0).primary());
        assertEquals(List.of(0, 1, 2), miss(3, 0, 0).primary());
    }

    @Test void focusChangeDropsOldOffsetsAndMissedTurn() {
        miss(7, 4, 3);
        budget.begin(new UUID(0, 2));
        assertEquals(List.of(0, 1, 2), chosen(7, budget::primary));
    }

    @Test void acceptedPrimarySuppressesBothFallbacksAndClearsDebt() {
        miss(3, 0, 1);
        budget.begin(FOCUS);
        assertEquals(List.of(0, 1), chosen(2, budget::primary));
        assertEquals(0, budget.spares(2, 2, 3, 1, true).count());
        assertEquals(0, budget.departures(1, 2, true).count());
        budget.finish(true, true, true);
        assertEquals(List.of(0, 1, 2), miss(3, 0, 1).primary());
    }

    @Test void successfulSpareSuppressesDepartureEvenWhenThereIsCapacity() {
        budget.begin(FOCUS);
        assertEquals(1, budget.spares(0, 0, 1, 5, false).count());
        assertEquals(0, budget.departures(5, 1, true).count());
        budget.finish(true, false, true);
        assertEquals(List.of(0, 1, 2), miss(3, 0, 1).primary());
    }
}
