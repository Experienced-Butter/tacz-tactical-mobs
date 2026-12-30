package com.example.tacztactical.core.terrain;

import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class TerrainRouterTest {
    private static TerrainMap grid(String... rows) {
        Kind[] kinds = String.join("", rows).chars().mapToObj(c -> switch (c) {
            case '.' -> GROUND;
            case '~' -> WATER;
            case '!' -> HAZARD;
            case '^' -> CLIFF;
            case '#' -> BLOCKED;
            default -> throw new IllegalArgumentException();
        }).toArray(Kind[]::new);
        int[] h = new int[kinds.length];
        Arrays.fill(h, 71);
        return new TerrainMap(rows[0].length(), rows.length, -50, 32, kinds, h, new int[h.length]);
    }

    @Test void dryDetourWinsEvenWhenOneWetStepWouldBeCheaper() {
        var map = grid(".~.", ".~.", ".~.", ".~.", ".~.", "...");
        var route = TerrainRouter.find(map, 0, 0, 2, 0).orElseThrow();
        assertTrue(route.dry());
        assertEquals(12, route.cost());
        assertEquals(10, route.detourCost());
        assertTrue(route.steps().stream().allMatch(s -> s.kind() == GROUND));
        assertEquals(new TerrainRoute.Step(0, 0, 71, GROUND), route.steps().getFirst());
        assertEquals(new TerrainRoute.Step(2, 0, 71, GROUND), route.steps().getLast());
    }

    @Test void unavoidableFordChargesPerEntryAndPrefersTheNarrowChannel() {
        var map = grid(".~~~.", "..~..");
        var route = TerrainRouter.find(map, 0, 0, 4, 0).orElseThrow();
        assertEquals(1, route.wetSteps());
        assertEquals(12, route.cost(), 1e-10);
        assertTrue(route.steps().contains(new TerrainRoute.Step(2, 1, 71, WATER)));
        assertEquals(7, TerrainRouter.find(grid(".~"), 0, 0, 1, 0).orElseThrow().cost());
        var leaving = TerrainRouter.find(grid("~."), 0, 0, 1, 0).orElseThrow();
        assertEquals(1, leaving.cost());
        assertEquals(0, leaving.wetSteps());
    }

    @Test void impassableBandsAndInvalidEndpointsAreRejected() {
        for (String row : new String[]{".!.", ".^.", ".#."}) {
            var map = grid(row);
            assertTrue(TerrainRouter.find(map, 0, 0, 2, 0).isEmpty());
            assertTrue(TerrainRouter.find(map, 1, 0, 2, 0).isEmpty());
            assertTrue(TerrainRouter.find(map, 0, 0, 1, 0).isEmpty());
            assertTrue(TerrainRouter.find(map, -1, 0, 2, 0).isEmpty());
            assertTrue(TerrainRouter.find(map, 2, 0, 3, 0).isEmpty());
        }
    }

    @Test void noCornerCuttingThroughObstaclesOrBetweenTwoPools() {
        assertTrue(TerrainRouter.find(grid(".#", "!."), 0, 0, 1, 1).isEmpty());
        assertEquals(2, TerrainRouter.find(grid(".^", ".."), 0, 0, 1, 1).orElseThrow().cost());
        var corner = TerrainRouter.find(grid(".~", "~."), 0, 0, 1, 1).orElseThrow();
        assertEquals(1, corner.wetSteps());
        assertEquals(8, corner.cost());
    }

    @Test void climbLimitAlsoAppliesToWaterAndBothFarEdgesOfADiagonal() {
        for (Kind k : new Kind[]{WATER, GROUND}) {
            var map = new TerrainMap(3, 1, 0, 0, new Kind[]{GROUND, k, GROUND}, new int[]{63, 64, 66}, new int[3]);
            assertTrue(TerrainRouter.find(map, 0, 0, 1, 0).isPresent());
            assertTrue(TerrainRouter.find(map, 0, 0, 2, 0).isEmpty());
            assertTrue(TerrainRouter.find(map, 2, 0, 0, 0).isEmpty());
        }
        var map = new TerrainMap(2, 2, 0, 0, new Kind[]{GROUND, GROUND, GROUND, GROUND},
                new int[]{10, 9, 9, 11}, new int[4]);
        assertTrue(TerrainRouter.find(map, 0, 0, 1, 1).isEmpty());
    }

    @Test void openDiagonalsUseOctileCostAndZeroLengthPathIsImmutable() {
        var map = grid("....", "....", "....");
        var route = TerrainRouter.find(map, 0, 0, 3, 2).orElseThrow();
        assertEquals(1 + 2 * Math.sqrt(2), route.cost(), 1e-12);
        assertEquals(0, route.detourCost(), 1e-12);
        var still = TerrainRouter.find(map, 3, 2, 3, 2).orElseThrow();
        assertEquals(1, still.steps().size());
        assertEquals(0, still.cost());
        assertThrows(UnsupportedOperationException.class, () -> still.steps().clear());
    }

    @Test void symmetricDetoursHaveStablePriorityAndReconstruction() {
        var map = grid(".....", "..#..", ".....");
        var route = TerrainRouter.find(map, 0, 1, 4, 1).orElseThrow();
        assertEquals(2 + 2 * Math.sqrt(2), route.cost(), 1e-12);
        for (int i = 0; i < 20; i++) assertEquals(route, TerrainRouter.find(map, 0, 1, 4, 1).orElseThrow());
    }

    @Test void partialSearchDoesNotChangeStrictResultsOrInventProgress() {
        var map = grid("...#.", "...#.");
        assertTrue(TerrainRouter.find(map, 0, 1, 4, 1).isEmpty());
        for (int x : new int[]{3, 4}) {
            var partial = TerrainRouter.findPartial(map, 0, 1, x, 1).orElseThrow();
            assertEquals(new TerrainRoute.Step(2, 1, 71, GROUND), partial.steps().getLast());
            assertEquals(2, partial.cost());
            assertTrue(TerrainRouter.findPartial(map, 2, 1, x, 1).isEmpty());
        }
        assertTrue(TerrainRouter.findPartial(map, 0, 0, 5, 0).isEmpty());
        assertEquals(TerrainRouter.find(map, 0, 1, 2, 0), TerrainRouter.findPartial(map, 0, 1, 2, 0));
    }
}
