package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.WeaponCategory.*;
import static org.junit.jupiter.api.Assertions.*;

class HitTrackerTest {
    private static final UUID P = new UUID(0, 1), Q = new UUID(0, 2), A = new UUID(0, 3), B = new UUID(0, 4);

    @Test void pelletsPenetrationAndDeathKeepOneTrigger() {
        var hits = new HitTracker();
        assertEquals(1, hits.recordHit(P, A, RIFLEMAN, CLOSE, 30, 7).hits());
        assertFalse(hits.recordHit(P, A, RIFLEMAN, CLOSE, 30, 7).counted());
        assertFalse(hits.recordHit(P, B, RIFLEMAN, CLOSE, 30, 8).counted());
        assertTrue(hits.recordHit(Q, B, RIFLEMAN, CLOSE, 30, 8).counted());
        hits.removeMember(A);
        assertEquals(1, hits.activeCounters());
        assertFalse(hits.recordHit(P, B, RIFLEMAN, CLOSE, 30, 9).counted());
        assertEquals(1, hits.recordHit(P, B, RIFLEMAN, CLOSE, 31, 9).hits());
        hits.expire(69);
        assertEquals(0, hits.activeCounters());
    }

    @Test void exactWindowAndRearming() {
        var hits = new HitTracker(10, (gun, role) -> 2);
        assertFalse(hits.recordHit(P, A, RIFLEMAN, MID, 0, 0).escalated());
        assertEquals(1, hits.recordHit(P, B, RIFLEMAN, MID, 1, 1).hits());
        assertEquals(1, hits.recordHit(P, A, RIFLEMAN, CLOSE, 2, 2).hits());
        assertTrue(hits.recordHit(P, A, RIFLEMAN, MID, 3, 9).escalated());
        var extra = hits.recordHit(P, A, RIFLEMAN, MID, 4, 9);
        assertTrue(extra.effectiveThreat());
        assertFalse(extra.escalated());
        assertEquals(1, hits.recordHit(P, A, RIFLEMAN, MID, 5, 19).hits());
        assertTrue(hits.recordHit(P, A, RIFLEMAN, MID, 6, 20).escalated());
        assertThrows(IllegalArgumentException.class, () -> hits.expire(19));
    }

    @Test void defaultThresholdsDistinguishWeaponAndVictim() {
        var hits = new HitTracker();
        assertTrue(hits.recordHit(P, A, RIFLEMAN, WeaponCategory.SNIPER, 1, 20).escalated());
        assertEquals(3, HitTracker.defaultThreshold(MID, RIFLEMAN));
        assertEquals(2, HitTracker.defaultThreshold(MID, CAPTAIN));
        assertEquals(5, HitTracker.defaultThreshold(MACHINE_GUN, RIFLEMAN));
        for (int i = 1; i <= 4; i++) {
            assertEquals(i == 4, hits.recordHit(P, A, RIFLEMAN, CLOSE, i + 1, 20 + i).escalated());
        }
    }
}
