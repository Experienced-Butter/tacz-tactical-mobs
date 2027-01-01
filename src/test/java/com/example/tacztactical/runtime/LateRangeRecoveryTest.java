package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.runtime.LateRangeRecovery.Gun;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.example.tacztactical.runtime.LateRangeRecovery.*;
import static com.example.tacztactical.runtime.SupportStation.Mode.LATE_RANGE;
import static org.junit.jupiter.api.Assertions.*;

class LateRangeRecoveryTest {
    private static final Vec3 FEET = new Vec3(.5, 74, .5), EYE = FEET.add(0, 1.62, 0);
    private static final Vec3 REPORT = EYE.add(0, 0, 47.34);
    private static final UUID CAPTAIN = new UUID(1, 1), TARGET = new UUID(2, 2);
    private static final Gun WITNESS = new Gun(true, false, true, true, true);
    private static final Gun WOUNDED = new Gun(false, false, true, false, false);
    private static final WeaponCategory LONG = java.util.Arrays.stream(WeaponCategory.values())
            .filter(category -> category != WeaponCategory.CLOSE).findFirst().orElseThrow();

    // A low wall across the approach, with three distinct shielded cells behind it.
    private record Wall(int z) implements Field {
        public boolean hard(int x, int y, int z) { return y == 74 && z == this.z && Math.abs(x) <= 2; }
        public boolean walkable(Foot f) { return f.y() == 74 && !hard(f.x(), f.y(), f.z()); }
    }

    private static SupportStation.Route<Vec3> route(int range, Field field, Vec3 report,
            Function<Vec3, Vec3> ground, Predicate<Vec3> lane, Function<Vec3, Vec3> path) {
        var limits = LongGunStandoff.limits(FEET, REPORT, range, null, List.of(), List.of(CoverFront.point(REPORT)));
        return find(field, FEET, EYE, report, range, limits, ground, lane, path);
    }

    private static void assertBound(int range) {
        var wall = new Wall(10);
        var leg = route(range, wall, REPORT, g -> g, eye -> eye.y > 75 && eye.distanceTo(REPORT) <= range, g -> g);
        assertNotNull(leg);
        assertEquals(leg.goal(), leg.path());
        assertEquals(9.5, leg.goal().z, 1e-6);
        assertTrue(FEET.distanceTo(leg.goal()) <= 24);
        assertTrue(CoverSide.protectedAt(wall, CoverFront.point(leg.goal()), CoverFront.point(REPORT)));
        assertFalse(outside(leg.goal().add(0, 1.62, 0), REPORT, range, List.of()));
    }

    @Test void redMgCanRecoverWithoutAnAbleCaptainOrBackup() {
        assertTrue(roster(2, false, 104, true, true));
        assertFalse(equipped(Role.CAPTAIN, LONG, false, true, 28, false, false));
        assertTrue(equipped(Role.MACHINE_GUNNER, LONG, true, true, 13, false, false));
        assertTrue(stranded(List.of(WOUNDED, WITNESS)));
        assertBound(46);
    }

    @Test void blueThreeWithNoPlanCanUseEitherLoadedGunButNotLowerSuppressionFloor() {
        assertTrue(roster(3, false, 107, true, true));
        assertTrue(stranded(List.of(new Gun(true, false, true, true, false), WITNESS, WITNESS)));
        assertTrue(equipped(Role.RIFLEMAN, LONG, true, true, 4, false, false));
        assertFalse(SupportStation.eligible(Role.RIFLEMAN, LONG, true, true, true, 4, false));
        assertTrue(equipped(Role.MACHINE_GUNNER, LONG, true, true, 25, false, false));
        assertBound(42);
        assertBound(46);
    }

    @Test void loneCaptainScreenOpeningAndContestedSlotsAreNotLateRecovery() {
        assertFalse(roster(1, false, 104, true, true));
        assertFalse(roster(4, false, 104, true, true));
        assertFalse(roster(3, true, 104, true, true));
        assertFalse(roster(3, false, 0, true, true));
        assertFalse(roster(3, false, 104, false, true));
        assertFalse(roster(3, false, 104, true, false));
        assertFalse(longRole(Role.SHOTGUNNER));
        assertFalse(longRole(Role.ASSAULTER));
    }

    @Test void unsafeUnreadyEmptyReloadingOrCloseGunCannotDepart() {
        var mg = Role.MACHINE_GUNNER;
        assertFalse(equipped(mg, LONG, true, true, 0, false, false));
        assertFalse(equipped(mg, LONG, true, true, 13, true, false));
        assertFalse(equipped(mg, LONG, false, true, 13, false, false));
        assertFalse(equipped(mg, LONG, true, false, 13, false, false));
        assertFalse(equipped(mg, LONG, true, true, 13, false, true));
        assertFalse(equipped(mg, WeaponCategory.CLOSE, true, true, 13, false, false));
    }

    @Test void noWitnessMovingAllyOrAnyInRangeGunVetoesDeparture() {
        assertFalse(stranded(List.of(WOUNDED, new Gun(true, false, true, true, false))));
        assertFalse(stranded(List.of(WOUNDED, new Gun(true, false, false, true, true))));
        assertFalse(stranded(List.of(WITNESS, new Gun(true, true, true, true, true))));
        assertFalse(stranded(List.of(WITNESS, new Gun(true, false, true, false, false))));
        assertFalse(outside(EYE, REPORT, 46, List.of(new Point(.5, EYE.y, 46.5))));
        assertFalse(outside(EYE, EYE.add(0, 0, 42), 42, List.of()));
    }

    @Test void blankFieldAndOnlyExposedSideNeverGetAPath() {
        assertNull(route(46, new Wall(40), REPORT, g -> g, e -> true, g -> fail("no cover in radius")));
        assertNull(route(46, new Wall(10), REPORT, g -> g.z > 11 ? g : null, e -> true, g -> fail("front")));
    }

    @Test void missingReportUnmappedGroundBlockedLaneAndExcessiveDistanceFailClosed() {
        var wall = new Wall(10);
        assertNull(route(46, wall, null, g -> g, e -> true, g -> g));
        assertNull(route(46, wall, REPORT, g -> null, e -> true, g -> fail("off map")));
        assertNull(route(46, wall, REPORT, g -> g, e -> false, g -> fail("blocked lane")));
        assertNull(route(46, wall, EYE.add(0, 0, 71), g -> fail("outside survey"), e -> true, g -> g));
        assertNull(route(42, new Wall(4), REPORT, g -> g, e -> true, g -> fail("still too far")));
    }

    @Test void atMostThreeDifferentVanillaPathProbesAndNoFallback() {
        var attempts = new HashSet<Vec3>();
        assertNull(route(46, new Wall(10), REPORT, g -> g, e -> true, g -> {
            assertTrue(attempts.add(g));
            return null;
        }));
        assertEquals(3, attempts.size());
    }

    @Test void firstFailureCanUseAnotherProtectedCell() {
        var attempts = new HashSet<Vec3>();
        var next = route(42, new Wall(10), REPORT, g -> g, e -> true, g -> {
            assertTrue(attempts.add(g));
            return attempts.size() == 2 ? g : null;
        });
        assertNotNull(next);
        assertEquals(2, attempts.size());
    }

    @Test void stationIsExclusiveEvenForCollidingSlotNumbers() {
        int movers = 0;
        for (long tick = 3000; tick < 3012; tick++) for (int slot : List.of(0, 4, 5)) {
            if (SupportStation.probeSlot(movers != 0, tick, slot, 3000, 3000)) movers++;
        }
        assertEquals(1, movers);
        assertFalse(SupportStation.probeSlot(false, 3000, 0, 3004, 3000));
        assertFalse(SupportStation.probeSlot(false, 3000, 0, 3000, 3016));
        assertFalse(SupportStation.dispatch(LATE_RANGE, true, true, true, true));
        assertFalse(SupportStation.dispatch(LATE_RANGE, true, false, false, false));
        assertTrue(SupportStation.dispatch(LATE_RANGE, true, true, false, false));
    }

    @Test void visualAndSilenceMustBeContinuousAndIncomingResetsTheClock() {
        var contact = new SupportStation.Contact();
        for (int t = 0; t <= 100; t++) {
            contact.tick(t, CAPTAIN, true, 104, t == 20);
            if (t < 100) assertNull(contact.mode(t, false, false, true));
        }
        assertEquals(SupportStation.Mode.STALEMATE, contact.mode(100, false, false, true));
        contact.tick(101, CAPTAIN, false, 104, false);
        assertNull(contact.mode(101, false, false, true));
        contact.tick(102, CAPTAIN, true, 104, false);
        assertNull(contact.mode(102, false, false, true));
    }

    @Test void leaseNeverGrantsWalkingFireAndStopsOnAssignmentSafetyFireOrTimeout() {
        var leg = new SupportStation.Leg(LATE_RANGE, 100, -1, CAPTAIN, TARGET, REPORT, null, 104, false);
        assertFalse(leg.walking());
        assertFalse(leg.mayCover(-1, true, true));
        assertEquals(FEET, SupportStation.lookPoint(LATE_RANGE, REPORT, FEET));
        assertNull(leg.stop(101, CAPTAIN, TARGET, null, -1, true, false, false, 104));
        assertEquals("handoff", leg.stop(101, CAPTAIN, TARGET, null, 101, true, true, false, 104));
        assertEquals("handoff", leg.stop(101, CAPTAIN, CAPTAIN, null, -1, true, false, false, 104));
        assertEquals("safety", leg.stop(101, CAPTAIN, TARGET, null, -1, false, false, false, 104));
        assertEquals("fire_resumed", leg.stop(101, CAPTAIN, TARGET, null, -1, true, false, true, 104));
        assertEquals("fire_resumed", leg.stop(101, CAPTAIN, TARGET, null, -1, true, false, false, 105));
        assertEquals("timeout", leg.observe(TARGET, REPORT.add(1, 0, 0))
                .stop(210, CAPTAIN, TARGET, null, -1, true, false, false, 104));
    }
}
