package com.example.tacztactical.runtime;

import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainRoute;
import com.example.tacztactical.core.terrain.TerrainRouter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

/** Uses vanilla path value objects, never a server, mob or mocked world. */
class TerrainWalkerTest {
    private static final BlockPos START = new BlockPos(-247, 65, 409);

    private static TerrainMap map(String... rows) {
        int width = rows[0].length();
        var cells = String.join("", rows).chars().mapToObj(c -> switch (c) {
            case '.' -> GROUND;
            case '~' -> WATER;
            case '!' -> HAZARD;
            case '^' -> CLIFF;
            case '#' -> BLOCKED;
            default -> throw new IllegalArgumentException();
        }).toArray(TerrainMap.Kind[]::new);
        int[] heights = new int[cells.length];
        Arrays.fill(heights, 65);
        return new TerrainMap(width, rows.length, START.getX(), START.getZ(), cells, heights, new int[cells.length]);
    }

    private static Path path(boolean reached, BlockPos... points) {
        var nodes = new ArrayList<Node>();
        for (BlockPos pos : points) nodes.add(new Node(pos.getX(), pos.getY(), pos.getZ()));
        return new Path(nodes, points[points.length - 1], reached);
    }

    private static boolean accepts(TerrainMap map, TerrainRoute route, Path path) {
        return TerrainFollow.complies(map, route, 0, route.steps().size() - 1, START, path);
    }

    @Test void rejectRiverShortcutAndAcceptTheBankWithNonzeroWorldOrigin() {
        var map = map(".~.", "...");
        var dry = TerrainRouter.find(map, 0, 0, 2, 0).orElseThrow();
        assertTrue(dry.dry());
        assertEquals(START.east(2), TerrainFollow.world(map, dry.steps().getLast()));
        assertFalse(accepts(map, dry, path(true, START, START.east(), START.east(2))));
        assertFalse(accepts(map, dry, path(true, START, START.south().east(), START.east(2))));
        assertTrue(accepts(map, dry, path(true, START, START.south(), START.south().east(),
                START.south().east(2), START.east(2))));
    }

    @Test void permitOnlyThePlannedCrossingAndAllowLeavingWater() {
        var map = map(".~.", ".~.");
        var wet = TerrainRouter.find(map, 0, 0, 2, 0).orElseThrow();
        BlockPos river = START.east().below();
        assertEquals(1, wet.wetSteps());
        assertEquals(river, TerrainFollow.world(map, wet.steps().get(1)));
        assertTrue(accepts(map, wet, path(true, START, river, START.east(2))));
        assertFalse(accepts(map, wet, path(true, START, START.south(), river.south(), START.south().east(2), START.east(2))));
        var exit = TerrainRouter.find(map, 1, 0, 2, 0).orElseThrow();
        assertTrue(exit.dry()); // wetSteps excludes the occupied start
        assertTrue(TerrainFollow.complies(map, exit, 0, 1, river, path(true, river, START.east(2))));
    }

    @Test void rejectHardVetoesEvenForAnOtherwiseWetPath() {
        var wet = TerrainRouter.find(map(".~."), 0, 0, 2, 0).orElseThrow();
        for (String row : new String[]{".!.", ".^.", ".#."}) {
            assertFalse(accepts(map(row), wet, path(true, START, START.east(), START.east(2))), row);
        }
    }

    @Test void rejectInvalidIncompleteOrOffMapVanillaPathsAndIgnoreConsumedNodes() {
        var map = map("...");
        var route = TerrainRouter.find(map, 0, 0, 2, 0).orElseThrow();
        assertFalse(accepts(map, route, null));
        assertFalse(accepts(map, route, path(false, START, START.east(), START.east(2))));
        assertFalse(accepts(map, route, path(true, START, START.east())));
        assertFalse(accepts(map, route, path(true, START, START.east(2))));
        assertFalse(accepts(map, route, path(true, START, START.east().above(2), START.east(2))));
        Path live = path(true, START.west(), START, START.east(), START.east(2));
        assertFalse(accepts(map, route, live));
        live.advance();
        assertTrue(accepts(map, route, live));
        live.setNextNodeIndex(live.getNodeCount());
        assertFalse(accepts(map, route, live));
    }

    @Test void lookaheadLimitsBothCostAndDistanceAndStopsAtTheLastStep() {
        var dry = TerrainRouter.find(map("........"), 0, 0, 7, 0).orElseThrow();
        assertEquals(4, TerrainFollow.ahead(dry, 0));
        assertEquals(7, TerrainFollow.ahead(dry, 4));
        assertEquals(7, TerrainFollow.ahead(dry, 7));
        var wet = TerrainRouter.find(map(".~~~."), 0, 0, 4, 0).orElseThrow();
        assertEquals(2, TerrainFollow.ahead(wet, 0));
        assertEquals(4, TerrainFollow.ahead(wet, 2));
        assertEquals(0, TerrainFollow.ahead(TerrainRouter.find(map("."), 0, 0, 0, 0).orElseThrow(), 0));
    }

    @Test void noPhantomProgressOnBacktrackWrongFloorOrUnissuedLeg() {
        var route = TerrainRouter.find(map("......"), 0, 0, 5, 0).orElseThrow();
        assertEquals(3, TerrainFollow.advance(route, 1, 4, 3, 65, 0));
        assertEquals(1, TerrainFollow.advance(route, 1, 4, 0, 65, 0));
        assertEquals(1, TerrainFollow.advance(route, 1, 4, 5, 65, 0));
        assertEquals(1, TerrainFollow.advance(route, 1, 4, 3, 68, 0));
        assertFalse(TerrainFollow.stalled(131, 100, false));
        assertTrue(TerrainFollow.stalled(132, 100, false));
        assertFalse(TerrainFollow.stalled(159, 100, true));
        assertTrue(TerrainFollow.stalled(160, 100, true));
    }

    @Test void blockedDestinationEndsOnReachableSideWithoutCrossingWall() {
        var map = map("...#..");
        var route = TerrainRouter.findPartial(map, 0, 0, 5, 0).orElseThrow();
        assertEquals(2, route.steps().getLast().x());
        assertEquals(2, TerrainFollow.ahead(route, 0));
        assertTrue(TerrainRouter.findPartial(map, 2, 0, 5, 0).isEmpty());
        assertEquals(0, TerrainFollow.destination(map(".~~"), 1, 0));
    }

    @Test void rawFlankVectorAtEyeHeightUsesFloorNotTruncationAndResolvesARealFootCell() {
        var map = map(".....", ".....");
        Vec3 sight = Vec3.atBottomCenterOf(START).add(1.2, 1.62, 0);
        Vec3 raw = sight.add(1.24, 0, .86); // local (2.94, 1.36), world X negative
        var checked = new ArrayList<BlockPos>();
        int goal = TerrainFollow.destination(map, START, raw, checked::add);
        assertEquals(map.index(2, 1), goal);
        assertEquals(java.util.List.of(START.east(2).south()), checked);
        assertEquals(-1, TerrainFollow.destination(map, START.above(2), raw, pos -> true));
        assertEquals(-1, TerrainFollow.destination(map, START, raw.add(0, 6, 0), pos -> true));
        assertEquals(-1, TerrainFollow.destination(map, START, raw.add(-3, 0, 0), pos -> true));
        assertEquals(-1, TerrainFollow.destination(map, START, raw.add(0, Double.NaN, 0), pos -> true));
    }

    @Test void invalidRawGoalPrefersConnectedBankButPreservesExactFordOrder() {
        var raw = Vec3.atBottomCenterOf(START.east(3));
        for (String row : new String[]{"..~~.", "..##.", "..^!.", "..#!."}) {
            var map = map(row);
            int resolved = TerrainFollow.destination(map, START, raw, pos -> true);
            assertEquals(1, resolved, row); // dry connection outranks nearer isolated bank
            assertTrue(TerrainRouter.find(map, 0, 0, resolved, 0).orElseThrow().dry());
        }
        var ford = map("..~~.");
        int target = TerrainFollow.destination(ford, START, raw.add(1, 0, 0), pos -> true);
        assertEquals(4, target);
        assertEquals(2, TerrainRouter.find(ford, 0, 0, target, 0).orElseThrow().wetSteps());
        assertEquals(-1, TerrainFollow.destination(map(".~~~~~"), START, raw, pos -> true));
    }

    @Test void highRoofOrStaleColumnCannotHijackAStandPosition() {
        var roof = new TerrainMap(4, 1, START.getX(), START.getZ(), new TerrainMap.Kind[]{GROUND, GROUND, GROUND, GROUND},
                new int[]{65, 65, 65, 72}, new int[4]);
        Vec3 raw = Vec3.atBottomCenterOf(START.east(3));
        assertEquals(2, TerrainFollow.destination(roof, START, raw, pos -> true));
        assertEquals(-1, TerrainFollow.destination(roof, START, raw.add(0, 7, 0), pos -> true));
        assertEquals(1, TerrainFollow.destination(roof, START, raw, pos -> !pos.equals(START.east(2))));
        assertEquals(-1, TerrainFollow.destination(roof, START, raw, pos -> false));
    }

    @Test void partialMustStopOnDryGroundAndImproveTheRawOrder() {
        Vec3 raw = Vec3.atBottomCenterOf(START.east(5));
        var wall = map("...#..");
        var end = TerrainRouter.findPartial(wall, 0, 0, 5, 0).orElseThrow().steps().getLast();
        assertTrue(TerrainFollow.usefulPartial(wall, START, raw, end));
        assertFalse(TerrainFollow.usefulPartial(wall, START.east(2), raw, end));
        assertFalse(TerrainFollow.usefulPartial(wall, START, raw.add(-5, 0, 0), end));
        assertFalse(TerrainFollow.usefulPartial(wall, START, raw.add(0, 5, 0), end));
        var flooded = map("..~#..");
        var wetEnd = TerrainRouter.findPartial(flooded, 0, 0, 5, 0).orElseThrow().steps().getLast();
        assertEquals(WATER, wetEnd.kind());
        assertFalse(TerrainFollow.usefulPartial(flooded, START, raw, wetEnd));
    }
}
