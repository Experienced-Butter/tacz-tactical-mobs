package com.example.tacztactical.core.spawn;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.DoubleSupplier;
import java.util.stream.DoubleStream;

import static com.example.tacztactical.core.spawn.MonsterSpawnSuppression.eligible;
import static com.example.tacztactical.core.spawn.MonsterSpawnSuppression.reject;
import static org.junit.jupiter.api.Assertions.*;

class MonsterSpawnSuppressionTest {
    private static final DoubleSupplier NO_ROLL = () -> fail("Unexpected suppression roll");

    @Test void requiresEnabledNaturalHostileAndExcludesTacticalSpawns() {
        assertTrue(eligible(true, true, true, false));
        assertFalse(eligible(false, true, true, false), "disabled");
        assertFalse(eligible(true, false, true, false), "commands, spawners, chunk generation");
        assertFalse(eligible(true, true, false, false), "non-hostile or non-vanilla");
        assertFalse(eligible(true, true, true, true), "squad member");
    }

    @Test void includesExactRadiusButNotOneStepBeyond() {
        assertTrue(reject(48, 0.75, DoubleStream.of(48 * 48), () -> 0.5));
        assertTrue(reject(48, 0.75, DoubleStream.of(47 * 47), () -> 0.5));
        assertFalse(reject(48, 0.75, DoubleStream.of(Math.nextUp(48.0 * 48)), NO_ROLL));
        assertFalse(reject(5, 1, DoubleStream.of(3 * 3 + 4 * 4 + 1), NO_ROLL));
    }

    @Test void needsAtLeastOneValidNearbyMember() {
        assertFalse(reject(48, 1, DoubleStream.empty(), NO_ROLL));
        assertFalse(reject(48, 0.75, DoubleStream.of(-1, Double.NaN, Double.POSITIVE_INFINITY), NO_ROLL));
        assertTrue(reject(48, 1, DoubleStream.of(10000, 0), NO_ROLL));
    }

    @Test void endpointsAndInvalidSettingsDoNotConsumeRandomness() {
        assertFalse(reject(48, 0, DoubleStream.of(0), NO_ROLL));
        assertTrue(reject(1, 1, DoubleStream.of(1), NO_ROLL));
        assertFalse(reject(0, 1, DoubleStream.of(0), NO_ROLL));
        for (double invalid : new double[]{-0.01, 1.01, Double.NaN}) {
            assertFalse(reject(48, invalid, DoubleStream.of(0), NO_ROLL));
        }
    }

    @Test void probabilityUsesStrictThreshold() {
        assertTrue(reject(48, 0.75, DoubleStream.of(1), () -> Math.nextDown(0.75)));
        assertFalse(reject(48, 0.75, DoubleStream.of(1), () -> 0.75));
    }

    @Test void overlappingSquadsDoNotRetryAfterAPassingRoll() {
        var rolls = new AtomicInteger();
        var distances = DoubleStream.concat(DoubleStream.of(10000, 25, 36), DoubleStream.of(9, 16));
        assertFalse(reject(48, 0.75, distances, () -> rolls.getAndIncrement() == 0 ? 0.9 : 0.1));
        assertEquals(1, rolls.get());
    }
}
