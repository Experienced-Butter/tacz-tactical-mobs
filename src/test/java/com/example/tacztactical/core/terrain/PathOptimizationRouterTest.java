package com.example.tacztactical.core.terrain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

/** Independent small-grid oracle. No game world, router internals, heap or component labels. */
class PathOptimizationRouterTest {
    private static boolean slope(TerrainMap m, int i, int j) {
        return Math.abs((long) m.heightAt(i) - m.heightAt(j)) <= 1;
    }

    private static boolean legal(TerrainMap m, int a, int b, boolean dry, int goal) {
        int w = m.width(), x = a % w, z = a / w, u = b % w, v = b / w;
        if (Math.max(Math.abs(x - u), Math.abs(z - v)) != 1 || !m.kindAt(b).walkable || !slope(m, a, b)) return false;
        if (dry && m.kindAt(b) == WATER && b != goal) return false;
        if (x == u || z == v) return true;
        boolean drySides = dry || m.kindAt(a) == GROUND && m.kindAt(b) == GROUND;
        for (int s : new int[]{v * w + x, z * w + u}) {
            if (!m.kindAt(s).walkable || drySides && m.kindAt(s) != GROUND || !slope(m, a, s) || !slope(m, b, s)) return false;
        }
        return true;
    }

    private static double weight(TerrainMap m, int a, int b) {
        boolean diagonal = a % m.width() != b % m.width() && a / m.width() != b / m.width();
        return (m.kindAt(b) == WATER ? 7 : 1) * (diagonal ? Math.sqrt(2) : 1);
    }

    private static double[] distances(TerrainMap m, int start, int goal, boolean dry) {
        int n = m.cellCount();
        boolean[] done = new boolean[n];
        double[] d = new double[n];
        Arrays.fill(d, Double.POSITIVE_INFINITY);
        d[start] = 0;
        while (true) {
            int at = -1;
            for (int i = 0; i < n; i++) if (!done[i] && Double.isFinite(d[i]) && (at < 0 || d[i] < d[at])) at = i;
            if (at < 0) return d;
            done[at] = true;
            for (int j = 0; j < n; j++) if (!done[j] && legal(m, at, j, dry, goal)) {
                d[j] = Math.min(d[j], d[at] + weight(m, at, j));
            }
        }
    }

    private static double octile(int w, int i, int j) {
        int dx = Math.abs(i % w - j % w), dz = Math.abs(i / w - j / w);
        return Math.max(dx, dz) + (Math.sqrt(2) - 1) * Math.min(dx, dz);
    }

    private static void check(TerrainMap m, int start, int goal) {
        int w = m.width();
        var strict = TerrainRouter.find(m, start % w, start / w, goal % w, goal / w);
        var result = TerrainRouter.findPartial(m, start % w, start / w, goal % w, goal / w);
        assertEquals(result, TerrainRouter.findPartial(m, start % w, start / w, goal % w, goal / w));
        if (!m.kindAt(start).walkable) {
            assertTrue(strict.isEmpty() && result.isEmpty());
            return;
        }
        double[] costs = distances(m, start, goal, true);
        boolean dry = Double.isFinite(costs[goal]);
        if (!dry) costs = distances(m, start, goal, false);
        if (Double.isFinite(costs[goal])) assertEquals(strict.orElseThrow(), result.orElseThrow());
        else assertTrue(strict.isEmpty());
        int expected = start;
        for (int i = 0; i < costs.length; i++) {
            if (!Double.isFinite(costs[i])) continue;
            double d = octile(w, i, goal), best = octile(w, expected, goal);
            if (d < best || d == best && (costs[i] < costs[expected]
                    || costs[i] == costs[expected] && i < expected)) expected = i;
        }
        if (expected == start && start != goal) {
            assertTrue(result.isEmpty());
            return;
        }
        var r = result.orElseThrow();
        int prev = start, wet = 0;
        double cost = 0;
        for (int k = 0; k < r.steps().size(); k++) {
            var s = r.steps().get(k);
            int i = m.index(s.x(), s.z());
            assertEquals(m.kindAt(i), s.kind());
            assertEquals(m.heightAt(i), s.height());
            if (k == 0) assertEquals(start, i);
            else {
                assertTrue(legal(m, prev, i, dry, goal));
                cost += weight(m, prev, i);
                if (s.kind() == WATER) wet++;
            }
            prev = i;
        }
        assertEquals(expected, prev);
        assertEquals(costs[expected], r.cost(), 1e-9);
        assertEquals(cost, r.cost(), 1e-9);
        assertEquals(wet, r.wetSteps());
        assertEquals(octile(w, start, expected), r.straightLineCost(), 1e-9);
    }

    @Test void dryBanksConnectedOnlyByWaterStillReachTheExactGoalAtMinimumCost() {
        var cells = new TerrainMap.Kind[]{GROUND, WATER, WATER, WATER, GROUND,
                                         GROUND, GROUND, WATER, GROUND, GROUND};
        var map = new TerrainMap(5, 2, 0, 0, cells, new int[10], new int[10]);
        assertFalse(map.dryConnected(0, 4));
        assertTrue(map.walkConnected(0, 4));
        var full = TerrainRouter.find(map, 0, 0, 4, 0).orElseThrow();
        assertEquals(full, TerrainRouter.findPartial(map, 0, 0, 4, 0).orElseThrow());
        assertEquals(12, full.cost());
        assertEquals(1, full.wetSteps());
        assertEquals(4, full.steps().getLast().x());
        assertEquals(0, full.steps().getLast().z());
        check(map, 0, 4);
        check(map, 4, 0);
    }

    @Test void partialCanRequireAWetCrossingBeforeACliffButCannotInventProgressAtTheBank() {
        var cells = new TerrainMap.Kind[]{GROUND, WATER, WATER, GROUND, CLIFF, GROUND};
        var map = new TerrainMap(6, 1, 0, 0, cells, new int[6], new int[6]);
        for (int goal : new int[]{4, 5}) {
            assertTrue(TerrainRouter.find(map, 0, 0, goal, 0).isEmpty());
            var partial = TerrainRouter.findPartial(map, 0, 0, goal, 0).orElseThrow();
            assertEquals(3, partial.steps().getLast().x());
            assertEquals(2, partial.wetSteps());
            assertEquals(15, partial.cost());
            assertTrue(TerrainRouter.findPartial(map, 3, 0, goal, 0).isEmpty());
            check(map, 0, goal);
            check(map, 1, goal);
        }
        check(map, 0, 2); // wet endpoint and a compulsory additional wet entry
        check(map, 1, 3);
    }

    @Test void directDryRoutesStillValidateTheWholeLineAndBothDiagonalShoulders() {
        var cells = new TerrainMap.Kind[25];
        Arrays.fill(cells, GROUND);
        var clear = new TerrainMap(5, 5, 0, 0, cells, new int[25], new int[25]);
        for (int goal : new int[]{0, 2, 4, 10, 12, 14, 20, 22, 24}) check(clear, 12, goal);
        for (var veto : new TerrainMap.Kind[]{WATER, CLIFF, HAZARD, BLOCKED}) {
            cells[13] = veto;
            var map = new TerrainMap(5, 5, 0, 0, cells, new int[25], new int[25]);
            check(map, 0, 24);
            check(map, 10, 14);
            assertTrue(TerrainRouter.find(map, 0, 0, 4, 4).orElseThrow().cost() > 4 * Math.sqrt(2));
            assertTrue(TerrainRouter.find(map, 0, 2, 4, 2).orElseThrow().cost() > 4);
        }
        cells[13] = GROUND;
        int[] y = new int[25];
        y[13] = 2;
        var slope = new TerrainMap(5, 5, 0, 0, cells, y, new int[25]);
        check(slope, 0, 24);
        check(slope, 10, 14);
    }

    @Test void randomizedStrictAndPartialAgreeWithExhaustiveDijkstra() {
        var rng = new Random(104729);
        for (int sample = 0; sample < 300; sample++) {
            int w = 1 + rng.nextInt(8), h = 1 + rng.nextInt(8), n = w * h;
            var cells = new TerrainMap.Kind[n];
            int[] y = new int[n];
            for (int i = 0; i < n; i++) {
                cells[i] = switch (rng.nextInt(12)) {
                    case 0 -> HAZARD;
                    case 1 -> CLIFF;
                    case 2 -> BLOCKED;
                    case 3, 4 -> WATER;
                    default -> GROUND;
                };
                y[i] = rng.nextInt(24) == 0 ? Integer.MIN_VALUE : 64 + rng.nextInt(3);
            }
            var m = new TerrainMap(w, h, -77, 10, cells, y, new int[n]);
            for (int q = 0; q < 12; q++) check(m, rng.nextInt(n), rng.nextInt(n));
        }
    }

    @Test void sharedMapAndEqualSizeDifferentMapsAreIsolatedAcrossFourteenWorkers() throws Exception {
        int n = 73 * 73;
        var cells = new TerrainMap.Kind[n];
        Arrays.fill(cells, GROUND);
        var open = new TerrainMap(73, 73, 0, 0, cells, new int[n], new int[n]);
        for (int i = 36; i < n; i += 73) cells[i] = HAZARD;
        var split = new TerrainMap(73, 73, 0, 0, cells, new int[n], new int[n]);
        try (var pool = Executors.newFixedThreadPool(14)) {
            var jobs = new ArrayList<Future<?>>();
            for (int worker = 0; worker < 14; worker++) {
                int z = worker * 5;
                jobs.add(pool.submit(() -> {
                    for (int step = 0; step < 20; step++) {
                        var a = TerrainRouter.findPartial(open, step, z, 72, z).orElseThrow();
                        var b = TerrainRouter.findPartial(split, step, z, 72, z).orElseThrow();
                        assertEquals(72 - step, a.cost());
                        assertEquals(35 - step, b.cost());
                        assertTrue(TerrainRouter.find(split, step, z, 72, z).isEmpty());
                    }
                }));
            }
            for (var job : jobs) job.get();
        }
    }
}
