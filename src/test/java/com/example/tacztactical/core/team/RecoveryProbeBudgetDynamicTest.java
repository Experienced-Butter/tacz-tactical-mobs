package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Regression coverage for search pools that move between decisions, not only fixed queues. */
class RecoveryProbeBudgetDynamicTest {
    private final RecoveryProbeBudget budget = new RecoveryProbeBudget();
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);

    private static List<Integer> chosen(int n, IntPredicate predicate) {
        return IntStream.range(0, n).filter(predicate).boxed().toList();
    }

    @Test void alternatingFocusesKeepIndependentProgressWithinTheSharedLimit() {
        var coveredA = new HashSet<Integer>();
        var coveredB = new HashSet<Integer>();
        for (int round = 0; round < 12; round++) {
            for (var focus : List.of(A, B)) {
                budget.begin(focus);
                var primary = chosen(5, budget::primary);
                assertFalse(primary.isEmpty());
                assertTrue(primary.size() <= 3);
                var spare = budget.spares(5, primary.size(), 0, 0, false);
                assertEquals(0, spare.count());
                budget.finish(false, false, false);
                (focus.equals(A) ? coveredA : coveredB).addAll(primary);
            }
        }
        assertEquals(new HashSet<>(List.of(0, 1, 2, 3, 4)), coveredA);
        assertEquals(new HashSet<>(List.of(0, 1, 2, 3, 4)), coveredB);
    }

    @Test void shrinkingPrimaryPoolRotatesInsteadOfRepeatingTheSameUnreachableCursor() {
        var covered = new HashSet<Integer>();
        for (int round = 0; round < 8; round++) {
            int size = round % 2 == 0 ? 4 : 3;
            budget.begin(A);
            var primary = chosen(size, budget::primary);
            assertTrue(primary.size() <= 3);
            assertNotNull(budget.spares(size, primary.size(), 0, 0, false));
            budget.finish(false, false, false);
            covered.addAll(primary);
        }
        assertTrue(covered.contains(3), "fourth candidate must not starve when the pool alternates 4/3");
        assertEquals(new HashSet<>(List.of(0, 1, 2, 3)), covered);
    }

    @Test void boundedFocusMemoryEvictsOldestWithoutGrowingForever() {
        var seen = new ArrayList<UUID>();
        for (int i = 0; i < 6; i++) {
            UUID focus = new UUID(0, 100 + i);
            seen.add(focus);
            budget.begin(focus);
            var primary = chosen(4, budget::primary);
            budget.spares(4, primary.size(), 0, 0, false);
            budget.finish(false, false, false);
        }
        // The first two historical focuses were evicted; returning to them starts a fresh cycle.
        budget.begin(seen.get(0));
        assertEquals(List.of(0, 1, 2), chosen(4, budget::primary));
        // A recently used focus kept its cursor rather than being reset by every switch.
        budget.spares(4, 3, 0, 0, false);
        budget.finish(false, false, false);
        budget.begin(seen.get(5));
        assertEquals(List.of(3), chosen(4, budget::primary));
    }
}
