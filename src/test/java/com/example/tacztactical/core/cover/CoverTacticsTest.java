package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.*;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleBiFunction;

import static com.example.tacztactical.core.cover.CoverTactics.*;
import static org.junit.jupiter.api.Assertions.*;

class CoverTacticsTest {
    private static final Foot HIDE = new Foot(0, 0, 0);
    private static final Point EAST = new Point(20.5, 1.62, 0.5);
    private static final Point WEST = new Point(-8.5, 1.62, 0.5);
    private static final Point SOUTH = new Point(0.5, 1.62, 12.5);
    private static final List<Point> FRONT = List.of(EAST);
    private static final Candidate A = new Candidate("a", HIDE);
    private static final Candidate B = new Candidate("b", new Foot(0, 0, 4));
    private static final Candidate C = new Candidate("c", new Foot(0, 0, -4));
    private static final Member ONE = new Member("1", Role.RIFLEMAN, HIDE, Purpose.STATION);
    private static final Member TWO = new Member("2", Role.RIFLEMAN, HIDE, Purpose.STATION);
    private static final ToDoubleBiFunction<Member, Candidate> FREE = (m, c) -> 0;

    private static final class Grid implements Field {
        final Set<Foot> solid = new HashSet<>(), holes = new HashSet<>(), unknown = new HashSet<>();
        Grid pillar(int x, int z) {
            solid.add(new Foot(x, 0, z));
            solid.add(new Foot(x, 1, z));
            return this;
        }
        public boolean hard(int x, int y, int z) { return solid.contains(new Foot(x, y, z)); }
        public boolean known(int x, int y, int z) { return !unknown.contains(new Foot(x, y, z)); }
        public boolean walkable(Foot feet) { return feet.y() == 0 && !holes.contains(feet); }
    }
    private final Grid grid = new Grid().pillar(1, 0);

    @Test void adjacentWallProtectsOnlyTheSideOppositeTheThreat() {
        var a = assess(grid, HIDE, FRONT);
        assertEquals(Status.SAFE, a.status());
        assertEquals(new Face(1, 0), a.face().orElseThrow());
        assertEquals(Sight.BLOCKED, ray(grid, EAST, HIDE.at(1.62)));
        assertEquals(Sight.BLOCKED, ray(grid, EAST, HIDE.at(1.10)));
        assertEquals(Status.INVALID, assess(grid, new Foot(2, 0, 0), FRONT).status());
        assertEquals(new Face(-1, 0), assess(grid, new Foot(2, 0, 0), List.of(WEST)).face().orElseThrow());
    }

    @Test void faceTracksEnemyBearingNotNearbyWallCount() {
        assertEquals(Reason.NO_FACE, assess(grid, HIDE, List.of(SOUTH)).reason());
        grid.pillar(0, 1);
        assertEquals(new Face(0, 1), assess(grid, HIDE, List.of(SOUTH, EAST)).face().orElseThrow());
        assertEquals(new Face(1, 0), assess(grid, HIDE, List.of(EAST, SOUTH)).face().orElseThrow());
    }

    @Test void noWallLowWallAndDistantWallAreNotLocalCover() {
        Grid low = new Grid();
        assertEquals(Status.INVALID, assess(low, HIDE, FRONT).status());
        low.solid.add(new Foot(1, 0, 0));
        assertEquals(Status.INVALID, assess(low, HIDE, FRONT).status());
        low.pillar(6, 0);
        assertEquals(Sight.BLOCKED, ray(low, HIDE.at(1.62), EAST));
        assertEquals(Reason.NO_FACE, assess(low, HIDE, FRONT).reason());
        assertTrue(peeks(low, HIDE, FRONT, Role.MACHINE_GUNNER).isEmpty());
    }

    @Test void elevationCanRevealTheHeadWhileTorsoIsStillBlocked() {
        Point high = new Point(4.5, 5.62, 0.5);
        assertEquals(Sight.CLEAR, ray(grid, HIDE.at(1.62), high));
        assertEquals(Sight.BLOCKED, ray(grid, HIDE.at(1.10), high));
        assertEquals(Status.COMPROMISED, assess(grid, HIDE, List.of(EAST, high)).status());
        assertEquals(Status.INVALID, assess(grid, HIDE, List.of(high)).status());
    }

    @Test void flankOrRearSightInvalidatesTheHideEvenIfEnemyOrderChanges() {
        for (Point threat : List.of(WEST, SOUTH)) {
            var a = assess(grid, HIDE, List.of(EAST, threat));
            assertEquals(Status.COMPROMISED, a.status());
            assertEquals(1, a.exposedThreat());
            var b = assess(grid, HIDE, List.of(threat, EAST));
            assertEquals(Status.COMPROMISED, b.status());
            assertEquals(0, b.exposedThreat());
            assertTrue(peeks(grid, HIDE, List.of(EAST, threat), Role.ASSAULTER).isEmpty());
        }
    }

    @Test void negativeCoordinatesAndCornerTouchesUseFloorAndSimultaneousCrossing() {
        Point from = new Point(-2.5, 1.1, -2.5), to = new Point(0.5, 1.1, 0.5);
        Grid diagonal = new Grid().pillar(-2, -3);
        assertEquals(Sight.CLEAR, ray(diagonal, from, to));
        assertEquals(Sight.CLEAR, ray(diagonal, to, from));
        diagonal.pillar(-2, -2);
        assertEquals(Sight.BLOCKED, ray(diagonal, from, to));
        assertEquals(Sight.BLOCKED, ray(diagonal, to, from));
        assertEquals(Sight.CLEAR, ray(diagonal, from, from));
    }

    @Test void unknownGeometryCannotProvideEitherProtectionOrFirePermission() {
        grid.unknown.add(new Foot(1, 1, 0));
        assertEquals(Reason.UNKNOWN, assess(grid, HIDE, FRONT).reason());
        grid.unknown.clear();
        grid.unknown.add(new Foot(20, 1, 0));
        assertTrue(peeks(grid, HIDE, FRONT, Role.RIFLEMAN).isEmpty());
        assertEquals(Sight.UNKNOWN, ray(grid, HIDE.at(1.62), new Point(513, 1.62, 0)));
        assertEquals(Sight.UNKNOWN, ray(grid, HIDE.at(1.62), new Point(1.5, 1.62, 0.5)));
        assertThrows(IllegalArgumentException.class, () -> new Point(Double.NaN, 0, 0));
    }

    @Test void leftAndRightAreReachableAndVisibleUnlikeTheHide() {
        var positions = peeks(grid, HIDE, FRONT, Role.RIFLEMAN);
        assertEquals(new Foot(0, 0, -1), positions.getFirst().feet());
        assertEquals(Side.LEFT, positions.getFirst().side());
        assertEquals(new Foot(0, 0, 1), positions.get(1).feet());
        assertEquals(Side.RIGHT, positions.get(1).side());
        for (Peek p : positions) {
            assertEquals(Sight.CLEAR, ray(grid, p.feet().at(p.stance().eyeHeight), EAST));
            assertEquals(1, p.exposure());
            assertTrue(HIDE.distance(p.feet()) <= 2);
        }
    }

    @Test void longerWallNeedsTwoStepsAndDoesNotAllowSkippingAGap() {
        grid.pillar(1, -1).pillar(1, 1);
        grid.holes.add(new Foot(0, 0, -1));
        var positions = peeks(grid, HIDE, FRONT, Role.RIFLEMAN);
        assertEquals(1, positions.size());
        assertEquals(new Foot(0, 0, 2), positions.getFirst().feet());
        grid.pillar(0, 1);
        assertEquals(Status.SAFE, assess(grid, HIDE, FRONT).status());
        assertEquals(Rejection.NO_PEEK, plan(grid, List.of(ONE), List.of(A), FRONT, FREE).unassigned().get("1"));
    }

    @Test void precisionIsDefaultExceptForSuppressionAndOptInSpread() {
        for (Role role : Role.values()) {
            Peek p = peeks(grid, HIDE, FRONT, role).getFirst();
            assertEquals(role == Role.MACHINE_GUNNER ? Stance.PRONE : Stance.STANDING, p.stance());
            assertEquals(role == Role.MACHINE_GUNNER ? Tradeoff.LOW_PROFILE_ACCEPT_SPREAD : Tradeoff.PRECISION, p.tradeoff());
        }
        assertEquals(Stance.PRONE, peeks(grid, HIDE, FRONT, Role.ASSAULTER, true).getFirst().stance());
        assertEquals(Stance.STANDING, peeks(grid, HIDE, FRONT, Role.MACHINE_GUNNER, false).getFirst().stance());
    }

    @Test void lowObstructionsForceStandingEvenForSuppression() {
        for (int z : new int[]{-2, -1, 1, 2}) grid.solid.add(new Foot(1, 0, z));
        var positions = peeks(grid, HIDE, FRONT, Role.MACHINE_GUNNER);
        assertFalse(positions.isEmpty());
        assertTrue(positions.stream().allMatch(p -> p.stance() == Stance.STANDING));
        assertEquals(Sight.BLOCKED, ray(grid, positions.getFirst().feet().at(0.45), EAST));
    }

    @Test void roleMatrixAndAllocatorBothEnforceRelayOnlyException() {
        for (Role role : Role.values()) for (Purpose purpose : Purpose.values()) {
            boolean relay = role == Role.ASSAULTER && purpose == Purpose.RELAY;
            assertEquals(relay, allows(role, Status.COMPROMISED, purpose));
            assertFalse(allows(role, Status.INVALID, purpose));
            assertEquals(purpose != Purpose.RELAY || relay, allows(role, Status.SAFE, purpose));
            Member m = new Member("test", role, HIDE, purpose);
            var result = assign(grid, List.of(m), List.of(A), List.of(EAST, WEST), FREE);
            assertEquals(relay, result.containsKey(m.id()), role + " " + purpose);
            if (relay) {
                Assignment a = result.get(m.id());
                assertEquals(Event.RELAY, a.event());
                assertEquals(Status.COMPROMISED, a.status());
                assertTrue(a.peek().isEmpty());
            }
        }
    }

    @Test void onePhysicalCoverIdHasOneSlotEvenWithMultipleHideCandidates() {
        grid.pillar(1, 4);
        var single = plan(grid, List.of(ONE, TWO), List.of(A, new Candidate("a", B.hide())), FRONT, FREE);
        assertEquals(1, single.assigned().size());
        assertEquals(Rejection.CAPACITY, single.unassigned().get("2"));
        var split = plan(grid, List.of(ONE, TWO), List.of(A, B), FRONT, FREE);
        assertTrue(split.unassigned().isEmpty());
        assertNotEquals(split.assigned().get("1").cover().id(), split.assigned().get("2").cover().id());
        assertEquals(split, plan(grid, List.of(TWO, ONE), List.of(B, A), FRONT, FREE));
    }

    @Test void matchingReroutesIncumbentsToFillReachableSlots() {
        grid.pillar(1, 4).pillar(1, -4);
        Member three = new Member("3", Role.CAPTAIN, HIDE, Purpose.ADVANCE);
        // Greedy gets stuck at 1->a and 2->b. Only member 2 can use c.
        ToDoubleBiFunction<Member, Candidate> costs = (m, c) -> {
            if (m.equals(TWO)) return c.equals(A) ? -1 : c.equals(B) ? 0 : 20;
            return c.equals(C) ? Double.NaN : c.equals(A) ? 0 : 20;
        };
        var result = assign(grid, List.of(ONE, TWO, three), List.of(A, B, C), FRONT, costs);
        assertEquals(3, result.size());
        assertEquals(C, result.get("2").cover());
        assertTrue(result.values().stream().allMatch(a -> a.peek().isPresent() && a.event() == Event.COVER_SELECT));
    }

    @Test void unusablePathCostsAreHardVetoesAndNotJustPenalties() {
        for (double bad : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            Plan plan = plan(grid, List.of(ONE), List.of(A), FRONT, (m, c) -> bad);
            assertTrue(plan.assigned().isEmpty());
            assertEquals(Rejection.UNREACHABLE, plan.unassigned().get("1"));
        }
    }

    @Test void emptySnapshotsAndBadIdsCannotLeakReservations() {
        assertEquals(Reason.NO_THREATS, assess(grid, HIDE, List.of()).reason());
        assertEquals(Rejection.NO_THREATS, plan(grid, List.of(ONE), List.of(A), List.of(), FREE).unassigned().get("1"));
        assertEquals(Rejection.NO_COVER, plan(grid, List.of(ONE), List.of(), FRONT, FREE).unassigned().get("1"));
        assertTrue(assign(grid, List.of(), List.of(A), FRONT, FREE).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> assign(grid, List.of(ONE, ONE), List.of(A), FRONT, FREE));
        assertThrows(IllegalArgumentException.class, () -> assign(grid, List.of(ONE), List.of(A, new Candidate("b", HIDE)), FRONT, FREE));
        grid.holes.add(HIDE);
        assertEquals(Reason.UNWALKABLE, assess(grid, HIDE, FRONT).reason());
    }
}
