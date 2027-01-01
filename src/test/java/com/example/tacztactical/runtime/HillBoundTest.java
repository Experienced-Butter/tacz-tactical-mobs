package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class HillBoundTest {
    private static final Vec3 START = new Vec3(.5, 68, .5), EYE = START.add(0, 1.62, 0);
    private static final Vec3 REPORT = new Vec3(49.15, 71.62, .5);
    private static final UUID TARGET = new UUID(0, 1), CAPTAIN = new UUID(0, 2);
    private static final Foot TUCK = new Foot(8, 70, 0);
    private static final List<HillBound.Step> STEPS = List.of(new HillBound.Step(TUCK, 9));

    // Two traversable contours; the last rise protects the abdomen but not the eye.
    private static Field hill(int lip) {
        return new Field() {
            private int height(int x) { return x < 1 ? 68 : x < 3 ? 69 : x < lip ? 70 : 71; }
            public boolean hard(int x, int y, int z) { return y < height(x); }
            public boolean walkable(Foot f) { return f.y() == height(f.x()); }
        };
    }

    private static LongGunStandoff line(List<Vec3> screens) {
        return LongGunStandoff.limits(START, REPORT, 42, START, screens, List.of(CoverFront.point(REPORT)));
    }

    @Test void frontMustActuallyAdvanceBeforeTheRearGunCanEnterRange() {
        var field = hill(11);
        var post = new ForwardHold();
        var report = new ShortRangeCombat.Contact(REPORT, true, 99, true);
        assertNull(post.begin(field, TARGET, START, report, 100, 31, 0, f -> true, f -> true));
        var screen = post.beginSlope(field, List.of(new HillBound.Step(new Foot(10, 70, 0), 11)),
                TARGET, START, report, 100, 31, 0, f -> true, false);
        assertEquals(new Vec3(10.5, 70, .5), screen);
        assertTrue(post.claims(screen, 108));
        assertFalse(post.assigned(109));
        assertNull(HillBound.station(field, STEPS, START, EYE, REPORT, 42, line(List.of(START)), null,
                g -> g, eye -> true, g -> g));
        var limits = line(List.of(screen));
        assertNull(SupportStation.find(SupportStation.Mode.RECONTACT, START, EYE, REPORT, 42, limits,
                g -> new Vec3(g.x, 70, g.z), g -> true, eye -> true, g -> g));
        var route = HillBound.station(field, STEPS, START, EYE, REPORT, 42, limits, null,
                g -> g, eye -> eye.y > 71 && !field.hard(11, (int) eye.y, 0), g -> g);
        assertNotNull(route);
        assertEquals(CoverField.center(TUCK), route.goal());
        assertTrue(START.subtract(REPORT).horizontalDistance() > 46);
        assertTrue(route.goal().add(EYE.subtract(START)).distanceTo(REPORT) < 42);
        assertTrue(CoverSide.screenedStep(field, TUCK, CoverFront.point(REPORT)));
    }

    @Test void scoutNeedsFreshPrimaryVisualAFreeSlotAndAnOutsideEndpoint() {
        var post = new ForwardHold();
        for (var contact : List.of(new ShortRangeCombat.Contact(REPORT, false, 99, true),
                new ShortRangeCombat.Contact(REPORT, true, 87, true), new ShortRangeCombat.Contact(REPORT, true, 99, false)))
            assertNull(post.beginSlope(hill(9), STEPS, TARGET, START, contact, 100, 31, 0, f -> true, true));
        var fresh = new ShortRangeCombat.Contact(REPORT, true, 99, true);
        assertNull(post.beginSlope(hill(9), STEPS, TARGET, START, fresh, 100, 41, 0, f -> true, true));
        assertNull(post.beginSlope(hill(9), STEPS, TARGET, START, fresh, 100, 31, 0, f -> false, true));
        assertNotNull(post.beginSlope(hill(9), STEPS, TARGET, START, fresh, 100, 31, 0, f -> true, true));
        assertNull(post.beginSlope(hill(9), STEPS, TARGET, START, fresh, 101, 31, 0, f -> true, true));
    }

    @Test void badTravelOrGeometryNeverRequestsAPath() {
        for (var step : List.of(new HillBound.Step(new Foot(8, 73, 0), 10),
                new HillBound.Step(TUCK, 13), new HillBound.Step(TUCK, Double.NaN),
                new HillBound.Step(new Foot(1, 69, 0), 1), new HillBound.Step(new Foot(8, 68, 0), 8))) {
            assertNull(HillBound.find(hill(9), List.of(step), START, REPORT, f -> fail("invalid before availability"),
                    g -> fail("no path probe")));
        }
        assertNull(HillBound.find(hill(12), STEPS, START, REPORT, f -> true, g -> g)); // distant obstacle
        assertNull(HillBound.find(hill(8), List.of(new HillBound.Step(new Foot(8, 71, 0), 9)),
                START, REPORT, f -> true, g -> g)); // exposed crest
    }

    @Test void unreachableOccupiedBlockedOrOutOfRangeCannotReceiveAStation() {
        var limits = line(List.of()); // no fit short gun, distant reports
        Function<Vec3, Vec3> never = g -> fail("not a path candidate");
        assertNull(HillBound.station(hill(9), STEPS, START, EYE, REPORT, 42, limits, null, g -> null, e -> true, never));
        assertNull(HillBound.station(hill(9), STEPS, START, EYE, REPORT, 42, limits, null, g -> g, e -> false, never));
        assertNull(HillBound.station(hill(9), STEPS, START, EYE, REPORT, 40, limits, null, g -> g, e -> true, never));
        assertNull(HillBound.station(hill(9), STEPS, START, EYE, REPORT, 42, limits, null, g -> g, e -> true, g -> null));
        assertFalse(HillBound.timely(10, 0, 110));
        assertFalse(HillBound.timely(11, .1, 110));
        assertFalse(HillBound.timely(13, .4, 110));
        assertTrue(HillBound.timely(11, .2, 110));
    }

    @Test void rejectionAndQuietGapCanLeadToMovementButNotToAFireReceipt() {
        var gap = new SupportStation.Gap();
        for (int t = 100; t < 140; t++) assertNull(gap.observe(t, CAPTAIN, TARGET, REPORT, t, 93, false));
        var point = gap.observe(140, CAPTAIN, TARGET, REPORT, 140, 93, false);
        assertFalse(SupportStation.distant(EYE.distanceTo(point), 42, true, true, true));
        assertTrue(SupportStation.distant(EYE.distanceTo(point), 42, true, false, true));
        assertFalse(SupportStation.distant(EYE.distanceTo(point), 42, false, false, true));
        assertTrue(SupportStation.probeSlot(false, 140, 0, 140, 140));
        assertFalse(SupportStation.probeSlot(true, 140, 0, 140, 140));
        var station = HillBound.station(hill(9), STEPS, START, EYE, point, 42, line(List.of()), null,
                g -> g, e -> true, g -> g);
        assertNotNull(station);
        var leg = new SupportStation.Leg(SupportStation.Mode.RECONTACT, 140, -1, CAPTAIN, TARGET, point, null, 93, false);
        assertFalse(leg.mayCover(-1, true, true));
        assertEquals(station.goal(), SupportStation.lookPoint(leg.mode(), point, station.goal()));
        assertEquals("timeout", leg.stop(250, CAPTAIN, TARGET, null, -1, true, true, false, 93));
        assertNull(gap.observe(141, CAPTAIN, TARGET, REPORT, 141, 94, false));
    }

    @Test void healthyRifleOnlyNotCriticalOrBusyMembers() {
        var category = java.util.Arrays.stream(WeaponCategory.values()).filter(c -> c != WeaponCategory.CLOSE).findFirst().orElseThrow();
        assertFalse(SupportStation.eligible(Role.MACHINE_GUNNER, category, true, false, true, 63, false));
        assertFalse(SupportStation.eligible(Role.RIFLEMAN, category, true, true, true, 18, true));
        assertFalse(SupportStation.eligible(Role.RIFLEMAN, category, true, true, true, 0, false));
        assertTrue(SupportStation.eligible(Role.RIFLEMAN, category, true, true, true, 18, false));
        assertFalse(HillBound.allowed(true, true, false, false, 17, false));
        assertFalse(HillBound.allowed(true, true, true, true, 17, false));
        assertFalse(HillBound.allowed(true, true, true, false, 17, true));
        assertFalse(HillBound.allowed(true, true, true, false, 0, false));
        assertTrue(HillBound.allowed(true, true, true, false, 30, false));
    }

    @Test void routeProbesAreBounded() {
        var calls = new AtomicInteger();
        assertNull(HillBound.find(hill(9), java.util.Collections.nCopies(10, STEPS.getFirst()), START, REPORT,
                f -> true, g -> { calls.incrementAndGet(); return null; }));
        assertEquals(SupportStation.MAX_PATHS, calls.get());
    }
}
