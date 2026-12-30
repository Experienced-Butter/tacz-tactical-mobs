package com.example.tacztactical.runtime;

import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import com.example.tacztactical.core.terrain.TerrainRouter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.function.Predicate;

import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;
import static com.example.tacztactical.runtime.TerrainFollow.ShortStep.State.*;
import static org.junit.jupiter.api.Assertions.*;

/** Synthetic snapshots and explicit live vetoes, not a replay of the server's collision state. */
class JungleNavHardeningTest {
    private static final BlockPos BASE = new BlockPos(70, 67, -48);
    private static final Vec3 FEET = new Vec3(70.30, 67.75, -47.70);
    private static final Predicate<BlockPos> DRY = pos -> true;
    private static final Predicate<AABB> CLEAR = box -> true;

    private static TerrainMap flat(BlockPos base, int width, Kind... cells) {
        int[] heights = new int[cells.length];
        Arrays.fill(heights, base.getY());
        return new TerrainMap(width, cells.length / width, base.getX(), base.getZ(), cells, heights, new int[cells.length]);
    }

    private static boolean step(TerrainMap map, Vec3 feet, BlockPos to, boolean aligning,
                                Predicate<BlockPos> live, Predicate<AABB> clearance) {
        AABB body = new AABB(feet.x - .3, feet.y, feet.z - .3, feet.x + .3, feet.y + 1.95, feet.z + .3);
        return TerrainFollow.clearStep(map, feet, body, to, aligning, live, clearance);
    }

    @Test void adjacentFractionalTracePositionsCanWalkButAreNotAlreadyAtGoal() {
        var east = flat(BASE, 2, GROUND, GROUND);
        assertFalse(TerrainFollow.arrived(FEET, BASE.east(), DRY));
        assertTrue(step(east, FEET, BASE.east(), false, DRY, CLEAR));
        Vec3 north = new Vec3(62.70, 69.54, -46.50);
        BlockPos to = new BlockPos(62, 69, -48);
        assertTrue(step(flat(to, 1, GROUND, GROUND), north, to, false, DRY, CLEAR));
        assertFalse(TerrainFollow.arrived(north, to, DRY));
    }

    @Test void sameCellAndNearEdgeDoNotNeedAnUnnecessaryPathButWallsStillVeto() {
        assertTrue(TerrainFollow.arrived(FEET, BASE, pos -> fail("Already in the resolved dry cell")));
        Vec3 edge = new Vec3(70.95, 67, -47.5);
        assertTrue(TerrainFollow.arrived(edge, BASE.east(), DRY));
        assertFalse(TerrainFollow.arrived(edge, BASE.east(), pos -> false));
        assertFalse(TerrainFollow.arrived(edge, BASE.east().above(), DRY));
    }

    @Test void vetoAnObstructionBetweenClearEndsOrAtTheLowerLanding() {
        var map = flat(BASE, 2, GROUND, GROUND);
        AABB trunk = new AABB(70.9, 68, -48, 71.1, 69, -47);
        AABB fluid = new AABB(71.3, 67, -48, 71.8, 67.5, -47);
        assertFalse(step(map, FEET, BASE.east(), false, DRY, box -> !box.intersects(trunk)));
        assertFalse(step(map, FEET, BASE.east(), false, DRY, box -> !box.intersects(fluid)));
        assertFalse(step(map, FEET, BASE.east(), false, pos -> !pos.equals(BASE), CLEAR));
        assertFalse(step(map, FEET, BASE.east(), false, pos -> !pos.equals(BASE.east()), CLEAR));
        assertFalse(step(map, FEET.add(0, 0, -.1), BASE.east(), false, DRY, CLEAR));
    }

    @Test void rejectHeightJumpsHolesAndUnplannedWaterEvenWithAFreeBody() {
        for (Kind veto : List.of(WATER, HAZARD, CLIFF, BLOCKED)) {
            assertFalse(step(flat(BASE, 2, GROUND, veto), FEET, BASE.east(), false, DRY, CLEAR));
            assertFalse(step(flat(BASE, 2, veto, GROUND), FEET, BASE.east(), false, DRY, CLEAR));
        }
        var levels = new TerrainMap(3, 1, 70, -48, new Kind[]{GROUND, GROUND, GROUND},
                new int[]{67, 69, 67}, new int[3]);
        assertFalse(step(levels, FEET, BASE.east().above(2), false, DRY, CLEAR));
        assertFalse(step(levels, FEET, BASE.east(2), false, DRY, CLEAR));
        assertFalse(step(levels, FEET, BASE.west(), false, DRY, CLEAR));
    }

    @Test void diagonalNeedsBothDryAndLiveShoulders() {
        BlockPos diagonal = BASE.south().east();
        var map = flat(BASE, 2, GROUND, GROUND, GROUND, GROUND);
        assertTrue(step(map, FEET, diagonal, false, DRY, CLEAR));
        assertFalse(step(map, FEET, diagonal, false, pos -> !pos.equals(BASE.south()), CLEAR));
        assertFalse(step(map, FEET, diagonal, false, pos -> !pos.equals(BASE.east()), CLEAR));
        assertFalse(step(flat(BASE, 2, GROUND, WATER, GROUND, GROUND), FEET, diagonal, false, DRY, CLEAR));
        assertFalse(step(flat(BASE, 2, GROUND, GROUND, BLOCKED, GROUND), FEET, diagonal, false, DRY, CLEAR));
    }

    @Test void aConservativeOriginCanOnlyExitPhysicallyToALiveCardinalNeighbour() {
        var soft = new TerrainMap(3, 1, 70, -48, new Kind[]{BLOCKED, GROUND, GROUND},
                new int[]{67, 67, 67}, new int[3], new BitSet());
        Vec3 goal = Vec3.atBottomCenterOf(BASE.east(2));
        assertEquals(-1, TerrainFollow.destination(soft, BASE, goal, DRY));
        BlockPos exit = TerrainFollow.alignment(soft, FEET, to -> step(soft, FEET, to, true, DRY, CLEAR));
        assertEquals(BASE.east(), exit);
        assertTrue(TerrainRouter.findPartial(soft, 0, 0, 2, 0).isEmpty());
        assertEquals(2, TerrainFollow.destination(soft, exit, goal, DRY));
        assertNull(TerrainFollow.alignment(soft, FEET, to -> step(soft, FEET, to, true, DRY, box -> false)));
        assertNull(TerrainFollow.alignment(soft, FEET, to -> step(soft, FEET, to, true, pos -> !pos.equals(BASE), CLEAR)));
        assertNull(TerrainFollow.alignment(soft, Vec3.atBottomCenterOf(exit), to -> fail("Already valid")));
        for (Kind veto : List.of(HAZARD, WATER, BLOCKED)) {
            assertFalse(step(flat(BASE, 2, veto, GROUND), FEET, BASE.east(), true, DRY, CLEAR));
        }
    }

    private static TerrainMap slope(Kind middle, int rise, int run) {
        int n = run + 4;
        Kind[] cells = new Kind[n];
        Arrays.fill(cells, GROUND);
        cells[run / 2] = middle;
        int[] heights = new int[n];
        for (int i = 0; i < n; i++) heights[i] = BASE.getY() + Math.min(rise, i);
        return new TerrainMap(n, 1, BASE.getX(), BASE.getZ(), cells, heights, new int[n]);
    }

    @Test void longConnectedSlopeResolvesToTheRealSurfaceInBothDirectionsWithinLegBudget() {
        var map = slope(GROUND, 8, 30);
        BlockPos crest = BASE.east(30).above(8);
        Vec3 raw = Vec3.atBottomCenterOf(crest).add(.2, 1.62, 0);
        var checked = new ArrayList<BlockPos>();
        assertEquals(30, TerrainFollow.destination(map, BASE, raw, checked::add));
        assertEquals(List.of(crest), checked);
        assertEquals(1, TerrainFollow.destination(map, crest, Vec3.atBottomCenterOf(BASE.east().above()), DRY));
        var route = TerrainRouter.findPartial(map, 0, 0, 30, 0).orElseThrow();
        assertEquals(crest, TerrainFollow.world(map, route.steps().getLast()));
        assertTrue(route.dry());
        assertEquals(4, TerrainFollow.ahead(route, 0));
        assertEquals(-1, TerrainFollow.destination(map, BASE, raw, pos -> false));
    }

    @Test void rejectRoofsBrokenSlopesAndExcessiveGradeOrRise() {
        Vec3 raw = Vec3.atBottomCenterOf(BASE.east(30).above(8));
        for (Kind gap : List.of(WATER, CLIFF, BLOCKED, HAZARD)) {
            assertEquals(-1, TerrainFollow.destination(slope(gap, 8, 30), BASE, raw, DRY));
        }
        assertEquals(-1, TerrainFollow.destination(slope(GROUND, 8, 12), BASE, raw.add(-18, 0, 0), DRY));
        assertEquals(-1, TerrainFollow.destination(slope(GROUND, 11, 36), BASE, raw.add(6, 3, 0), DRY));
        assertEquals(-1, TerrainFollow.destination(slope(GROUND, 8, 30), BASE, raw.add(0, 3, 0), DRY));
        var kinds = new Kind[34];
        Arrays.fill(kinds, GROUND);
        int[] heights = new int[34];
        Arrays.fill(heights, 67);
        Arrays.fill(heights, 26, 34, 75); // flat roof without a ramp
        var roof = new TerrainMap(34, 1, 70, -48, kinds, heights, new int[34]);
        assertEquals(-1, TerrainFollow.destination(roof, BASE, raw, DRY));
    }

    @Test void theExtendedHeightWindowNeverGrantsAnUnboundedWetOrPartialRoute() {
        var limit = TerrainRouter.find(slope(GROUND, 8, 96), 0, 0, 96, 0).orElseThrow();
        var longWay = TerrainRouter.find(slope(GROUND, 8, 97), 0, 0, 97, 0).orElseThrow();
        var wet = TerrainRouter.find(slope(WATER, 8, 30), 0, 0, 30, 0).orElseThrow();
        assertTrue(TerrainFollow.withinBudget(limit, 67, 75, false));
        assertFalse(TerrainFollow.withinBudget(limit, 67, 75, true));
        assertFalse(TerrainFollow.withinBudget(limit, 64, 75, false));
        assertFalse(TerrainFollow.withinBudget(longWay, 67, 75, false));
        assertFalse(TerrainFollow.withinBudget(wet, 67, 75, false));
        assertTrue(TerrainFollow.withinBudget(wet, 71, 75, false)); // normal ford orders unchanged
    }

    @Test void aShortStepExpiresAndCannotBeReusedAfterAKnockbackOrWorldChange() {
        var order = new TerrainFollow.ShortStep(BASE, BASE.east(), 100);
        assertEquals(WALKING, order.check(107, BASE, DRY, DRY));
        assertEquals(TIMEOUT, order.check(108, BASE, DRY, DRY));
        assertEquals(ARRIVED, order.check(108, BASE.east(), DRY, to -> fail("No further steering")));
        assertEquals(UNSAFE, order.check(102, BASE.east(), to -> false, DRY));
        assertEquals(UNSAFE, order.check(102, BASE, DRY, to -> false));
        assertEquals(UNSAFE, order.check(102, BASE.south(), DRY, DRY));
        assertEquals(UNSAFE, order.check(102, BASE.east().below(), DRY, DRY));
    }

    @Test void oneEarlyRecoveryDoesNotRefreshProgressOrSpamAcrossOrders() {
        var recovery = new TerrainFollow.Recovery();
        assertFalse(recovery.shorten(111, 100, true));
        assertFalse(recovery.shorten(112, 100, false));
        assertTrue(recovery.shorten(112, 100, true));
        assertTrue(recovery.announce(112));
        for (int t = 113; t < 132; t++) {
            assertFalse(recovery.shorten(t, 100, true));
            assertFalse(recovery.announce(t));
        }
        assertTrue(TerrainFollow.stalled(132, 100, false));
        recovery.progressed();
        assertFalse(recovery.shortened());
        assertFalse(recovery.announce(131));
        assertTrue(recovery.announce(132));
        assertFalse(recovery.shorten(132, 100, true));
        assertTrue(recovery.shorten(144, 132, true));
    }

    @Test void retryNeverGrantsPermissionForAWetShortcut() {
        var map = flat(BASE, 3, GROUND, WATER, GROUND, GROUND, GROUND, GROUND);
        var route = TerrainRouter.findPartial(map, 0, 0, 2, 0).orElseThrow();
        assertTrue(route.dry());
        Path cut = new Path(List.of(new Node(70, 67, -48), new Node(71, 67, -48), new Node(72, 67, -48)),
                BASE.east(2), true);
        assertFalse(TerrainFollow.complies(map, route, 0, route.steps().size() - 1, BASE, cut));
        assertFalse(TerrainFollow.complies(map, route, 0, 1, BASE, cut));
        assertFalse(step(map, FEET, BASE.east(), false, DRY, CLEAR));
    }
}
