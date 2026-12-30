package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.terrain.BattlefieldPlanner.Deployment;
import com.example.tacztactical.core.terrain.BattlefieldPlanner.Position;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static com.example.tacztactical.core.strategy.BattleEnvironment.assess;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class BattleEnvironmentTest {
    private static final int SIDE = 51;
    private static final List<Position> RED = List.of(p(13, 25), p(13, 27));
    private static final List<Position> BLUE = List.of(p(37, 25), p(37, 27));
    private final Kind[] cells = new Kind[SIDE * SIDE];
    private final int[] heights = new int[cells.length];
    private final int[] cover = new int[cells.length];

    BattleEnvironmentTest() { Arrays.fill(cells, GROUND); }

    private static Position p(int x, int z) { return new Position(x, z, 0, 0); }
    private TerrainMap map() { return new TerrainMap(SIDE, SIDE, -310, 280, cells, heights, cover); }

    @Test void openCorridorIsInvariantToSideSwapAndOutsideWaterOrTrees() {
        var before = assess(map(), RED, BLUE);
        for (int i = 0; i < cells.length; i++) {
            if (i / SIDE < 17) cells[i] = WATER;
            if (i / SIDE > 33) cells[i] = BLOCKED;
        }
        assertEquals(OPEN, before.kind());
        assertEquals(4, before.metrics().clearLanes());
        assertTrue(before.reliableLane());
        assertEquals(before, assess(map(), BLUE, RED));
        assertEquals(before, assess(map(), new Deployment(RED, BLUE, 1, 0, 0, 0, 0, 0, 0, 0, 0, 24)));
    }

    @Test void waterAndHazardsAreNotWallsOrGroundCover() {
        Arrays.fill(cells, WATER);
        Arrays.fill(cover, 100);
        cells[25 * SIDE + 25] = HAZARD;
        for (Position p : List.of(RED.getFirst(), BLUE.getFirst())) {
            cells[p.z() * SIDE + p.x()] = GROUND;
            cover[p.z() * SIDE + p.x()] = 0;
        }
        var env = assess(map(), RED, BLUE);
        assertEquals(OPEN, env.kind());
        assertEquals(0, env.metrics().cover());
        assertTrue(env.metrics().water() > .9);
        assertTrue(env.metrics().hazard() > 0);
        assertEquals(0, env.metrics().occlusion());
    }

    @Test void aSingleRidgeBreaksLanesButIsNotDenseForest() {
        for (int z = 0; z < SIDE; z++) heights[z * SIDE + 25] = 2;
        var env = assess(map(), RED, BLUE);
        assertEquals(BROKEN, env.kind());
        assertEquals(1, env.metrics().occlusion());
        assertFalse(env.reliableLane());
    }

    @Test void nonHardBlockedCellsDoNotInventCoverOrOcclusion() {
        for (int i = 0; i < cells.length; i++) if ((i % SIDE) % 5 == 0) cells[i] = BLOCKED;
        var forest = assess(map(), RED, BLUE);
        var unknown = assess(new TerrainMap(SIDE, SIDE, 0, 0, cells, heights, cover, new BitSet()), RED, BLUE);
        assertEquals(CLOSE, forest.kind());
        assertFalse(forest.reliableLane());
        assertEquals(0, unknown.metrics().hard());
        assertEquals(forest.metrics().blocked(), unknown.metrics().blocked());
        assertEquals(OPEN, unknown.kind());
    }

    @Test void liveForestWithFewSolidTrunksStillProducesAThreePersonCqbElement() {
        // Actual TERRAIN_PLAN, including the true hard mask and elevations missing from ASCII.
        var live = new BattleEnvironment.Metrics(652, 549, 25, 9, .640, .290, .146, .040, .012, 0, 0);
        var kind = BattleEnvironment.classify(live);
        assertEquals(CLOSE, kind);
        var env = new BattleEnvironment(kind, live, true);
        for (var doctrine : com.example.tacztactical.core.doctrine.TacticalDoctrine.values()) {
            var roles = TacticalRoster.adapt(doctrine, 4, 5, env, null);
            assertEquals(3, roles.stream().filter(r -> r.defaultWeapon() == com.example.tacztactical.core.WeaponCategory.CLOSE).count());
        }
    }

    @Test void denseColumnRuleNeedsAllThreeSignalsAndIncludesItsBoundary() {
        assertEquals(CLOSE, classifyMixed(.10, .50, .20));
        assertEquals(BROKEN, classifyMixed(.099, .50, .20));
        assertEquals(BROKEN, classifyMixed(.10, .49, .20));
        assertEquals(BROKEN, classifyMixed(.10, .50, .199));
    }

    private static EnvironmentKind classifyMixed(double blocked, double occlusion, double cover) {
        return BattleEnvironment.classify(new BattleEnvironment.Metrics(1000, 900, 100, 0, occlusion,
                cover, blocked, .04, 0, 0, 0));
    }

    @Test void sparseShoreDoesNotBecomeDenseFromWaterRoughnessOrAnOccludedAxis() {
        var shore = new BattleEnvironment.Metrics(500, 200, 25, 22, .12, .12, .02, .01, .02, .56, 0);
        var bluff = new BattleEnvironment.Metrics(500, 200, 25, 0, 1, .12, .02, .01, .18, .40, 0);
        assertEquals(OPEN, BattleEnvironment.classify(shore));
        assertEquals(BROKEN, BattleEnvironment.classify(bluff));
    }

    @Test void degenerateSitesRemainFiniteAndOutsideCoordinatesAreRejected() {
        var env = assess(map(), RED.subList(0, 1), RED.subList(0, 1));
        assertEquals(0, env.metrics().rays());
        assertTrue(Double.isFinite(env.metrics().occlusion()));
        assertFalse(env.reliableLane());
        assertThrows(IllegalArgumentException.class, () -> assess(map(), RED, List.of()));
        assertThrows(IllegalArgumentException.class, () -> assess(map(), RED, List.of(p(-1, 1))));
    }

    @Test void archivedForestAndLakeAreDistinctUsingTheirActualDeploymentFootprints() throws IOException {
        // Local positions from each TERRAIN_PLAN, using floor(world) - TERRAIN_SURVEY origin.
        var forest = assess(archive("live-forest-terrain-map-round2.txt"),
                List.of(p(14,51), p(12,51), p(14,49), p(14,53), p(16,50)),
                List.of(p(42,44), p(40,44), p(42,42), p(44,44), p(43,46)));
        var lake = assess(archive("live-lakeside-terrain-map.txt"),
                List.of(p(18,58), p(16,58), p(18,56), p(18,60), p(20,58)),
                List.of(p(36,64), p(34,64), p(36,62), p(36,66), p(38,64)));
        System.out.println("forest=" + forest.summary());
        System.out.println("lake=" + lake.summary());
        assertEquals(CLOSE, forest.kind(), forest::summary);
        assertNotEquals(CLOSE, lake.kind(), lake::summary);
        assertTrue(forest.metrics().hard() > lake.metrics().hard());
        assertTrue(lake.metrics().water() < .60, "The full survey is 69.5% water");
        assertEquals(25, forest.metrics().rays());
    }

    /** Archive omits heights and the hard mask. Use flat ground, # as hard, and cover bin midpoints. */
    private static TerrainMap archive(String name) throws IOException {
        List<String> lines = Files.readAllLines(Path.of("docs", name));
        int width = lines.getFirst().length();
        Kind[] kinds = new Kind[lines.size() * width];
        int[] cover = new int[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            char symbol = lines.get(i / width).charAt(i % width);
            kinds[i] = switch (symbol) {
                case '#' -> BLOCKED;
                case '^' -> CLIFF;
                case '~' -> WATER;
                case '!' -> HAZARD;
                case '.', ':', '+' -> GROUND;
                default -> throw new IllegalArgumentException("Unexpected terrain symbol: " + symbol);
            };
            cover[i] = switch (symbol) { case '.' -> 16; case ':' -> 50; case '+' -> 83; default -> 0; };
        }
        return new TerrainMap(width, lines.size(), 0, 0, kinds, new int[kinds.length], cover);
    }
}
