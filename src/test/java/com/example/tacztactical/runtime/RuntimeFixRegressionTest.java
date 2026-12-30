package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import com.example.tacztactical.integration.tacz.TaczGunAdapter.Shot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Runtime decisions on deterministic inputs. No mock world, network, navigation or weapon backend. */
class RuntimeFixRegressionTest {
    private static final UUID FRONT = new UUID(1, 1), REAR = new UUID(1, 2);
    private static final Foot HIDE = new Foot(0, 64, 0);
    private static final Vec3 CENTER = CoverField.center(HIDE);
    private static final Point EAST = new Point(10.5, 65.62, .5), WEST = new Point(-9.5, 65.62, .5);
    private static final List<Point> GRAZING = List.of(new Point(10.5, 65.62, 10.3));

    private static class Wall implements Field {
        @Override public boolean hard(int x, int y, int z) { return x == 1 && z == 0 && (y == 64 || y == 65); }
        @Override public boolean walkable(Foot f) { return f.y() == 64 && !hard(f.x(), f.y(), f.z()); }
    }

    private static Encounter arena() {
        var e = new Encounter(new UUID(2, 1), CENTER, 1, new UUID(3, 1), TacticalDoctrine.defaultDoctrine(), true);
        e.rival = new UUID(2, 2);
        return e;
    }

    private static PeekController controller() {
        var member = new Member("r", Role.RIFLEMAN, HIDE, Purpose.STATION);
        var peek = CoverTactics.peeks(new Wall(), HIDE, List.of(EAST), member.role()).getFirst();
        var assignment = new Assignment(member, new Candidate("wall", HIDE), Status.SAFE,
                Optional.of(peek), Event.COVER_SELECT);
        return new PeekController(assignment, FRONT, EAST, 0, OrderType.HOLD);
    }

    private static Kind[] dry(int size) {
        var kinds = new Kind[size];
        Arrays.fill(kinds, Kind.GROUND);
        return kinds;
    }

    @Test void aDeploymentIsNotFirstContactButDoesNotDisableLaterRosterRefresh() {
        var e = arena();
        assertFalse(CombatTarget.canRefreshRoster(e));
        CombatTarget.refresh(null, e, 1); // Must not consult the world or enumerate the opposing roster.
        assertNull(e.target);
        assertEquals(CombatState.PATROL, e.state);
        e.engage(FRONT, 2);
        assertTrue(CombatTarget.canRefreshRoster(e));
        e.patrol();
        assertFalse(CombatTarget.canRefreshRoster(e));
        var natural = new Encounter(new UUID(2, 3), CENTER, 1);
        natural.rival = e.rival;
        assertFalse(CombatTarget.canRefreshRoster(natural));
        natural.targetKind = Encounter.TargetKind.SQUAD;
        assertTrue(CombatTarget.canRefreshRoster(natural));
        assertFalse(GunnerBrain.needsSearch(natural, natural.add(FRONT, Role.RIFLEMAN), false));
    }

    @Test void aRosterReplacementRestartsSearchWithoutInheritingSightOrOverridingARetreat() {
        var e = arena();
        var m = e.add(new UUID(4, 1), Role.RIFLEMAN);
        assertTrue(GunnerBrain.needsSearch(e, m, false));
        e.engage(FRONT, 10);
        m.sight = e.lastSeen = CENTER;
        m.sightAt = e.seenAt = m.aimSince = 10;
        m.nextMove = m.searchSince = 100;
        m.searchLeg = 3;
        m.burst = 2;
        assertFalse(GunnerBrain.needsSearch(e, m, false));
        e.engage(REAR, 11);
        assertEquals(REAR, e.target);
        assertNull(e.lastSeen);
        assertNull(m.sight);
        assertEquals(-1, m.aimSince);
        assertEquals(0, m.burst);
        assertEquals(0, m.searchLeg);
        assertEquals(-1, m.searchSince);
        assertEquals(0, m.nextMove);
        assertTrue(GunnerBrain.needsSearch(e, m, false));
        assertFalse(GunnerBrain.needsSearch(e, m, true));
        m.peek = controller();
        assertFalse(GunnerBrain.needsSearch(e, m, false));
        m.peek = null;
        e.clue = CENTER;
        assertFalse(GunnerBrain.needsSearch(e, m, false));
    }

    @Test void fiveSlotsSweepBothHalvesAndRotateAllThreeLanes() {
        var rival = CENTER.add(100, 0, 0);
        double[] forward = {35, 64, 90, 54};
        for (int slot = 0; slot < 5; slot++) {
            var lanes = new HashSet<Double>();
            for (int leg = 0; leg < 12; leg++) {
                var waypoint = GunnerBrain.waypoint(CENTER, rival, slot, leg);
                assertEquals(forward[leg % 4], waypoint.x - CENTER.x, 1e-8);
                assertEquals(64, waypoint.y);
                if (leg % 4 == 0) lanes.add(waypoint.z - CENTER.z);
                assertTrue(Math.abs(waypoint.z - CENTER.z) <= (leg % 4 == 3 ? 6 : 3));
            }
            assertEquals(Set.of(-3.0, 0.0, 3.0), lanes);
        }
    }

    @Test void coincidentAnchorsAndSignedSlotsNeverProduceAnInvalidLane() {
        var rival = CENTER.add(0, 0, -40);
        for (int slot : new int[]{Integer.MIN_VALUE, -2, 0, 1, 4, Integer.MAX_VALUE}) {
            assertEquals(CENTER, GunnerBrain.waypoint(CENTER, CENTER, slot, 0));
            assertTrue(Math.abs(GunnerBrain.waypoint(CENTER, rival, slot, 0).x - CENTER.x) <= 3);
        }
    }

    @Test void searchProjectsAcrossNeitherWaterNorDisconnectedGround() {
        var kinds = dry(9);
        kinds[4] = Kind.WATER;
        var map = new TerrainMap(9, 1, -8, -1, kinds, new int[9], new int[9]);
        var feet = new BlockPos(-8, 0, -1);
        assertEquals(new Vec3(-4.5, 0, -.5), GunnerBrain.searchGoal(map, feet, new Vec3(-2.5, 0, -.5)));
        assertNull(GunnerBrain.searchGoal(map, feet, new Vec3(.5, 0, -.5)));
        assertNull(GunnerBrain.searchGoal(map, new BlockPos(-4, 0, -1), Vec3.ZERO));
    }

    @Test void searchRejectsOffMapStartsDistantWaypointsAndOverHeightCells() {
        var map = new TerrainMap(10, 1, 0, 0, dry(10), new int[]{0,1,2,3,4,5,6,7,8,9}, new int[10]);
        assertNull(GunnerBrain.searchGoal(map, new BlockPos(-1, 0, 0), Vec3.ZERO));
        assertNull(GunnerBrain.searchGoal(map, BlockPos.ZERO, new Vec3(100, 0, 100)));
        assertNull(GunnerBrain.searchGoal(map, BlockPos.ZERO, new Vec3(8.5, 8, .5)));
        assertEquals(new Vec3(4.5, 4, .5), GunnerBrain.searchGoal(map, BlockPos.ZERO, new Vec3(7.5, 7, .5)));
    }

    @Test void legsAdvanceOnArrivalMissingProjectionOrExactly160TicksAndStaggerTheirRestart() {
        var m = new Encounter.Member(FRONT, Role.CAPTAIN, 4);
        m.searchSince = 10;
        var far = CENTER.add(1.501, 0, 0);
        assertFalse(GunnerBrain.advanceSearchLeg(m, CENTER, far, 169));
        assertEquals(10, m.searchSince);
        assertTrue(GunnerBrain.advanceSearchLeg(m, CENTER, far, 170));
        assertEquals(184, m.nextMove);
        assertEquals(m.nextMove, m.searchSince);
        assertTrue(GunnerBrain.advanceSearchLeg(m, CENTER, null, 184));
        assertEquals(198, m.searchSince);
        assertTrue(GunnerBrain.advanceSearchLeg(m, CENTER, CENTER.add(1.5, 0, 0), 198));
        assertEquals(3, m.searchLeg);
        assertEquals(212, m.nextMove);
    }

    @Test void twoCentimetresInsideTheArrivalRadiusCanExposeTheActor() {
        var wall = new Wall();
        var offset = CENTER.add(0, 0, .02);
        assertTrue(PeekController.arrived(offset, HIDE));
        assertTrue(PeekController.protectedAt(wall, CENTER, Stance.STANDING, GRAZING));
        assertFalse(PeekController.protectedAt(wall, offset, Stance.STANDING, GRAZING));
        var peek = CoverTactics.peeks(wall, HIDE, GRAZING, Role.RIFLEMAN).getFirst();
        assertFalse(PeekController.atFiringPoint(wall, offset, peek, Role.RIFLEMAN, GRAZING));
        assertTrue(PeekController.atFiringPoint(wall, CoverField.center(peek.feet()), peek, Role.RIFLEMAN, GRAZING));
    }

    @Test void driftingWhileHiddenDispatchesMoveBackThenReplansInsteadOfFiring() {
        boolean protectedNow = PeekController.protectedAt(new Wall(), CENTER.add(0, 0, .02), Stance.STANDING, GRAZING);
        var drift = new PeekCycle.Input(protectedNow, false, true, true, true, false, false, Status.SAFE);
        var back = PeekCycle.tick(PeekCycle.hidden(0), 20, drift);
        assertEquals(PeekCycle.Action.MOVE_BACK, back.action());
        assertEquals(PeekCycle.Phase.WITHDRAW, back.state().phase());
        assertEquals(PeekCycle.Action.MOVE_BACK, PeekCycle.tick(back.state(), 49, drift).action());
        assertEquals(PeekCycle.Reason.RETURN_TIMEOUT, PeekCycle.tick(back.state(), 50, drift).reason());
        assertEquals(PeekCycle.Action.REPLAN, PeekCycle.tick(back.state(), 50, drift).action());
    }

    @Test void centeringCountsFortyContinuousTicksNotTimeSpentAwayOrProtected() {
        var c = controller();
        assertFalse(c.centeringExpired(0, true, false));
        assertFalse(c.centeringExpired(1, false, false));
        assertFalse(c.centeringExpired(42, true, false));
        assertFalse(c.centeringExpired(43, true, true));
        assertFalse(c.centeringExpired(47, true, false));
        assertFalse(c.centeringExpired(86, true, false));
        assertTrue(c.centeringExpired(87, true, false));
    }

    @Test void aRearThreatUnknownVoxelOrEmptySnapshotCannotCertifySafety() {
        var unknown = new Wall() {
            @Override public boolean known(int x, int y, int z) { return x != 1; }
        };
        var wall = new Wall();
        var peek = CoverTactics.peeks(wall, HIDE, List.of(EAST), Role.RIFLEMAN).getFirst();
        for (var enemies : List.of(List.<Point>of(), List.of(EAST, WEST))) {
            assertFalse(PeekController.protectedAt(wall, CENTER, Stance.STANDING, enemies));
            assertFalse(PeekController.atFiringPoint(wall, CoverField.center(peek.feet()), peek, Role.RIFLEMAN, enemies));
        }
        assertFalse(PeekController.protectedAt(unknown, CENTER, Stance.STANDING, List.of(EAST)));
        assertFalse(PeekController.atFiringPoint(unknown, CoverField.center(peek.feet()), peek, Role.RIFLEMAN, List.of(EAST)));
        var upperOnly = new Wall() {
            @Override public boolean hard(int x, int y, int z) { return y == 65 && super.hard(x, y, z); }
        };
        assertTrue(PeekController.protectedAt(upperOnly, CENTER, Stance.STANDING, List.of(EAST)));
        assertFalse(PeekController.protectedAt(upperOnly, CENTER, Stance.PRONE, List.of(EAST)));
    }

    @Test void aShotgunInRangeAtHideMayNotHaveAnyUsableFiringPoint() {
        var wall = new Wall();
        var member = new Member("s", Role.SHOTGUNNER, HIDE, Purpose.STATION);
        var limit = new Point(12.5, 65.62, .5);
        var peek = CoverTactics.peeks(wall, HIDE, List.of(limit), member.role()).getFirst();
        assertTrue(CoverCoordinator.inRange(member.role(), CENTER, limit));
        assertFalse(CoverCoordinator.inRange(member.role(), CENTER.add(0, .1, 0), limit));
        assertFalse(CoverCoordinator.usablePeek(wall, member, HIDE, List.of(limit)));
        assertFalse(PeekController.atFiringPoint(wall, CoverField.center(peek.feet()), peek, member.role(), List.of(limit)));
        assertTrue(CoverCoordinator.usablePeek(wall, member, HIDE, List.of(new Point(12, 65.62, .5))));
        assertTrue(CoverCoordinator.usablePeek(wall, member, HIDE, List.of(EAST)));
    }

    @Test void movementAndWeaponReadinessUseIndependentGates() {
        assertFalse(PeekController.settled(false, Vec3.ZERO));
        assertFalse(PeekController.settled(true, new Vec3(.01, 0, 0)));
        assertTrue(PeekController.settled(true, new Vec3(.009, -.078, 0)));
        var c = controller();
        assertFalse(c.stalled(0, false, false));
        assertFalse(c.stalled(119, false, false));
        assertTrue(c.stalled(120, false, false));
        assertFalse(c.stalled(121, true, false));
        assertFalse(c.stalled(400, false, false));
    }

    @Test void longServiceDoesNotStallAndCooldownCannotSpendAMachineGunShot() {
        var c = controller();
        assertFalse(c.stalled(1, false, false));
        assertFalse(c.stalled(120, false, true));
        assertFalse(c.stalled(300, false, true));
        assertFalse(c.stalled(301, false, false));
        assertFalse(c.stalled(420, false, false));
        assertTrue(c.stalled(421, false, false));
        var budget = PeekCycle.Budget.forRole(Role.MACHINE_GUNNER, true);
        int limit = FireControl.burstLimit(Role.MACHINE_GUNNER, true, budget.maxShots());
        assertEquals(10, limit);
        assertEquals(FireControl.Outcome.WAIT, FireControl.outcome(Shot.COOL_DOWN, limit, limit));
        assertEquals(FireControl.Outcome.LAST_SHOT, FireControl.outcome(Shot.SUCCESS, limit, limit));
    }

    @Test void expiredPrimaryVetoesFireButCannotHideARearThreatBehindAnotherReport() {
        var c = new CoverCoordinator();
        c.remember(FRONT, EAST, 0);
        c.remember(REAR, WEST, 80);
        c.refreshReports(FRONT, null, -1, 80);
        assertTrue(c.knows(FRONT, 80));
        assertFalse(c.knows(FRONT, 81));
        c.refreshReports(FRONT, null, -1, 81);
        assertFalse(c.knows(FRONT, 81));
        assertEquals(List.of(WEST), c.threats);
        assertTrue(c.ordered(FRONT, 81).isEmpty());
        assertEquals(List.of(WEST), c.threats);
        assertFalse(PeekController.protectedAt(new Wall(), CENTER, Stance.STANDING, c.threats));
        // A separate, fresh front witness establishes the physical face; the rear still compromises it.
        c.remember(new UUID(1, 3), EAST, 81);
        c.refreshReports(FRONT, null, -1, 81);
        assertFalse(c.knows(FRONT, 81));
        assertEquals(List.of(EAST, WEST), c.threats);
        assertEquals(Status.COMPROMISED, CoverTactics.assess(new Wall(), HIDE, c.threats).status());
    }

    @Test void sameTickRefreshPreservesExactEyesAndRejectsOldOrFutureFallback() {
        var c = new CoverCoordinator();
        c.remember(FRONT, EAST, 50);
        c.remember(FRONT, WEST, 49);
        c.remember(REAR, WEST, 52);
        for (long seenAt : new long[]{49, 50, 52, -1}) {
            c.refreshReports(FRONT, CENTER, seenAt, 51);
            assertTrue(c.knows(FRONT, 51));
            assertEquals(List.of(EAST), c.threats);
        }
        c.refreshReports(FRONT, CENTER, 51, 51);
        assertEquals(List.of(HIDE.at(Stance.STANDING.eyeHeight)), c.threats);
        c.refreshReports(FRONT, CENTER, 51, 132);
        assertTrue(c.threats.isEmpty());
        assertFalse(c.knows(FRONT, 132));
    }

    @Test void selectionCapAndDeduplicationDoNotDropDefensiveThreats() {
        var c = new CoverCoordinator();
        c.remember(FRONT, EAST, 0);
        c.remember(REAR, WEST, 1);
        for (int i = 0; i < 9; i++) c.remember(new UUID(2, i), new Point(15 + i, 65.62, .5), i + 2);
        c.remember(new UUID(3, 0), EAST, 11);
        var select = c.ordered(FRONT, 12);
        assertEquals(8, select.size());
        assertEquals(EAST, select.getFirst());
        assertFalse(select.contains(WEST));
        assertEquals(11, c.threats.size());
        assertEquals(WEST, c.threats.getLast());
        assertEquals(Status.COMPROMISED, CoverTactics.assess(new Wall(), HIDE, c.threats).status());
    }

    @Test void diagonalDryCostsRetainFractionalTravelWithinTheSixteenBlockBudget() {
        var map = new TerrainMap(18, 10, -12, -16, dry(180), new int[180], new int[180]);
        var from = new Foot(-12, 0, -16);
        int goal = map.index(9, 9);
        assertEquals(-1, CoverField.distances(map, from)[goal]);
        var costs = CoverField.dryCosts(map, from, true);
        assertEquals(9 * Math.sqrt(2), costs[goal], 1e-8);
        assertEquals(16, costs[map.index(16, 0)]);
        assertEquals(-1, costs[map.index(17, 0)]);
        assertEquals(-1, costs[map.index(16, 1)]);
        var member = new Member("r", Role.RIFLEMAN, from, Purpose.STATION);
        var hide = new Foot(-3, 0, -7);
        assertEquals(costs[goal], CoverCoordinator.travel(member, hide, EAST, costs[goal]));
        assertEquals(-1, CoverCoordinator.travel(member, hide, EAST, 16.01));
    }

    @Test void neitherDryShoulderCanBeSkippedEvenWhenTheDestinationIsDry() {
        for (var kind : Kind.values()) {
            if (kind == Kind.GROUND) continue;
            for (int shoulder : new int[]{1, 2}) {
                var kinds = dry(4);
                kinds[shoulder] = kind;
                assertEquals(2, cornerCost(kinds, new int[4]), kind.name());
                kinds[3 - shoulder] = kind;
                assertEquals(-1, cornerCost(kinds, new int[4]), kind.name());
            }
        }
    }

    @Test void diagonalRequiresBothHeightsAtBothEndsAndAValidStart() {
        assertEquals(Math.sqrt(2), cornerCost(dry(4), new int[]{0, 0, 1, 1}), 1e-8);
        assertEquals(2, cornerCost(dry(4), new int[]{0, -1, 0, 1}));
        assertEquals(2, cornerCost(dry(4), new int[]{0, 1, 2, 1}));
        assertEquals(-1, cornerCost(dry(4), new int[]{0, 0, 0, 2}));
        var map = new TerrainMap(2, 2, 0, 0, dry(4), new int[4], new int[4]);
        for (var from : List.of(new Foot(-1, 0, 0), new Foot(0, 2, 0))) {
            assertTrue(Arrays.stream(CoverField.dryCosts(map, from, true)).allMatch(d -> d == -1));
        }
    }

    private static double cornerCost(Kind[] kinds, int[] heights) {
        var map = new TerrainMap(2, 2, 0, 0, kinds, heights, new int[4]);
        return CoverField.dryCosts(map, new Foot(0, 0, 0), true)[3];
    }
}
