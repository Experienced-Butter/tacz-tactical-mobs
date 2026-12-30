package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ArenaFiftyBlockOpeningTest {
    @Test void arenaTargetsFiftyBlocksAndSurveyCoversBothStartingAreas() {
        assertTrue(ArenaDirector.ARENA_MIN_OPENING_BLOCKS <= 50);
        assertTrue(ArenaDirector.ARENA_MAX_OPENING_BLOCKS >= 50);
        assertEquals(50.0, ArenaDirector.ARENA_PREFERRED_OPENING_BLOCKS);
        // Candidate anchors sit six cells inside the survey edge; opposing diagonals exceed 50.
        assertTrue(TerrainSurvey.ARENA_RADIUS - 6 >= 30);
        assertTrue(TerrainSurvey.ARENA_RADIUS <= 63, "TerrainSurvey hard limit");
    }
}
