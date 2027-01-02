package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WoundedPolicy;
import com.example.tacztactical.core.WoundedPolicy.Mode;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class R102RedStallTest {
    @Test void proneSniperCanDefendOutsideTheAreaThreatWindowWithoutRelaxingIt() {
        var reserve = new WoundedReserve();
        for (double distance : new double[]{36.59, 42.41, 38.83}) {
            assertFalse(reserve.permits(1291, true, false, 0, distance, 60, 4, 5, () -> true, () -> false));
            boolean area = WoundedCombat.areaRole(Role.SNIPER, true, true);
            assertFalse(area);
            assertTrue(WoundedCombat.directAim(Mode.LAST_STAND, true, 0));
            assertTrue(WoundedPolicy.fire(Mode.LAST_STAND, area, true, false, distance, 60, true, true));
        }
    }

    @Test void aReportAloneCannotHoldSniperAdsOrAuthoriseARound() {
        for (var mode : Mode.values()) assertFalse(WoundedCombat.directAim(mode, false, 187));
        assertFalse(WoundedCombat.areaRole(Role.SNIPER, true, false));
        assertFalse(WoundedPolicy.fire(Mode.LAST_STAND, false, false, true, 39, 60, true, true));
        assertFalse(WoundedPolicy.fire(Mode.LAST_STAND, false, true, true, 39, 38, true, true));
        assertFalse(WoundedPolicy.fire(Mode.LAST_STAND, false, true, true, 39, 60, false, true));
        assertFalse(WoundedPolicy.fire(Mode.LAST_STAND, false, true, true, 39, 60, true, false));
    }

    @Test void rearSettlementAndOtherRolesStayIntact() {
        for (var mode : new Mode[]{Mode.REAR_SUPPRESS, Mode.STRANDED}) {
            assertFalse(WoundedCombat.directAim(mode, true, 19));
            assertTrue(WoundedCombat.directAim(mode, true, 20));
        }
        assertFalse(WoundedCombat.directAim(Mode.RETREAT, true, 100));
        assertFalse(WoundedCombat.directAim(Mode.NORMAL, true, 100));
        assertTrue(WoundedCombat.areaRole(Role.RIFLEMAN, true, true));
        assertFalse(WoundedCombat.areaRole(Role.RIFLEMAN, false, true));
    }

    private static final Vec3 HERE = new Vec3(8.5, 56, 53.5);
    private static final Field WALL = new Field() {
        public boolean hard(int x, int y, int z) { return x >= 7 && x <= 9 && z == 78 && y >= 56 && y <= 57; }
        public boolean walkable(Foot f) { return f.y() == 56 && !hard(f.x(), f.y(), f.z()); }
    };

    private static Vec3 select(ShortRangeCombat.RejectedBounds memory, int tick, Predicate<Foot> free) {
        var contact = new ShortRangeCombat.Contact(new Vec3(8.5, 57, 103.5), true, tick, true);
        return new ForwardHold().beginOpening(WALL, new UUID(102, 1), HERE, contact, tick, 10, .42,
                f -> memory.allows(HERE, CoverField.center(f), tick) && free.test(f), f -> false);
    }

    @Test void rejectedWinnerYieldsToAnotherProtectedStationOnNextSurvey() {
        var memory = new ShortRangeCombat.RejectedBounds();
        Vec3 first = select(memory, 570, f -> true);
        assertEquals(new Vec3(8.5, 56, 77.5), first);
        memory.record(HERE, first, 570);
        Vec3 next = select(memory, 578, f -> true);
        assertNotNull(next);
        assertNotEquals(first, next);
        assertEquals(77.5, next.z);
        memory.record(HERE, next, 578);
        assertFalse(memory.allows(HERE, first, 586));
        assertFalse(memory.allows(HERE, next, 586));
        assertTrue(memory.allows(HERE, first, 618));
        assertFalse(memory.allows(HERE, next, 618));
    }

    @Test void noAlternativeMeansStopNotAnUnsafeFallback() {
        var memory = new ShortRangeCombat.RejectedBounds();
        var first = select(memory, 570, f -> f.x() == 8);
        assertNotNull(first);
        memory.record(HERE, first, 570);
        assertNull(select(memory, 578, f -> f.x() == 8));
        assertNull(select(memory, 618, f -> false));
        assertEquals(first, select(memory, 618, f -> f.x() == 8));
    }

    @Test void negativeCoordinatesAreLocalToOneMoverAndOneApproach() {
        var memory = new ShortRangeCombat.RejectedBounds();
        var goal = new Vec3(-14.5, 67, -19.5);
        var here = new Vec3(-18.3, 67, -21.5);
        memory.record(here, goal, 570);
        assertFalse(memory.allows(here.add(.1, 0, 0), goal.add(.1, 0, 0), 578));
        assertTrue(memory.allows(here, goal.add(0, 1, 0), 578));
        assertTrue(memory.allows(here.add(2, 0, 0), goal, 578));
        assertTrue(new ShortRangeCombat.RejectedBounds().allows(here, goal, 578));
        assertTrue(memory.allows(here, goal, 618));
    }
}
