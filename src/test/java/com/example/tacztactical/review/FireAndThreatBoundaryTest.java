package com.example.tacztactical.review;

import com.example.tacztactical.core.HitTracker;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static com.example.tacztactical.core.AccuracyModel.*;
import static com.example.tacztactical.core.WeaponCategory.*;
import static org.junit.jupiter.api.Assertions.*;

class FireAndThreatBoundaryTest {
    private static final UUID P = new UUID(1, 1), Q = new UUID(1, 2);
    private static final UUID A = new UUID(2, 1), B = new UUID(2, 2);

    @Test void deadMemberTombstonesDoNotExtendOnDuplicateOrEraseNewHits() {
        var hits = new HitTracker(3, (weapon, victim) -> 2);
        hits.recordHit(P, A, Role.CAPTAIN, CLOSE, 42, 100);
        hits.removeMember(A);
        hits.removeMember(A);
        assertEquals(0, hits.activeCounters());
        assertTrue(hits.recordHit(P, B, Role.RIFLEMAN, MID, 43, 101).counted());
        for (int pellet = 0; pellet < 16; pellet++) {
            var duplicate = hits.recordHit(P, B, Role.RIFLEMAN, MID, 42, 102);
            assertFalse(duplicate.counted());
            assertFalse(duplicate.escalated());
            assertEquals(1, duplicate.hits());
        }
        assertTrue(hits.recordHit(P, B, Role.RIFLEMAN, MID, 42, 103).escalated());
        hits.expire(104);
        assertEquals(1, hits.activeCounters());
        hits.expire(106);
        assertEquals(0, hits.activeCounters());
    }

    @Test void independentTriggersInOneTickKeepPlayerMemberAndCategorySeparate() {
        var hits = new HitTracker(1, (weapon, victim) -> 2);
        hits.recordHit(P, A, Role.RIFLEMAN, null, 0, 7);
        hits.recordHit(Q, A, Role.RIFLEMAN, UNKNOWN, 0, 7);
        hits.recordHit(P, B, Role.RIFLEMAN, UNKNOWN, 1, 7);
        hits.recordHit(P, A, Role.RIFLEMAN, MID, 2, 7);
        assertEquals(4, hits.activeCounters());
        assertEquals(new HitTracker.Result(true, 2, 2, true),
                hits.recordHit(P, A, Role.RIFLEMAN, UNKNOWN, 3, 7));
        assertFalse(hits.recordHit(P, B, Role.RIFLEMAN, MID, 3, 7).counted());
        hits.removeMember(A);
        assertEquals(1, hits.activeCounters());
        assertTrue(hits.recordHit(P, B, Role.RIFLEMAN, UNKNOWN, 4, 7).escalated());
        assertEquals(1, hits.recordHit(P, B, Role.RIFLEMAN, UNKNOWN, 4, 8).hits());
    }

    @Test void invalidHitCannotConsumeTriggerOrAdvanceClock() {
        assertThrows(IllegalArgumentException.class, () -> new HitTracker(0, HitTracker::defaultThreshold));
        var hits = new HitTracker(2, (gun, victim) -> gun == CLOSE ? 0 : 2);
        hits.recordHit(P, A, Role.RIFLEMAN, MID, 1, 10);
        assertThrows(IllegalArgumentException.class, () -> hits.recordHit(P, A, Role.RIFLEMAN, MID, 2, 9));
        assertThrows(IllegalArgumentException.class, () -> hits.recordHit(P, A, Role.RIFLEMAN, CLOSE, 2, 100));
        assertTrue(hits.recordHit(P, A, Role.RIFLEMAN, MID, 2, 11).escalated());
    }

    @Test void captainDiscountNeverTurnsASingleHitIntoAZeroThreshold() {
        for (WeaponCategory category : WeaponCategory.values()) {
            int base = HitTracker.defaultThreshold(category, Role.RIFLEMAN);
            int discounted = HitTracker.defaultThreshold(category, Role.CAPTAIN);
            assertEquals(Math.max(1, base - 1), discounted, category.name());
            var hits = new HitTracker();
            for (int i = 1; i <= discounted + 1; i++) {
                var result = hits.recordHit(P, A, Role.CAPTAIN, category, i, 0);
                assertEquals(i == discounted, result.escalated());
                assertEquals(i >= discounted, result.effectiveThreat());
            }
        }
    }

    @Test void fixedRandomSourceSeparatesWarningFromLiveDispersionEvenWithMismatchedGun() {
        var fixed = new Random(0) {
            @Override public double nextDouble() { return .25; }
            @Override public boolean nextBoolean() { return false; }
        };
        for (Role role : Role.values()) {
            boolean warning = role == Role.SNIPER || role == Role.BOUNTY_HUNTER;
            var input = new Input(role, warning ? CLOSE : SNIPER, 0, 0, 30, 1, 0, 0, false, 0, true);
            var aim = sample(input, fixed);
            if (warning) {
                assertEquals(new Aim(-WARNING_OFFSET_DEGREES, 0, true), aim);
            } else {
                // A quarter turn at sqrt(0.25) times the maximum radius.
                assertEquals(0, aim.yawDegrees(), 1e-12);
                assertEquals(BASE_DEGREES.get(role) / 2, aim.pitchDegrees(), 1e-12);
                assertTrue(aim.allowLiveRound());
            }
            // RUN is rejected by the caller, not represented by Input.walking.
            assertFalse(MovementState.RUN.canShoot() && aim.allowLiveRound());
        }
    }

    @Test void distanceAndRecoilSaturateAndMotionIsSymmetric() {
        for (WeaponCategory category : WeaponCategory.values()) {
            double range = RANGE_BLOCKS.get(category);
            double previous = 0;
            for (int step = 0; step <= 16; step++) {
                double distance = range * step / 8;
                double error = errorDegrees(new Input(Role.RIFLEMAN, category, distance, -.15, 30,
                        1, 0, 0, false, step, false));
                assertTrue(error >= previous);
                if (step > 8) assertEquals(previous, error);
                assertEquals(error, errorDegrees(new Input(Role.RIFLEMAN, category, distance, .15, 30,
                        1, 0, 0, false, step, false)));
                previous = error;
            }
        }
    }

    @Test void minimumPenaltyIsBaseErrorAndCorruptFloatsCannotCreatePerfectAim() {
        var favorable = new Input(Role.SNIPER, null, -1, 0, Integer.MAX_VALUE,
                Double.POSITIVE_INFINITY, -1, -1, false, Integer.MIN_VALUE, false);
        assertEquals(UNKNOWN, favorable.weapon());
        assertEquals(BASE_DEGREES.get(Role.SNIPER).doubleValue(), errorDegrees(favorable));
        var corrupt = new Input(Role.SNIPER, null, Double.NaN, Double.NaN, 0,
                Double.NaN, Double.NaN, Double.NaN, false, 0, false);
        assertEquals(MAX_ERROR_DEGREES, errorDegrees(corrupt));
        var aim = sample(corrupt, new Random(81));
        assertTrue(Double.isFinite(aim.yawDegrees()) && Double.isFinite(aim.pitchDegrees()));
    }
}
