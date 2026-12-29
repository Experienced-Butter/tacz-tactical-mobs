package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static com.example.tacztactical.core.AccuracyModel.*;
import static com.example.tacztactical.core.Role.*;
import static org.junit.jupiter.api.Assertions.*;

class AccuracyModelTest {
    private static Input baseline(Role role, boolean first) {
        return new Input(role, role.defaultWeapon(), 16, 0, 30, 1, 0, 0, false, 0, first);
    }

    @Test void boundedAndReproducible() {
        var left = new Random(42);
        var right = new Random(42);
        for (Role role : Role.values()) {
            var extreme = new Input(role, null, Double.POSITIVE_INFINITY, 30, -1, Double.NaN,
                    3, 900, true, Integer.MAX_VALUE, false);
            assertEquals(MAX_ERROR_DEGREES, errorDegrees(extreme));
            for (int i = 0; i < 128; i++) {
                var aim = sample(extreme, left);
                assertEquals(aim, sample(extreme, right));
                assertTrue(Math.hypot(aim.yawDegrees(), aim.pitchDegrees()) <= MAX_ERROR_DEGREES + 1e-12);
            }
        }
    }

    @Test void eachPenaltyMattersAndAimSaturates() {
        double base = errorDegrees(baseline(RIFLEMAN, false));
        var gun = WeaponCategory.MID;
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 30, 0, 30, 1, 0, 0, false, 0, false)));
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 16, .1, 30, 1, 0, 0, false, 0, false)));
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 16, 0, 10, 1, 0, 0, false, 0, false)));
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 16, 0, 30, .5, 0, 0, false, 0, false)));
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 16, 0, 30, 1, .5, 0, false, 0, false)));
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 16, 0, 30, 1, 0, .5, false, 0, false)));
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 16, 0, 30, 1, 0, 0, true, 0, false)));
        assertTrue(base < errorDegrees(new Input(RIFLEMAN, gun, 16, 0, 30, 1, 0, 0, false, 3, false)));
        assertEquals(base, errorDegrees(new Input(RIFLEMAN, gun, 16, 0, 100, 1, 0, 0, false, 0, false)));
        assertTrue(base > errorDegrees(baseline(SNIPER, false)));
        assertTrue(base < errorDegrees(baseline(MACHINE_GUNNER, false)));
    }

    @Test void warningIsAnExplicitSafetyGateNotAnAccuracyRoll() {
        var random = new Random(21);
        for (Role role : Role.values()) {
            var first = sample(baseline(role, true), random);
            assertEquals(role == SNIPER || role == BOUNTY_HUNTER, first.forcedMiss());
            assertEquals(!first.forcedMiss(), first.allowLiveRound());
            assertTrue(sample(baseline(role, false), random).allowLiveRound());
        }
    }
}
