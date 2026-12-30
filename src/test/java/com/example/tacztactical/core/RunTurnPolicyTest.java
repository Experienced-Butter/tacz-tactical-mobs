package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RunTurnPolicyTest {
    @Test void windupIsFourTicksAndSharpTurnThresholdWrapsAcrossNorth() {
        assertEquals(4, RunTurnPolicy.WINDUP_TICKS);
        assertEquals(0.2, RunTurnPolicy.WINDUP_TICKS / 20.0, 1e-12);
        assertEquals(58f, RunTurnPolicy.delta(350f, 48f), 1e-4f);
        assertFalse(RunTurnPolicy.sharp(350f, 48f));
        assertTrue(RunTurnPolicy.sharp(350f, 50f));
        assertEquals(90f, RunTurnPolicy.delta(180f, -90f), 1e-4f);
        assertTrue(RunTurnPolicy.sharp(180f, -90f));
        assertTrue(RunTurnPolicy.sharp(0f, 180f));
        assertEquals(-45f, RunTurnPolicy.delta(45f, 0f), 1e-4f);
    }

    @Test void headingTurnsAtBoundedRateAndDoesNotWrapToNegativeYaw() {
        assertEquals(30f, RunTurnPolicy.turnToward(0f, 120f, 30f), 1e-4f);
        assertEquals(330f, RunTurnPolicy.turnToward(0f, -30f, 30f), 1e-4f);
        assertEquals(330f, RunTurnPolicy.turnToward(0f, -30f, 60f), 1e-4f);
        assertEquals(10f, RunTurnPolicy.turnToward(350f, 10f, 45f), 1e-4f);
        // Exactly opposite has two equal shortest directions; the signed delta picks -180.
        assertEquals(270f, RunTurnPolicy.turnToward(0f, 180f, 90f), 1e-4f);
        assertEquals(180f, RunTurnPolicy.turnToward(270f, 180f, 90f), 1e-4f);
    }
}
