package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.WeaponCategory;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.runtime.LeaderlessAdvance.*;
import static org.junit.jupiter.api.Assertions.*;

class LeaderlessAdvanceTest {
    private static final UUID TARGET = new UUID(1, 2);
    private static final Vec3 FEET = new Vec3(0, 64, 0);
    private static final Vec3 EYE = FEET.add(0, 1.6, 0);

    @Test void acceptsOnlyIndependentLongGunsWithALoadedWeapon() {
        for (Role role : Role.values()) {
            boolean expected = role == RIFLEMAN || role == MACHINE_GUNNER || role == SNIPER;
            assertEquals(expected, eligible(role, role.defaultWeapon(), null, true, true, 1, false, 100, 88, 12), role.name());
            assertEquals(expected, wave(role, 96, 0));
        }
        assertFalse(eligible(SNIPER, WeaponCategory.CLOSE, null, true, true, 1, false, 100, 100, 12));
        assertFalse(eligible(RIFLEMAN, null, null, true, true, 1, false, 100, 100, 12));
    }

    @Test void anyPersonalVetoOrCommanderBlocksMovement() {
        var gun = RIFLEMAN.defaultWeapon();
        assertFalse(eligible(RIFLEMAN, gun, TARGET, true, true, 1, false, 100, 100, 12));
        assertFalse(eligible(RIFLEMAN, gun, null, false, true, 1, false, 100, 100, 12));
        assertFalse(eligible(RIFLEMAN, gun, null, true, false, 1, false, 100, 100, 12));
        assertFalse(eligible(RIFLEMAN, gun, null, true, true, 0, false, 100, 100, 12));
        assertFalse(eligible(RIFLEMAN, gun, null, true, true, 1, true, 100, 100, 12));
        for (long seen : new long[]{-1, 87, 101})
            assertFalse(eligible(RIFLEMAN, gun, null, true, true, 1, false, 100, seen, 12));
    }

    @Test void r19RiflesCloseTheirOwnGapButDoNotChaseWithinRange() {
        for (double distance : new double[]{43, 43.8}) {
            var report = EYE.add(distance, 0, 0);
            var point = waypoint(FEET, EYE, report, 42);
            assertNotNull(point);
            assertEquals(distance - 40, point.x, 1e-8);
            assertTrue(validGoal(FEET, point, report));
            assertNull(waypoint(point, point.add(0, 1.6, 0), report, 42));
        }
        assertNull(waypoint(FEET, EYE, EYE.add(42, 0, 0), 42));
        assertNull(waypoint(FEET, EYE, EYE.add(43, 0, 0), FireControl.range(SNIPER)));
    }

    @Test void waypointIsHorizontalForwardBoundedAndRequiresUsableEvidence() {
        var point = waypoint(FEET, EYE, EYE.add(-60, 3, 80), 42);
        assertEquals(-3.6, point.x, 1e-8);
        assertEquals(4.8, point.z, 1e-8);
        assertEquals(64, point.y);
        assertEquals(6, point.distanceTo(FEET), 1e-8);
        assertNull(waypoint(FEET, EYE, null, 42));
        assertNull(waypoint(FEET, EYE, EYE.add(1, 50, 0), 42));
        assertNull(waypoint(FEET, EYE, EYE.add(Double.NaN, 0, 0), 42));
        assertNull(waypoint(FEET, EYE, EYE.add(10, 0, 0), 0));
    }

    @Test void terrainSnapCannotCrossTheReportOrViolateHeightDistanceAndProgressBounds() {
        var report = EYE.add(50, 0, 0);
        assertTrue(validGoal(FEET, FEET.add(7, 0, 0), report));
        assertTrue(validGoal(FEET, FEET.add(2, -1, 0), report));
        assertFalse(validGoal(FEET, FEET.add(7, 1, 0), report));
        assertFalse(validGoal(FEET, FEET.add(2, 1.01, 0), report));
        assertFalse(validGoal(FEET, FEET.add(.75, 0, 0), report));
        assertFalse(validGoal(FEET, FEET.add(-2, 0, 0), report));
        assertFalse(validGoal(FEET, FEET.add(4, 0, 0), EYE.add(3, 50, 0)));
        assertFalse(validGoal(FEET, null, report));
    }

    @Test void eachSlotCanSurveyOncePerEightTicksAndAgainAtLeaseBoundary() {
        for (int slot = 0; slot < 8; slot++) {
            int count = 0;
            for (int now = 1; now <= 8; now++) {
                if (!wave(RIFLEMAN, now, slot)) continue;
                count++;
                var leg = new Leg(TARGET, FEET.add(4, 0, 0), now);
                assertEquals(Step.FOLLOW, leg.step(TARGET, now + 39, true));
                assertTrue(wave(RIFLEMAN, now + 40, slot));
                assertEquals(Step.RESURVEY, leg.step(TARGET, now + 40, true));
                assertEquals(Step.RELEASE, leg.step(TARGET, now + 41, true));
            }
            assertEquals(1, count);
        }
    }

    @Test void leaderlessDryLongGunsSelfReloadButShortOrCloseGunsUseTheirOwnRule() {
        for (Role role : Role.values()) {
            boolean expected = role == RIFLEMAN || role == MACHINE_GUNNER || role == SNIPER;
            assertEquals(expected, emptyReload(role, role.defaultWeapon(), 0), role.name());
        }
        assertFalse(emptyReload(RIFLEMAN, RIFLEMAN.defaultWeapon(), 1));
        assertFalse(emptyReload(RIFLEMAN, null, 0));
        assertFalse(emptyReload(RIFLEMAN, WeaponCategory.CLOSE, 0));
        assertFalse(emptyReload(ASSAULTER, ASSAULTER.defaultWeapon(), 0));
    }

    @Test void outOfRangeLongGunTransferUsesRealRunRatherThanWalkingWithoutFire() {
        assertEquals(MovementState.RUN, transferMode());
        assertTrue(transferMode().speedMultiplier() > MovementState.WALK.speedMultiplier());
        assertFalse(transferMode().canShoot());
    }
}
