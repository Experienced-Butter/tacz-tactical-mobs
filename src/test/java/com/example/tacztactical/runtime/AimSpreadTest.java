package com.example.tacztactical.runtime;

import com.example.tacztactical.core.AccuracyModel;
import com.example.tacztactical.core.AccuracyModel.Input;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.team.ShortRangePolicy;
import com.example.tacztactical.integration.tacz.TaczGunAdapter.Ads;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static com.example.tacztactical.core.Role.*;
import static org.junit.jupiter.api.Assertions.*;

class AimSpreadTest {
    private static Input settled(Role role, double distance, int shots) {
        return new Input(role, role.defaultWeapon(), distance, 0, 30, 1, 0, 0, false, shots, false);
    }

    @Test void clearShortBurstsStayTightButAreNotPerfect() {
        var random = new Random(53);
        for (var role : Role.values()) {
            double distance = FireControl.range(role);
            double first = AccuracyModel.errorDegrees(settled(role, distance, 0));
            assertTrue(first > 0 && first <= .60);
            for (int shots = 0; shots <= 2; shots++) {
                var input = settled(role, distance, shots);
                double bound = AccuracyModel.errorDegrees(input);
                assertTrue(bound <= .75);
                for (int i = 0; i < 100; i++) {
                    var aim = AccuracyModel.sample(input, random, false);
                    assertEquals(bound, aim.spreadDegrees());
                    assertTrue(aim.magnitudeDegrees() > 0 && aim.magnitudeDegrees() <= bound + 1e-12);
                }
            }
        }
        assertEquals(.29, AccuracyModel.errorDegrees(settled(RIFLEMAN, 20, 0)), 1e-10);
        assertEquals(.54, AccuracyModel.errorDegrees(settled(MACHINE_GUNNER, 45.53, 0)), 1e-10);
        assertEquals(1.10, AccuracyModel.errorDegrees(settled(MACHINE_GUNNER, 45.53, 8)), 1e-10);
    }

    @Test void earlyAimMovementDamageAndRecoilStillCostAccuracy() {
        var gun = MACHINE_GUNNER.defaultWeapon();
        double settled = AccuracyModel.errorDegrees(settled(MACHINE_GUNNER, 45, 0));
        var early = new Input(MACHINE_GUNNER, gun, 45, 0, 10, 1, 0, 0, false, 0, false);
        var moving = new Input(MACHINE_GUNNER, gun, 45, .1, 10, 1, 0, 0, true, 0, false);
        var hurt = new Input(MACHINE_GUNNER, gun, 45, .1, 10, .8, 1, .5, true, 2, false);
        var extreme = new Input(MACHINE_GUNNER, gun, 45, .3, 10, 0, 1, 1, true, 30, false);
        assertTrue(settled < AccuracyModel.errorDegrees(early));
        assertTrue(AccuracyModel.errorDegrees(early) < AccuracyModel.errorDegrees(moving));
        assertTrue(AccuracyModel.errorDegrees(moving) < AccuracyModel.errorDegrees(hurt));
        assertTrue(AccuracyModel.errorDegrees(hurt) < AccuracyModel.errorDegrees(extreme));
        assertEquals(2.25, AccuracyModel.errorDegrees(extreme));
    }

    @Test void operatorFlagIsNotProofOfNativeAds() {
        assertTrue(new Ads(true, 1, true).ready());
        assertFalse(new Ads(false, 1, true).ready());
        assertFalse(new Ads(true, 1, false).ready()); // e.g. airborne hip-fire override
        for (float progress : new float[]{0, .5F, Math.nextDown(1F), Math.nextUp(1F), Float.NaN, Float.POSITIVE_INFINITY})
            assertFalse(new Ads(true, progress, true).ready());
    }

    @Test void warningIsNotAnAlternativeRouteToLiveAreaFire() {
        for (var role : new Role[]{SNIPER, BOUNTY_HUNTER}) {
            var first = new Input(role, role.defaultWeapon(), 35, 0, 30, 1, 0, 0, false, 0, true);
            for (boolean suppress : new boolean[]{true, false}) {
                var warning = AccuracyModel.sample(first, new Random(42), suppress);
                assertFalse(warning.allowLiveRound());
                assertEquals(8, warning.magnitudeDegrees());
                assertEquals(0, warning.spreadDegrees());
            }
            assertFalse(FireControl.areaAllowed(role, false, false, 35));
            assertTrue(FireControl.areaAllowed(role, true, false, 35));
        }
    }

    @Test void areaFireKeepsDistinctControlledHorizontalDispersion() {
        var random = new Random(52);
        var input = settled(MACHINE_GUNNER, 45, 2);
        assertEquals(AccuracyModel.sampleArea(2, new Random(53)), AccuracyModel.sample(input, new Random(53), true));
        assertEquals(2.6, AccuracyModel.sampleArea(0, random).spreadDegrees());
        assertEquals(4, AccuracyModel.sampleArea(30, random).spreadDegrees());
        boolean outsideAimDisk = false;
        for (int i = 0; i < 512; i++) {
            var area = AccuracyModel.sampleArea(i % 30, random);
            assertTrue(area.allowLiveRound());
            assertTrue(Math.abs(area.yawDegrees()) <= area.spreadDegrees());
            assertTrue(Math.abs(area.pitchDegrees()) <= area.spreadDegrees() * .45);
            outsideAimDisk |= area.magnitudeDegrees() > AccuracyModel.MAX_ERROR_DEGREES;
        }
        assertTrue(outsideAimDisk);
    }

    @Test void bothReportRoutesRejectDistantShortGunsIncludingWoundedSuppression() {
        for (Role role : new Role[]{ASSAULTER, SHOTGUNNER}) {
            double cap = role == ASSAULTER ? 27 : 18;
            assertEquals(cap, FireControl.shortAreaRange(role));
            for (boolean directional : new boolean[]{false, true}) {
                assertTrue(FireControl.areaAllowed(role, false, directional, cap));
                for (double distance : new double[]{.2, Math.nextUp(cap), 52.79, 55.93, 65.05, Double.NaN, Double.POSITIVE_INFINITY})
                    assertFalse(FireControl.areaAllowed(role, true, directional, distance));
            }
            assertFalse(ShortRangePolicy.directional(true, true, 15, 15, 53, FireControl.shortAreaRange(role), false));
            assertFalse(ShortRangePolicy.directional(false, true, 15, 15, 10, FireControl.shortAreaRange(role), true));
            assertFalse(ShortRangePolicy.directional(true, true, 5, 15, cap, FireControl.shortAreaRange(role), false));
        }
        assertTrue(FireControl.areaAllowed(MACHINE_GUNNER, true, false, 45));
        assertFalse(FireControl.areaAllowed(MACHINE_GUNNER, true, true, 10));
    }

    @Test void traceUsesTheSampleSentToEachTrigger() throws IOException {
        // Source boundary, not a world simulation: assert the checks and measurements on both real call sites.
        String code = Files.readString(Path.of("src/main/java/com/example/tacztactical/runtime/FireControl.java"));
        String direct = code.substring(code.indexOf("private static Outcome fire("), code.indexOf("private static void relocate("));
        String area = code.substring(code.indexOf("private static Outcome fireSuppression("));
        assertTrue(direct.contains("!suppress && !ads.ready()"));
        assertTrue(direct.contains("return Outcome.WARNING;"));
        assertTrue(direct.indexOf("return Outcome.WARNING;") < direct.indexOf("TaczGunAdapter.shoot("));
        assertTrue(direct.contains("\"intent\", suppress ? \"SUPPRESSIVE\" : \"AIMED_FIRE\""));
        assertTrue(area.contains("!areaAllowed(m.role, m.warned, directional, delta.length())"));
        assertTrue(area.contains("!clearDirection(aimPoint, end,"));
        assertTrue(area.contains("\"intent\", directional ? \"DIRECTIONAL_FIRE\" : \"SUPPRESSIVE\""));
        assertFalse(area.contains("AIMED_FIRE"));
        for (String route : new String[]{direct, area}) {
            int fired = route.indexOf("TaczGunAdapter.shoot(p, yaw, pitch)");
            assertTrue(fired > 0);
            for (String axis : new String[]{"yaw", "pitch"}) assertTrue(route.substring(0, fired).contains("+ aim." + axis + "Degrees()"));
            String trace = route.substring(fired);
            assertTrue(trace.contains("\"spreadDegrees\", aim.spreadDegrees()"));
            assertTrue(trace.contains("\"aimErrorDegrees\", aim.magnitudeDegrees()"));
            assertTrue(trace.contains("\"adsReady\", ads.ready()"));
        }
    }
}
