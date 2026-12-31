package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class RecoveryCoverScanTest {
    private static final List<Integer> CELLS = IntStream.range(0, 120).boxed().toList();

    @Test void onlyUsefulHideBeyondNinetySixFailedAssessmentsCanBeFound() {
        assertTrue(CoverField.scan(CELLS, null, i -> i == 96 ? i : null).isEmpty());
        var checked = new ArrayList<Integer>();
        var hides = CoverField.scan(CELLS, i -> i >= 96, i -> {
            checked.add(i);
            return i == 96 ? i : null;
        });
        assertEquals(List.of(96), hides);
        assertEquals(96, checked.size());
        assertEquals(96, checked.stream().distinct().count());
        assertEquals(CELLS.subList(96, 120), checked.subList(0, 24));
        assertEquals(CELLS.subList(0, 72), checked.subList(24, 96));
    }

    @Test void thirtyTwoCloserButUnusableHidesDoNotCrowdOutUsefulOnes() {
        assertEquals(CELLS.subList(0, 32), CoverField.scan(CELLS, null, i -> i));
        var checked = new ArrayList<Integer>();
        var hides = CoverField.scan(CELLS, i -> i >= 32, i -> {
            checked.add(i);
            return i;
        });
        assertEquals(CELLS.subList(32, 64), hides);
        assertEquals(hides, checked);
    }

    @Test void preferenceNeverSubstitutesForCoverAssessment() {
        assertTrue(CoverField.scan(CELLS, i -> true, i -> null).isEmpty());
        assertEquals(List.of(0, 1), CoverField.scan(CELLS, i -> i > 100, i -> i < 2 ? i : null));
    }

    @Test void smallPoolsAndUniformPriorityPreserveNearestOrder() {
        var small = CELLS.subList(0, 32);
        assertEquals(small, CoverField.scan(small, i -> i > 12, i -> i));
        assertEquals(small, CoverField.scan(CELLS, i -> false, i -> i));
        assertEquals(small, CoverField.scan(CELLS, i -> true, i -> i));
    }
}
