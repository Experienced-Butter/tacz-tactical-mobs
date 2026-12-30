package com.example.tacztactical.core.situation;

import com.example.tacztactical.core.BeliefField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BeliefReplayTest {
    private static BeliefField replay(int slice) {
        var grid = new BeliefField(5, 5, 0);
        grid.setTerrain(1, 2, .25);
        grid.setPassable(3, 3, false);
        grid.setCoverage(2, 2, 1);
        for (int frame = 1; frame <= 12; frame++) {
            int now = frame * 10;
            grid.observe(2, 2, frame % 3 == 0 ? .45 : .95, now - 3);
            if ((frame & 1) != 0) grid.observe(0, 1, .6, now);
            assertEquals(slice, grid.advance(now, slice));
        }
        int processed = 12 * slice;
        while (grid.publishedTick() < 120) {
            int steps = grid.advance(120, slice);
            assertTrue(steps > 0 && steps <= slice);
            processed += steps;
        }
        assertEquals(300, processed);
        return grid;
    }

    @Test void repeatedObservationsSurviveBackpressureAndPublishLikeFullFrames() {
        var reference = replay(25);
        double worst = 0, total = 0;
        int different = 0, scoutChanges = 0;
        for (int slice = 1; slice <= 24; slice++) {
            var sliced = replay(slice);
            if (!reference.scoutCandidate().equals(sliced.scoutCandidate())) scoutChanges++;
            for (int z = 0; z < 5; z++) for (int x = 0; x < 5; x++) {
                double error = Math.abs(reference.sample(x, z) - sliced.sample(x, z));
                worst = Math.max(worst, error);
                total += error;
                if (error > 1e-12) different++;
            }
        }
        System.out.printf(java.util.Locale.ROOT, "replay different=%d/600 worst=%.9f MAE=%.9f scoutChanges=%d/24%n",
                different, worst, total / 600, scoutChanges);
        assertEquals(0, different);
        assertEquals(0, scoutChanges);
    }

    @Test void identicalReplayCannotReinjectDiffusedEvidence() {
        var grid = new BeliefField(2, 1, 0);
        grid.observe(0, 0, 1, 0);
        grid.advance(10, 2);
        grid.advance(20, 1);
        grid.observe(0, 0, 1, 0);
        assertEquals(.792, grid.sample(0, 0), 1e-12);
        grid.advance(20, 1);
        assertEquals(20, grid.publishedTick());
        assertEquals(.81, grid.sample(0, 0) + grid.sample(1, 0), 1e-12);
    }

    @Test void vetoAndRestartDoNotResurrectOrDropQueuedFrames() {
        for (boolean veto : new boolean[]{true, false}) {
            var grid = new BeliefField(2, 1, 0);
            grid.observe(0, 0, .9, 10);
            grid.observe(0, 0, .1, 20);
            grid.advance(20, 1);
            if (veto) {
                grid.setPassable(0, 0, false);
                grid.setPassable(0, 0, true);
            } else grid.setTerrain(1, 0, .25);
            grid.advance(20, 4);
            assertEquals(20, grid.publishedTick());
            assertEquals(veto ? 0 : .81, grid.sample(0, 0) + grid.sample(1, 0), 1e-12);
        }
    }

    @Test void strongerEvidenceInOneFrameDoesNotDependOnWhetherCellWasScanned() {
        for (int cursor = 0; cursor <= 1; cursor++) {
            var grid = new BeliefField(2, 1, 3);
            grid.observe(0, 0, .9, 5);
            grid.advance(13, cursor);
            grid.observe(0, 0, .25, 13);
            grid.advance(13, 2 - cursor);
            assertEquals(.9 * Math.pow(.9, .8), grid.sample(0, 0), 1e-12);
            assertEquals(0, grid.sample(1, 0));
        }
    }
}
