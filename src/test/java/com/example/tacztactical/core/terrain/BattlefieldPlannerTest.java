package com.example.tacztactical.core.terrain;

import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class BattlefieldPlannerTest {
    private static final int N = 73, MID = N / 2, A = MID * N + MID - 10, B = A + 20;
    private final Kind[] cells = new Kind[N * N];
    private final int[] h = new int[cells.length], cover = new int[cells.length];
    private final BitSet hard = new BitSet(), excluded = new BitSet();

    BattlefieldPlannerTest() {
        Arrays.fill(cells, GROUND);
        Arrays.fill(h, 64);
        excluded.set(0, cells.length);
        excluded.clear(A);
        excluded.clear(B);
    }

    private TerrainMap map() { return new TerrainMap(N, N, -50, 10, cells, h, cover); }
    private TerrainMap surface() { return TerrainSurface.build(N, N, -50, 10, cells, h, hard); }

    private TerrainMap forest() {
        for (int z = 1; z < N; z += 5) for (int x = 1; x < N; x += 5) {
            int i = z * N + x;
            cells[i] = BLOCKED;
            h[i] = 71;
            hard.set(i);
        }
        return surface();
    }

    @Test void plainAndEvenOverratedFeaturelessPlatformAreRejected() {
        assertTrue(BattlefieldPlanner.plan(surface(), 5).isEmpty());
        Arrays.fill(cover, 100);
        assertTrue(BattlefieldPlanner.plan(map(), 5).isEmpty());
    }

    @Test void forestSupportsTwoCompactConnectedFairTeamsAndStableSelection() {
        var map = forest();
        var plan = BattlefieldPlanner.plan(map, 9).orElseThrow();
        assertEquals(plan, BattlefieldPlanner.plan(map, 9).orElseThrow());
        assertTrue(plan.blockedOnAxis() > 0);
        assertTrue(plan.separation() >= 14 && plan.separation() <= 30);
        assertTrue(plan.coverRed() >= .06 && plan.coverBlue() >= .06);
        assertTrue(Math.abs(plan.coverRed() - plan.coverBlue()) <= .25);
        assertTrue(plan.elevationDifference() <= 4 && plan.heightRangeBlue() <= 3 && plan.heightRangeRed() <= 3);
        var origin = plan.red().getFirst();
        for (var team : List.of(plan.red(), plan.blue())) {
            assertEquals(9, team.size());
            for (var p : team) {
                assertTrue(map.ground(p.x(), p.z()));
                assertTrue(map.dryConnected(map.index(origin.x(), origin.z()), map.index(p.x(), p.z())));
                assertTrue(Math.abs(team.getFirst().x() - p.x()) <= 4 && Math.abs(team.getFirst().z() - p.z()) <= 4);
                for (var q : team) if (p != q) assertTrue(Math.hypot(p.x() - q.x(), p.z() - q.z()) >= 2);
            }
        }
        for (var p : plan.red()) for (var q : plan.blue()) assertTrue(Math.hypot(p.x() - q.x(), p.z() - q.z()) >= 6);
    }

    @Test void traversableOneBlockTerracesProvidePartialCoverWithoutTrees() {
        for (int i = 0; i < h.length; i++) if (i % N % 6 == 0) h[i]++;
        var map = surface();
        var plan = BattlefieldPlanner.plan(map, 6).orElseThrow();
        assertEquals(0, plan.blockedOnAxis());
        assertTrue(plan.ridgeOnAxis() > 0);
        assertEquals(0, map.summary().cliff());
    }

    @Test void allPreviouslyOccupiedCellsAreExcludedNotJustTheAnchors() {
        var map = forest();
        var first = BattlefieldPlanner.plan(map, 6).orElseThrow();
        var mask = new BitSet();
        for (var team : List.of(first.red(), first.blue())) for (var p : team) mask.set(map.index(p.x(), p.z()));
        var second = BattlefieldPlanner.plan(map, 6, mask).orElseThrow();
        assertEquals(12, mask.cardinality());
        for (var team : List.of(second.red(), second.blue())) for (var p : team) assertFalse(mask.get(map.index(p.x(), p.z())));
        mask.set(0, cells.length);
        assertTrue(BattlefieldPlanner.plan(map, 6, mask).isEmpty());
    }

    @Test void dangerousAxisAndUnsafeMarginsVetoOtherwiseValidStances() {
        cells[A + 10] = BLOCKED;
        cover[A] = cover[B] = 25;
        assertTrue(BattlefieldPlanner.plan(map(), 1, excluded).isPresent());
        for (Kind obstacle : new Kind[]{HAZARD, CLIFF}) {
            for (int i : new int[]{A + 7, A - 2 * N - 2, B + 2 * N}) {
                cells[i] = obstacle;
                assertTrue(BattlefieldPlanner.plan(map(), 1, excluded).isEmpty());
                cells[i] = GROUND;
            }
        }
        cells[B + N + 1] = WATER;
        assertTrue(BattlefieldPlanner.plan(map(), 1, excluded).isEmpty());
    }

    @Test void connectedRampCannotExceedFairnessBounds() {
        cells[A + 10] = BLOCKED;
        cover[A] = 50;
        cover[B] = 25;
        for (int i = 0; i < h.length; i++) h[i] += Math.clamp((i % N - (MID - 10)) / 3, 0, 4);
        var allowed = BattlefieldPlanner.plan(map(), 1, excluded).orElseThrow();
        assertEquals(4, allowed.elevationDifference());
        cover[B] = 24;
        assertTrue(BattlefieldPlanner.plan(map(), 1, excluded).isEmpty());
        cover[B] = 25;
        for (int i = 0; i < h.length; i++) if (i % N >= MID + 6) h[i]++;
        assertTrue(map().dryConnected(A, B));
        assertTrue(BattlefieldPlanner.plan(map(), 1, excluded).isEmpty());
    }

    @Test void unbrokenWallIsNotAnArenaButAnOpeningMakesItReachable() {
        cover[A] = cover[B] = 20;
        for (int z = 0; z < N; z++) cells[z * N + MID] = BLOCKED;
        assertTrue(BattlefieldPlanner.plan(map(), 1, excluded).isEmpty());
        cells[(MID + 2) * N + MID] = GROUND;
        assertEquals(1, BattlefieldPlanner.plan(map(), 1, excluded).orElseThrow().blockedOnAxis());
    }
}
