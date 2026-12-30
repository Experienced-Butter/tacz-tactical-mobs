package com.example.tacztactical.core.situation;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;

import static org.junit.jupiter.api.Assertions.*;

class FlankSweepTest {
    private record Result(int rays, int distinctPerTask, int seenAtFour, int fullAt) {}

    /** One primary, a repeated incoming shooter, four untraceable candidates, one blocker. */
    private static Result replay(boolean optimized) {
        IntPredicate inRange = i -> i != 2 && i != 4 && i != 9 && i != 11;
        var seen = new HashSet<Integer>();
        int cursor = 0, rays = 0, distinct = 0, four = 0, full = 0;
        for (int task = 1; task <= 13; task++) {
            var cast = new ArrayList<Integer>();
            if (optimized) {
                cursor = FlankSweep.scan(14, cursor, 0, 1, i -> i != 0 && inRange.test(i), cast::add);
                assertEquals(1, cast.getFirst());
                assertEquals(2, new HashSet<>(cast).size());
            } else {
                // c23e4b2: incoming consumes one slot; then the first in-cone non-primary
                // consumes the second, even when it cannot be traced or was just checked.
                cast.add(1);
                int candidate;
                do { candidate = cursor++ % 14; } while (candidate == 0);
                if (inRange.test(candidate)) cast.add(candidate);
            }
            assertTrue(cast.size() <= 2);
            rays += cast.size();
            distinct += new HashSet<>(cast).size();
            for (int i : cast) if (i != 6) seen.add(i); // occlusion known only after ray
            if (task == 4) four = seen.size();
            if (full == 0 && seen.size() == 8) full = task;
        }
        assertEquals(Set.of(1, 3, 5, 7, 8, 10, 12, 13), seen);
        return new Result(rays, distinct, four, full);
    }

    @Test void incomingDoesNotConsumeBothRaysOrStarveOtherFlanks() {
        var old = replay(false);
        var current = replay(true);
        System.out.println("mixed 13 tasks (26 slots) old=" + old + " now=" + current);
        assertTrue(current.seenAtFour > old.seenAtFour);
        assertTrue(current.fullAt > 0 && current.fullAt < old.fullAt);
        assertEquals(26, current.distinctPerTask);
    }

    @Test void overlappingObserversSpreadTheirFirstPassWithoutExtraRays() {
        int baseline = 0, spread = 0;
        for (int primary = 0; primary < 14; primary++) {
            int main = primary;
            for (boolean stagger : new boolean[]{false, true}) {
                var union = new HashSet<Integer>();
                for (int slot = 0; slot < 7; slot++) {
                    var cast = new ArrayList<Integer>();
                    FlankSweep.scan(14, 0, stagger ? slot : 0, -1, i -> i != main, cast::add);
                    assertEquals(2, cast.size());
                    assertFalse(cast.contains(main));
                    union.addAll(cast);
                }
                if (stagger) spread += union.size(); else baseline += union.size();
            }
        }
        System.out.println("first pass 7 observers, 14 primary rotations: old=" + baseline + " staggered=" + spread);
        assertEquals(14 * 2, baseline);
        assertEquals(14 * 13, spread);
    }

    @Test void cursorSurvivesWrapRosterShrinkAndSparseEligibility() {
        for (int n = 1; n <= 32; n++) {
            int cursor = 75;
            var seen = new HashSet<Integer>();
            for (int task = 0; task < n; task++) {
                var cast = new ArrayList<Integer>();
                cursor = FlankSweep.scan(n, cursor, 5, -1, i -> i % 3 == 0, cast::add);
                assertTrue(cursor > 0 && cursor <= n);
                assertEquals(Math.min(2, (n + 2) / 3), cast.size());
                seen.addAll(cast);
            }
            assertEquals((n + 2) / 3, seen.size());
        }
        assertEquals(0, FlankSweep.scan(0, 7, 2, -1, i -> fail(), i -> fail()));
        var cast = new ArrayList<Integer>();
        FlankSweep.scan(3, 1, 3, 2, i -> false, cast::add);
        assertEquals(List.of(2), cast); // a hit grants one check, not a positive result
    }
}
