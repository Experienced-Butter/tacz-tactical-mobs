package com.example.tacztactical.runtime;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CoverStabilityTest {
    private static final Foot HIDE = new Foot(0, 64, 0);
    private static final Vec3 CENTER = CoverField.center(HIDE);
    private static final Point EAST = new Point(10.5, 65.62, .5);
    private static final UUID PRIMARY = new UUID(0, 1);
    private static final Field WALL = new Field() {
        @Override public boolean hard(int x, int y, int z) {
            return x == 1 && z == 0 && y >= 64 && y <= 65;
        }
        @Override public boolean walkable(Foot f) { return f.y() == 64 && !hard(f.x(), f.y(), f.z()); }
    };

    private static PeekController controller(Role role, Purpose purpose, Side side) {
        var member = new Member("test", role, HIDE, purpose);
        Optional<Peek> initial = purpose == Purpose.RELAY ? Optional.empty()
                : CoverTactics.peeks(WALL, HIDE, List.of(EAST), role).stream().filter(p -> p.side() == side).findFirst();
        var a = new Assignment(member, new Candidate("trunk", HIDE), Status.SAFE, initial,
                purpose == Purpose.RELAY ? Event.RELAY : Event.COVER_SELECT);
        return new PeekController(a, PRIMARY, EAST, 0, OrderType.HOLD);
    }

    @Test void aMovingTargetClosesTheOldLaneWithoutCancellingTheApproach() {
        var c = controller(Role.RIFLEMAN, Purpose.STATION, Side.LEFT);
        var enemies = List.of(new Point(10.5, 65.62, 5.5));
        var safe = CoverTactics.assess(WALL, HIDE, enemies);
        assertEquals(Status.SAFE, safe.status());
        assertFalse(c.committedWindow(WALL, enemies, safe));
        assertNull(c.approachFailure(11, true, false));
        assertNull(c.approachFailure(99, true, false));
        assertEquals("approach_unavailable", c.approachFailure(100, true, false));
        assertEquals("target_lost", c.approachFailure(11, false, false));
        assertEquals("new_order", c.approachFailure(11, true, true));
        assertNull(c.hiddenPeek(WALL, CENTER.add(0, 0, -1), enemies, false));
        var next = c.hiddenPeek(WALL, CENTER, enemies, false);
        assertEquals(Side.RIGHT, next.side());
        assertTrue(PeekController.corridor(WALL, HIDE, next, enemies));
        assertEquals(HIDE, c.assignment.cover().hide());
        assertEquals("trunk", c.assignment.cover().id());
    }

    @Test void aTieStaysOnTheSameSideButExtraExposureRevokesTheOutgoingWindow() {
        var c = controller(Role.RIFLEMAN, Purpose.STATION, Side.RIGHT);
        var single = List.of(EAST);
        assertTrue(c.committedWindow(WALL, single, CoverTactics.assess(WALL, HIDE, single)));
        assertEquals(Side.RIGHT, c.hiddenPeek(WALL, CENTER, single, false).side());
        var pair = List.of(EAST, new Point(12.5, 65.62, .5));
        var safe = CoverTactics.assess(WALL, HIDE, pair);
        assertEquals(Status.SAFE, safe.status());
        assertFalse(c.committedWindow(WALL, pair, safe));
        assertEquals(2, c.hiddenPeek(WALL, CENTER, pair, false).exposure());
        assertEquals(1, c.assignment.peek().orElseThrow().exposure());
    }

    @Test void noWindowWaitIsBoundedAndReopeningClearsTheClock() {
        var c = controller(Role.SHOTGUNNER, Purpose.ADVANCE, Side.LEFT);
        var limit = List.of(new Point(.5 + FireControl.range(Role.SHOTGUNNER), 65.62, .5));
        assertEquals(Status.SAFE, CoverTactics.assess(WALL, HIDE, limit).status());
        assertNull(c.hiddenPeek(WALL, CENTER, limit, false));
        assertFalse(c.windowExpired(10, false));
        assertFalse(c.windowExpired(39, false));
        assertFalse(c.windowExpired(40, true));
        assertFalse(c.windowExpired(41, false));
        assertTrue(c.windowExpired(71, false));
    }

    @Test void aNearLimitShotCanUseTheOtherSideInsteadOfRejectingTheEntireHide() {
        var c = controller(Role.SHOTGUNNER, Purpose.STATION, Side.LEFT);
        double r = FireControl.range(Role.SHOTGUNNER);
        var enemy = new Point(.5 + Math.sqrt(r * r - 4.1), 65.62, 2.5);
        var enemies = List.of(enemy);
        var first = CoverTactics.peeks(WALL, HIDE, enemies, Role.SHOTGUNNER).getFirst();
        assertFalse(CoverCoordinator.inRange(Role.SHOTGUNNER, CoverField.center(first.feet()), enemy));
        assertTrue(CoverCoordinator.usablePeek(WALL, c.assignment.member(), HIDE, enemies));
        var replacement = c.hiddenPeek(WALL, CENTER, enemies, false);
        assertEquals(Side.RIGHT, replacement.side());
        assertTrue(CoverCoordinator.inRange(Role.SHOTGUNNER, CoverField.center(replacement.feet()), enemy));
    }

    @Test void failedProneUsesStandingAndActualUnprotectedOrUnknownFeetCannotPeek() {
        var c = controller(Role.MACHINE_GUNNER, Purpose.STATION, Side.LEFT);
        assertEquals(Stance.PRONE, c.hiddenPeek(WALL, CENTER, List.of(EAST), false).stance());
        assertEquals(Stance.STANDING, c.hiddenPeek(WALL, CENTER, List.of(EAST), true).stance());
        var grazing = List.of(new Point(10.5, 65.62, 10.3));
        assertEquals(Status.SAFE, CoverTactics.assess(WALL, HIDE, grazing).status());
        assertNull(c.hiddenPeek(WALL, CENTER.add(0, 0, .02), grazing, false));
        assertNull(c.hiddenPeek(WALL, CENTER, List.of(), false));
        Field unknown = new Field() {
            @Override public boolean hard(int x, int y, int z) { return WALL.hard(x, y, z); }
            @Override public boolean walkable(Foot f) { return WALL.walkable(f); }
            @Override public boolean known(int x, int y, int z) { return x != 1; }
        };
        assertNull(c.hiddenPeek(unknown, CENTER, List.of(EAST), false));
    }

    @Test void aFreshFlankStillCompromisesImmediatelyButCannotVetoForFourSeconds() {
        var c = new CoverCoordinator();
        UUID rear = new UUID(0, 2);
        Point west = new Point(-10, 65.62, .5);
        c.remember(PRIMARY, EAST, 0);
        c.remember(rear, west, 1);
        for (long now : new long[] {1, 49}) {
            var threats = c.ordered(PRIMARY, now);
            assertEquals(Status.COMPROMISED, CoverTactics.assess(WALL, HIDE, threats).status());
            assertNull(controller(Role.RIFLEMAN, Purpose.STATION, Side.RIGHT).hiddenPeek(WALL, CENTER, threats, false));
        }
        assertEquals(List.of(EAST), c.ordered(PRIMARY, 50));
        c.remember(rear, west, 51);
        assertEquals(Status.COMPROMISED, CoverTactics.assess(WALL, HIDE, c.ordered(PRIMARY, 51)).status());
        assertTrue(c.ordered(PRIMARY, 81).isEmpty());
        assertEquals(List.of(west), c.threats);
    }

    @Test void compatibleAssaultOrdersDoNotRestartTheSameLeg() {
        for (Purpose use : Purpose.values()) {
            var c = controller(Role.ASSAULTER, use, Side.LEFT);
            assertFalse(c.orderConflict(OrderType.FLANK, false));
            assertFalse(c.orderConflict(OrderType.HOLD, true));
            assertTrue(c.orderConflict(OrderType.SCOUT, true));
            assertEquals(use == Purpose.RELAY, c.orderConflict(OrderType.HOLD, false));
            assertEquals(use == Purpose.RELAY, c.orderConflict(OrderType.SUPPRESS, true));
        }
        var relay = controller(Role.ASSAULTER, Purpose.RELAY, Side.LEFT);
        assertNull(relay.hiddenPeek(WALL, CENTER, List.of(EAST), false));
    }

    @Test void longApproachesAreSoftlyPenalizedNotDisabled() {
        assertEquals(6, CoverCoordinator.allocationCost(6));
        assertTrue(CoverCoordinator.allocationCost(12) - CoverCoordinator.allocationCost(6) > 10);
        assertTrue(Double.isFinite(CoverCoordinator.allocationCost(16)));
        assertEquals(16, CoverCoordinator.travel(new Member("r", Role.RIFLEMAN, HIDE, Purpose.STATION), HIDE, EAST, 16));
    }

    @Test void interruptedSortiesCanRetryButARealShotResetsTheirBudget() {
        var c = controller(Role.RIFLEMAN, Purpose.STATION, Side.RIGHT);
        assertFalse(c.retryExhausted(0, PeekCycle.Reason.CANCELLED, true));
        assertFalse(c.retryExhausted(0, PeekCycle.Reason.CANCELLED, true));
        assertFalse(c.retryExhausted(1, PeekCycle.Reason.FIRED, false));
        assertFalse(c.retryExhausted(0, PeekCycle.Reason.CANCELLED, true));
        assertFalse(c.retryExhausted(0, PeekCycle.Reason.INJURED, false));
        assertFalse(c.retryExhausted(0, PeekCycle.Reason.CANCELLED, true));
        assertTrue(c.retryExhausted(0, PeekCycle.Reason.CANCELLED, true));
        var stalled = controller(Role.SHOTGUNNER, Purpose.ADVANCE, Side.LEFT);
        assertFalse(stalled.retryExhausted(0, PeekCycle.Reason.TIMEOUT, false));
        assertTrue(stalled.retryExhausted(0, PeekCycle.Reason.STALLED, false));
    }
}
