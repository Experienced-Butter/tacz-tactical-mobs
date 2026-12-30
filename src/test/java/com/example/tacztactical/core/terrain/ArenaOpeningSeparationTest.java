package com.example.tacztactical.core.terrain;

import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.BitSet;

import static org.junit.jupiter.api.Assertions.*;

class ArenaOpeningSeparationTest {
    private static TerrainMap forest() {
        int n = 73;
        Kind[] kinds = new Kind[n * n];
        int[] heights = new int[n * n];
        BitSet hard = new BitSet();
        Arrays.fill(kinds, Kind.GROUND);
        Arrays.fill(heights, 64);
        for (int z = 1; z < n; z += 5) for (int x = 1; x < n; x += 5) {
            int i = z * n + x;
            kinds[i] = Kind.BLOCKED;
            heights[i] = 71;
            hard.set(i);
        }
        return TerrainSurface.build(n, n, -50, 10, kinds, heights, hard);
    }

    @Test void defaultPolicyIsPreservedAndExplicitOpeningRangeIsValidated() {
        var map = forest();
        var normal = BattlefieldPlanner.plan(map, 6, new BitSet()).orElseThrow();
        assertEquals(normal, BattlefieldPlanner.plan(map, 6, new BitSet(), 14, 30, 20.0).orElseThrow());
        assertThrows(IllegalArgumentException.class, () -> BattlefieldPlanner.plan(map, 6, new BitSet(), -1, 30, 20));
        assertThrows(IllegalArgumentException.class, () -> BattlefieldPlanner.plan(map, 6, new BitSet(), 30, 20, 20));
        assertThrows(IllegalArgumentException.class, () -> BattlefieldPlanner.plan(map, 6, new BitSet(), 14, 30, Double.NaN));
    }
}
