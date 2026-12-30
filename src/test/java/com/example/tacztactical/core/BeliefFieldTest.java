package com.example.tacztactical.core;

import com.example.tacztactical.core.terrain.TerrainMap;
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

    @Test void explicitDryTerrainMatchesUnconfiguredFieldExactly() {
        var plain = new BeliefField(4, 3, 0);
        var layered = new BeliefField(4, 3, 0);
        for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) layered.setTerrain(x, z, TerrainMap.Kind.GROUND);
        for (var grid : new BeliefField[]{plain, layered}) {
            grid.observe(0, 1, .8, 0);
            grid.observe(3, 2, .65, 10);
            grid.advance(70, 84);
        }
        for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) assertEquals(plain.sample(x, z), layered.sample(x, z));
        assertEquals(plain.scoutCandidate(), layered.scoutCandidate());
    }

    @Test void crossingWaterIsSymmetricAndConservesPotentialBeforeDecay() {
        for (int source = 0; source <= 1; source++) {
            var field = new BeliefField(2, 1, 0);
            field.setTerrain(0, 0, TerrainMap.Kind.WATER);
            field.observe(source, 0, 1, 0);
            field.advance(10, 2);
            assertEquals(.108 * TerrainMap.WATER_MOBILITY, field.sample(1 - source, 0), 1e-12);
            assertEquals(.9, field.sample(0, 0) + field.sample(1, 0), 1e-12);
            assertTrue(field.passable(0, 0));
        }
    }

    @Test void uncertainDryGroundOutranksWaterButWaterIsStillEligible() {
        var field = new BeliefField(2, 1, 0);
        field.setTerrain(0, 0, TerrainMap.Kind.WATER);
        field.observe(0, 0, .5, 0);
        field.observe(1, 0, .4, 0);
        assertEquals(1, field.scoutCandidate().orElseThrow().x());
        field.setCoverage(1, 0, 1);
        assertEquals(1, field.coverage(1, 0));
        assertEquals(new BeliefField.Candidate(0, 0, TerrainMap.WATER_MOBILITY), field.scoutCandidate().orElseThrow());
    }

    @Test void terrainVetoPurgesPendingEvidenceAndCanReopenAsGround() {
        for (var kind : new TerrainMap.Kind[]{TerrainMap.Kind.BLOCKED, TerrainMap.Kind.CLIFF, TerrainMap.Kind.HAZARD}) {
            var field = new BeliefField(3, 1, 0);
            field.observe(1, 0, .5, 10);
            field.setTerrain(1, 0, kind);
            field.observe(1, 0, .5, 11);
            assertFalse(field.passable(1, 0));
            assertEquals(0, field.terrain(1, 0));
            assertTrue(field.scoutCandidate().isEmpty());
            field.observe(0, 0, 1, 0);
            field.advance(50, 15);
            assertEquals(0, field.sample(1, 0));
            assertEquals(0, field.sample(2, 0));
            field.setTerrain(1, 0, TerrainMap.Kind.GROUND);
            field.advance(70, 6);
            assertTrue(field.sample(2, 0) > 0);
        }
    }

    @Test void changedTerrainRestartsPartialSweepButReplayDoesNotStarveIt() {
        var field = new BeliefField(2, 1, 0);
        field.observe(1, 0, 1, 0);
        field.advance(10, 1);
        field.setTerrain(1, 0, TerrainMap.Kind.WATER);
        field.advance(10, 1);
        assertEquals(0, field.publishedTick());
        field.setTerrain(1, 0, TerrainMap.Kind.WATER);
        field.advance(10, 1);
        assertEquals(10, field.publishedTick());
        assertEquals(.027, field.sample(0, 0), 1e-12);
        assertThrows(IllegalArgumentException.class, () -> field.setTerrain(1, 0, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> field.setTerrain(1, 0, 1.1));
    }
}
