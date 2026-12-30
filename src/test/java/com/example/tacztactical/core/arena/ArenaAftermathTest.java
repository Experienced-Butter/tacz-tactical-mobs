package com.example.tacztactical.core.arena;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArenaAftermathTest {
    @Test void resolvedTeamsRemainVisibleForThreeSecondsAtTwentyTicksPerSecond() {
        assertEquals(60, ArenaRules.RESULT_LINGER_TICKS);
        assertEquals(3.0, ArenaRules.RESULT_LINGER_TICKS / 20.0, 1e-12);
    }
}
