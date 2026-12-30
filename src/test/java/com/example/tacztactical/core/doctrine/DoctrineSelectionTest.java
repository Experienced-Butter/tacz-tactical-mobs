package com.example.tacztactical.core.doctrine;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.random.RandomGenerator;

import static com.example.tacztactical.core.doctrine.DoctrineSelection.choose;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static org.junit.jupiter.api.Assertions.*;

class DoctrineSelectionTest {
    private record Draw(double value) implements RandomGenerator {
        @Override public long nextLong() { throw new AssertionError("expected a fractional draw"); }
        @Override public double nextDouble() { return value; }
    }

    @Test void seededDrawsFollowDefaultProportions() {
        var rng = new Random(0x51A7);
        var counts = new EnumMap<TacticalDoctrine, Integer>(TacticalDoctrine.class);
        int draws = 38_000;
        for (int i = 0; i < draws; i++) counts.merge(choose(null, null, rng).orElseThrow(), 1, Integer::sum);
        DoctrineCatalog.defaultWeights().forEach((doctrine, weight) ->
                assertEquals(weight / 9.5, counts.get(doctrine) / (double) draws, .012, doctrine.id()));
    }

    @Test void explicitOverrideAndInheritedWeightMeetAtHalfOpenBoundary() {
        var enabled = List.of(ASSAULT, LINE_INFANTRY, ASSAULT);
        var weights = Map.of(LINE_INFANTRY, 2.0, OVERWATCH, 9999.0);
        assertEquals(LINE_INFANTRY, choose(enabled, weights, new Draw(0)).orElseThrow());
        assertEquals(LINE_INFANTRY, choose(enabled, weights, new Draw(Math.nextDown(.5))).orElseThrow());
        assertEquals(ASSAULT, choose(enabled, weights, new Draw(.5)).orElseThrow());
        assertEquals(ASSAULT, choose(enabled, weights, new Draw(Math.nextDown(1.0))).orElseThrow());
    }

    @Test void nullOrEmptyInputsEnableDefaultsAndNullRandomIsSafe() {
        assertTrue(choose(null, null, null).isPresent());
        assertEquals(OVERWATCH, choose(List.of(), Map.of(), new Draw(.99)).orElseThrow());
        assertEquals(FIRE_SUPPORT, choose(List.of(FIRE_SUPPORT), null, null).orElseThrow());
        assertTrue(choose(Arrays.asList((TacticalDoctrine) null), null, null).isEmpty());
    }

    @Test void invalidWeightsNeverReviveDisabledDoctrines() {
        var weights = new EnumMap<TacticalDoctrine, Double>(TacticalDoctrine.class);
        weights.put(LINE_INFANTRY, 0.0);
        weights.put(ASSAULT, -3.0);
        weights.put(FIRE_SUPPORT, Double.NaN);
        weights.put(OVERWATCH, Double.POSITIVE_INFINITY);
        assertTrue(choose(null, weights, null).isEmpty());
        weights.put(OVERWATCH, null);
        assertTrue(choose(List.of(), weights, null).isEmpty());
        weights.put(OVERWATCH, Double.MIN_VALUE);
        assertEquals(OVERWATCH, choose(null, weights, new Draw(0)).orElseThrow());
        assertTrue(choose(List.of(LINE_INFANTRY, ASSAULT, FIRE_SUPPORT), weights, null).isEmpty());
    }

    @Test void orderDuplicatesAndNullEntriesDoNotReweightOrMutateInputs() {
        var noisy = Arrays.asList(OVERWATCH, null, FIRE_SUPPORT, OVERWATCH);
        var weights = new EnumMap<>(DoctrineCatalog.defaultWeights());
        var a = new Random(801);
        var b = new Random(801);
        for (int i = 0; i < 512; i++) {
            assertEquals(choose(List.of(FIRE_SUPPORT, OVERWATCH), null, a), choose(noisy, weights, b));
        }
        assertEquals(Arrays.asList(OVERWATCH, null, FIRE_SUPPORT, OVERWATCH), noisy);
        assertEquals(DoctrineCatalog.defaultWeights(), weights);
    }

    @Test void equalExtremeWeightsRemainSelectableWithoutOverflowOrUnderflow() {
        for (double v : new double[]{Double.MIN_VALUE, Double.MAX_VALUE}) {
            var weights = Map.of(ASSAULT, v, FIRE_SUPPORT, v);
            var enabled = List.of(ASSAULT, FIRE_SUPPORT);
            assertEquals(ASSAULT, choose(enabled, weights, new Draw(.25)).orElseThrow());
            assertEquals(FIRE_SUPPORT, choose(enabled, weights, new Draw(.75)).orElseThrow());
        }
    }
}
