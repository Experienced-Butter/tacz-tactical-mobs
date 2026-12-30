package com.example.tacztactical.core.terrain;

import com.example.tacztactical.core.terrain.TerrainMap.Kind;
import org.junit.jupiter.api.Test;

import java.util.BitSet;

import static com.example.tacztactical.core.terrain.TerrainMap.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class TerrainMapTest {
    @Test void immutableLayersSummaryAndAsciiUseOnlyGroundForMeanCover() {
        Kind[] kinds = {GROUND, GROUND, GROUND, WATER, HAZARD, CLIFF, BLOCKED, WATER};
        int[] cover = {0, 34, 68, 100, 100, 100, 100, 100};
        int[] heights = new int[8];
        var map = new TerrainMap(4, 2, -120, -30, kinds, heights, cover);
        kinds[0] = HAZARD;
        cover[1] = 0;
        heights[2] = 4;
        assertEquals(".:+~\n!^#~\n", map.ascii());
        assertEquals(new TerrainMap.Summary(3, 2, 1, 1, 1, 34), map.summary());
        assertEquals(8, map.summary().total());
        assertEquals(0, map.height(2, 0));
        assertEquals(6, map.index(2, 1));
        assertFalse(map.walkable(-1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> map.kind(4, 0));
    }

    @Test void nearestWalkableRespectsHeightAndPrefersEqualDistanceDryGround() {
        var map = new TerrainMap(3, 1, 0, 0, new Kind[]{WATER, HAZARD, GROUND}, new int[]{1, 0, 1}, new int[3]);
        assertEquals(2, map.nearestWalkable(1, 0, 1, 1, 0).orElseThrow());
        assertTrue(map.nearestWalkable(1, 0, 1, 3, 1).isEmpty());
        assertTrue(map.nearestWalkable(1, 0, 0, 1, 5).isEmpty());
    }

    @Test void discontinuitiesBlockBothLipsButNotTheNextSafeCell() {
        var map = TerrainSurface.build(6, 1, 0, 0, new Kind[]{GROUND, GROUND, GROUND, GROUND, GROUND, WATER},
                new int[]{60, 60, 62, 62, 62, 59}, new BitSet());
        assertEquals(GROUND, map.kindAt(0));
        assertEquals(CLIFF, map.kindAt(1));
        assertEquals(CLIFF, map.kindAt(2));
        assertEquals(GROUND, map.kindAt(3));
        assertEquals(CLIFF, map.kindAt(4));
        assertEquals(WATER, map.kindAt(5));
    }

    @Test void wallAndTrunkProvideCoverButLowCanopyNeverDoes() {
        var hard = new BitSet();
        hard.set(4);
        var map = TerrainSurface.build(8, 1, 0, 0,
                new Kind[]{GROUND, GROUND, GROUND, GROUND, BLOCKED, GROUND, BLOCKED, GROUND},
                new int[]{64, 67, 64, 64, 68, 64, 68, 64}, hard);
        hard.clear();
        assertEquals(BLOCKED, map.kindAt(1));
        assertTrue(map.hardObstacleAt(1));
        assertTrue(map.hardObstacleAt(4));
        assertFalse(map.hardObstacleAt(6));
        assertEquals(25, map.coverAt(2));
        assertEquals(0, map.coverAt(7));
        assertEquals(0, map.summary().cliff());
    }
}
