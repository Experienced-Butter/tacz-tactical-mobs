package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NearMissPolicyTest {
    @Test void moreNearBulletsCauseLongerHesitationAndAccumulate() {
        double stress = 0;
        long hold = 0, now = 100;
        for (int bullet = 1; bullet <= 4; bullet++) {
            long previous = hold;
            stress = NearMissPolicy.record(stress, 1, now, hold, 12);
            hold = NearMissPolicy.holdUntil(stress - 1, 1, now, hold, 12);
            assertEquals(bullet, stress, 1e-9);
            assertTrue(hold - now > previous - now);
        }
        assertEquals(100 + 48, hold);
        assertEquals(8, NearMissPolicy.record(8, 5, now, hold, 12), 1e-9);
    }

    @Test void pressureDecaysWhenTheWhizStopsAndZeroDisablesIt() {
        double stress = 4;
        for (int i = 0; i < 20; i++) stress = NearMissPolicy.decay(stress);
        assertTrue(stress < 1.5 && stress > 0);
        assertEquals(0, NearMissPolicy.decay(.001));
        assertEquals(60, NearMissPolicy.holdUntil(0, 1, 50, 60, 0));
        assertEquals(0, NearMissPolicy.holdUntil(0, 1, 50, 0, 12) - 62);
    }
}
