package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ContactRetreatLaneTest {
    @Test void sevenMemberOpeningRetreatUsesFullWidthCenteredSlots() {
        double[] expected = {-10.5, -7, -3.5, 0, 3.5, 7, 10.5};
        for (int slot = 0; slot < expected.length; slot++)
            assertEquals(expected[slot], GunnerBrain.retreatLane(slot, 7), 1e-9);
    }

    @Test void laneIsSymmetricUniqueAndSpacedForSquadSizes() {
        for (int n = 2; n <= 7; n++) {
            double sum = 0, previous = Double.NEGATIVE_INFINITY;
            for (int slot = 0; slot < n; slot++) {
                double lane = GunnerBrain.retreatLane(slot, n);
                sum += lane;
                if (slot > 0) assertEquals(3.5, lane - previous, 1e-9);
                previous = lane;
            }
            assertEquals(0, sum, 1e-9);
            assertEquals(0, GunnerBrain.retreatLane(0, 1), 1e-9);
        }
    }
}
