package com.example.tacztactical.runtime;

import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.team.OpenReloadPolicy;
import com.example.tacztactical.core.team.OpenReloadPolicy.*;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.*;
import com.example.tacztactical.core.terrain.TerrainMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.runtime.TeamPhaseDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class OpenReloadRuntimeTest {
    private static final UUID OWNER = new UUID(0, 1), MG = new UUID(0, 2), RIFLE = new UUID(0, 3),
            FOCUS = new UUID(0, 4), COMMAND = new UUID(0, 5);
    private static final Foot START = new Foot(0, 64, 0);
    private static final List<Point> THREATS = List.of(new Point(40.5, 65.6, .5));

    private static TeamPhasePlan.Assignment fixed(Duty duty) {
        return new TeamPhasePlan.Assignment(duty, Profile.STATIONARY, Optional.empty(), FOCUS.toString(),
                duty == SUPPRESS ? 6 : duty == AIMED_FIRE ? 1 : 0);
    }

    private static TeamPhasePlan hold(Duty owner, int floor) {
        return new TeamPhasePlan(Phase.HOLD_FIRE, 100, 48, floor, Map.of(OWNER.toString(), fixed(owner),
                MG.toString(), fixed(AIMED_FIRE), RIFLE.toString(), fixed(AIMED_FIRE)));
    }

    @Test void preparingFormalSuppressionDoesNotCreateAShotOrChangeTheFloorOrDeadline() {
        var original = hold(AIMED_FIRE, 2);
        var prepared = withSuppressor(original, OWNER, MG);
        assertEquals(AIMED_FIRE, original.assignments().get(MG.toString()).duty());
        assertEquals(fixed(SUPPRESS), prepared.assignments().get(MG.toString()));
        assertEquals(original.assignments().get(OWNER.toString()), prepared.assignments().get(OWNER.toString()));
        assertEquals(original.issuedAt(), prepared.issuedAt());
        assertEquals(original.leaseTicks(), prepared.leaseTicks());
        assertEquals(2, prepared.minimumFire());
        assertSame(prepared, withSuppressor(prepared, OWNER, RIFLE));
        assertEquals(OpenReloadPolicy.Decision.NO_COVERAGE, new OpenReloadPolicy().request(frame(prepared, 101, false, Map.of())));
    }

    @Test void cannotReplaceAHardCoverReloadOrBorrowTheRequesterAsSupport() {
        for (var original : List.of(hold(RELOAD, 1), hold(AIMED_FIRE, 3)))
            assertSame(original, withSuppressor(original, OWNER, MG));
        var original = hold(OVERWATCH, 1);
        assertSame(original, withSuppressor(original, MG, MG));
        assertSame(original, withSuppressor(original, FOCUS, MG));
        assertSame(original, withSuppressor(original, MG, OWNER));
        var moving = new TeamPhasePlan(Phase.LIMITED_ADVANCE, 100, 20, 1, original.assignments());
        assertSame(moving, withSuppressor(moving, OWNER, MG));
    }

    @Test void readinessIncludesPacingNativeCeilingAndIndependentLocks() {
        assertEquals(0, openReady(true, true, 0, 99, 100));
        assertEquals(4, openReady(true, true, 0, 104, 100));
        assertEquals(2, openReady(true, false, 51, 101, 100));
        assertEquals(1, openReady(true, false, 50, 101, 100));
        assertEquals(3, openReady(true, false, 49, 103, 100));
        assertTrue(openReady(true, false, Long.MAX_VALUE, 0, 100) > 8);
        assertEquals(-1, openReady(false, false, 50, 100, 100));
        assertEquals(-1, openReady(true, false, 0, 100, 100));
        assertEquals(-1, openReady(true, true, 50, 100, 100));
        assertEquals(-1, openReady(true, false, -1, 100, 100));
    }

    private static Condition gun(int loaded, boolean reloading) {
        return new Condition(true, 1, false, 0, new Gun("test", WeaponCategory.MID, loaded, 30, false, reloading, true));
    }

    private static Frame frame(TeamPhasePlan hold, long now, boolean reloading, Map<UUID, Support> other) {
        return new Frame(now, new Gate(COMMAND, FOCUS, true, true, true, false, hold), OWNER,
                gun(0, reloading), true, !reloading,
                new Route(HardCover.UNAVAILABLE, new XZ(0, 0), new XZ(40, 0), true), other);
    }

    @Test void acknowledgedLeaseIsNotRenewedByLastShotPauseOrSameTickReceipt() {
        var plan = withSuppressor(hold(AIMED_FIRE, 1), OWNER, MG);
        var policy = new OpenReloadPolicy();
        var active = Map.of(MG, new Support(gun(29, false), true, true, openReady(true, false, 50, 104, 101), 100L));
        assertEquals(OpenReloadPolicy.Decision.GRANTED, policy.request(frame(plan, 101, false, active)));
        assertTrue(policy.blocksFire(OWNER));
        assertFalse(policy.blocksFire(MG));
        assertEquals(OpenReloadPolicy.Decision.MOVE, policy.tick(1, frame(plan, 101, true, active)));
        var pause = new Support(gun(28, false), false, true, openReady(true, true, 0, 109, 102), 101L);
        assertEquals(OpenReloadPolicy.Decision.NO_COVERAGE, policy.tick(1, frame(plan, 102, true, Map.of(MG, pause))));
        assertFalse(policy.blocksFire(OWNER));
        var current = Map.of(MG, new Support(gun(29, false), true, true, 0, 102L));
        assertEquals(OpenReloadPolicy.Decision.NO_COVERAGE, new OpenReloadPolicy().request(frame(plan, 102, false, current)));
    }

    @Test void onlyWindowShotsOfTheRightIntentAndNamedCoverersCount() {
        var tally = new OpenShots();
        var lease = new Lease(1, COMMAND, FOCUS, OWNER, 104, 144, 30, 36, new XZ(6, 0), true, 0, Set.of(MG, RIFLE));
        var mg = fixed(SUPPRESS);
        var shot = FireControl.Outcome.SHOT;
        for (long tick : new long[]{103, 144}) assertFalse(tally.record(lease, MG, tick, mg, shot, "SUPPRESSIVE_BURST"));
        assertFalse(tally.record(lease, OWNER, 104, mg, shot, "SUPPRESSIVE_BURST"));
        assertFalse(tally.record(lease, COMMAND, 104, mg, shot, "SUPPRESSIVE_BURST"));
        assertFalse(tally.record(lease, MG, 104, mg, FireControl.Outcome.WARNING, "SUPPRESSIVE_BURST"));
        assertFalse(tally.record(lease, MG, 104, mg, shot, "SUPPRESSIVE_CONTINUE"));
        assertFalse(tally.record(lease, RIFLE, 104, fixed(AIMED_FIRE), shot, "SUPPRESSIVE_BURST"));
        assertTrue(tally.record(lease, MG, 104, mg, shot, "SUPPRESSIVE_BURST"));
        assertTrue(tally.record(lease, RIFLE, 104, fixed(AIMED_FIRE), shot, "AIMED_FIRE"));
        assertTrue(tally.record(lease, MG, 143, mg, FireControl.Outcome.LAST_SHOT, "SUPPRESSIVE_BURST"));
        assertEquals(2, tally.firedTicks);
        assertEquals(2, tally.suppression);
        assertEquals(1, tally.direct);
        tally.reset();
        assertEquals(0, tally.firedTicks + tally.suppression + tally.direct);
    }

    private static TerrainMap flat() {
        var kinds = new TerrainMap.Kind[41 * 41];
        Arrays.fill(kinds, TerrainMap.Kind.GROUND);
        int[] y = new int[kinds.length];
        Arrays.fill(y, 64);
        return new TerrainMap(41, 41, -20, -20, kinds, y, new int[kinds.length]);
    }

    private record TestField(int wallX, int unknownX) implements Field {
        public boolean walkable(Foot f) { return f.y() == 64 && f.x() != wallX; }
        public boolean hard(int x, int y, int z) { return x == wallX && y == 65; }
        public boolean known(int x, int y, int z) { return x != unknownX; }
    }

    @Test void completeFlatScanDistinguishesHereReachableAndUncertainPath() {
        var map = flat();
        assertEquals(HardCover.HERE, localCover(new TestField(1, 90), map, START, THREATS, f -> fail()));
        assertEquals(HardCover.REACHABLE, localCover(new TestField(10, 90), map, START, THREATS, f -> f.x() == 9));
        assertEquals(HardCover.UNCHECKED, localCover(new TestField(10, 90), map, START, THREATS, f -> false));
        assertEquals(HardCover.UNAVAILABLE, localCover(new TestField(90, 90), map, START, THREATS, f -> fail()));
    }

    @Test void missingInputsOrUnloadedShoulderNeverProveAnOpenPlain() {
        var field = new TestField(90, -13);
        assertEquals(HardCover.UNCHECKED, localCover(field, flat(), START, THREATS, f -> fail()));
        assertEquals(HardCover.UNCHECKED, localCover(field, flat(), START, List.of(), f -> fail()));
        assertEquals(HardCover.UNCHECKED, localCover(new TestField(90, 90), flat(), START,
                List.of(new Point(30, 80, 0)), f -> fail()));
    }

    @Test void corridorRejectsDiagonalShouldersHolesAndUnsafeBoundsNotOnlyTheEndpoint() {
        var from = new XZ(.5, .5);
        var to = new XZ(-3.5, -3.5);
        assertTrue(clearRetreat(from, to, THREATS, .3, (x, z) -> true));
        assertFalse(clearRetreat(from, to, THREATS, .3, (x, z) -> x != -2 || z != -1));
        assertFalse(clearRetreat(from, to, THREATS, .3, (x, z) -> x != -2 || z != -2));
        assertFalse(clearRetreat(from, to, THREATS, .3, (x, z) -> x >= -3));
        assertFalse(clearRetreat(from, new XZ(-12, 0), THREATS, .3, (x, z) -> true));
    }

    @Test void everyObservedThreatMustBeOutsideImmediateRangeAndNotClosing() {
        var from = new XZ(.5, .5);
        var to = new XZ(-5.5, .5);
        assertFalse(clearRetreat(from, to, List.of(THREATS.getFirst(), new Point(-20, 65.6, 0)), .3, (x, z) -> true));
        assertFalse(clearRetreat(from, to, List.of(new Point(12.5, 65.6, .5)), .3, (x, z) -> true));
        assertFalse(clearRetreat(from, null, THREATS, .3, (x, z) -> true));
        assertFalse(clearRetreat(from, to, List.of(), .3, (x, z) -> true));
    }

    @Test void noWorldProbeForInvalidGeometryOrUnknownFootprint() {
        var start = new XZ(.5, .5);
        var goal = new XZ(-5.5, .5);
        assertFalse(clearRetreat(null, goal, THREATS, .3, (x, z) -> fail()));
        assertFalse(clearRetreat(start, new XZ(Double.NaN, 2), THREATS, .3, (x, z) -> fail()));
        assertFalse(clearRetreat(start, goal, THREATS, Double.NaN, (x, z) -> fail()));
        assertFalse(clearRetreat(start, goal, THREATS, 0, (x, z) -> fail()));
    }

    @Test void primaryWallAtEdgeOfLegacyTravelRangeIsStillExamined() {
        assertEquals(HardCover.REACHABLE, localCover(new TestField(17, 90), flat(), START, THREATS,
                f -> f.equals(new Foot(16, 64, 0))));
        assertEquals(HardCover.UNAVAILABLE, localCover(new TestField(18, 90), flat(), START, THREATS, f -> fail()));
    }
}
