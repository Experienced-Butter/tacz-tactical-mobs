package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BeliefFieldTest {
    @Test void delayedReportDuringSweepMatchesFullSweepOnEitherSideOfCursor() {
        for (int source = 0; source < 2; source++) {
            var sliced = new BeliefField(2, 1, 0);
            var full = new BeliefField(2, 1, 0);
            assertEquals(1, sliced.advance(10, 1));
            for (var grid : new BeliefField[]{sliced, full}) {
                grid.observe(source, 0, 1, 0);
                grid.advance(10, 2);
                assertEquals(10, grid.publishedTick());
                assertEquals(.792, grid.sample(source, 0), 1e-12);
                assertEquals(.108, grid.sample(1 - source, 0), 1e-12);
                assertEquals(.9, grid.sample(0, 0) + grid.sample(1, 0), 1e-12);
            }
            for (int x = 0; x < 2; x++) assertEquals(full.sample(x, 0), sliced.sample(x, 0));
        }
    }

    @Test void replayDoesNotRestartSweepOrAgePendingReportsTwice() {
        var grid = new BeliefField(3, 1, 20);
        grid.advance(30, 2);
        grid.observe(0, 0, .8, 30); // Next-frame contact, already scanned.
        grid.observe(2, 0, 1, 10); // Older than the published frame: invalidate the partial sweep.
        assertEquals(2, grid.advance(30, 2));
        assertEquals(20, grid.publishedTick());
        grid.observe(2, 0, 1, 10); // Identical input cannot keep resetting progress.
        assertEquals(1, grid.advance(30, 1));
        assertEquals(30, grid.publishedTick());
        assertEquals(.8, grid.sample(0, 0), 1e-12);
        assertEquals(.9 * .108, grid.sample(1, 0), 1e-12);
        assertEquals(.9 * .792, grid.sample(2, 0), 1e-12);
    }

    @Test void aFreshContactDoesNotAgeWhileCatchingUpOnOldFrames() {
        var grid = new BeliefField(2, 1, 0);
        grid.observe(0, 0, 0.9, 100);
        grid.observe(0, 0, 1, 50);
        assertEquals(.9, grid.sample(0, 0));
        assertEquals(20, grid.advance(100, 30));
        assertEquals(.9, grid.sample(0, 0));
        assertEquals(0.0, grid.sample(1, 0));
        grid.advance(110, 2);
        assertTrue(grid.sample(1, 0) > 0);
    }

    @Test void publishedSnapshotsAreIndependentOfBudget() {
        var sliced = new BeliefField(5, 3, 100);
        var full = new BeliefField(5, 3, 100);
        for (var grid : new BeliefField[]{full, sliced}) grid.observe(1, 1, 1, 100);
        assertEquals(0, sliced.advance(109, 30));
        assertEquals(14, sliced.advance(110, 14));
        assertEquals(1.0, sliced.sample(1, 1));
        assertEquals(0.0, sliced.sample(2, 1));
        assertEquals(1, sliced.advance(110, 30));
        assertTrue(sliced.sample(2, 1) > 0);
        assertTrue(sliced.sample(1, 1) < 1);
        for (int i = 0; i < 30; i++) assertEquals(1, sliced.advance(130, 1));
        assertEquals(45, full.advance(130, 100));
        for (int x = 0; x < 5; x++) for (int z = 0; z < 3; z++) assertEquals(full.sample(x, z), sliced.sample(x, z));
        assertEquals(130, sliced.publishedTick());
    }

    @Test void wallsBlockDiffusionAndOpeningAllowsIt() {
        var field = new BeliefField(3, 3, 0);
        for (int z = 0; z < 3; z++) field.setPassable(1, z, false);
        field.observe(0, 1, 1, 0);
        field.advance(40, 36);
        assertEquals(0.0, field.sample(2, 1));
        field.setPassable(1, 0, true);
        field.advance(80, 36);
        assertTrue(field.sample(2, 1) > 0);
        field.advance(2000, 2000);
        assertTrue(field.scoutCandidate().isEmpty());
    }

    @Test void lowCoverageWinsAndAReportedCellSurvivesSwap() {
        var field = new BeliefField(2, 1, 30);
        field.observe(0, 0, 0.5, 30);
        field.observe(1, 0, 0.5, 20);
        assertEquals(0.45, field.sample(1, 0), 1e-9);
        assertEquals(0, field.scoutCandidate().orElseThrow().x());
        field.setCoverage(0, 0, 1);
        assertEquals(1, field.scoutCandidate().orElseThrow().x());
        field.advance(40, 1);
        field.observe(0, 0, .8, 40);
        field.advance(40, 1);
        assertTrue(field.sample(0, 0) >= .8);
        field.setPassable(1, 0, false);
        assertTrue(field.scoutCandidate().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new BeliefField(Integer.MAX_VALUE, 3, 0));
    }
}
