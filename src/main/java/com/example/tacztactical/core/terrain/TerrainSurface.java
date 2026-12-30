package com.example.tacztactical.core.terrain;

import com.example.tacztactical.core.terrain.TerrainMap.Kind;

import java.util.BitSet;

/** Pure second pass over column samples. Non-solid obstructions (e.g. canopy) are not hard cover. */
public final class TerrainSurface {
    private TerrainSurface() {}

    public static TerrainMap build(int width, int depth, int originX, int originZ, Kind[] raw, int[] heights,
                                   BitSet hardColumns) {
        if (width < 1 || depth < 1 || Math.multiplyExact(width, depth) != raw.length || raw.length != heights.length)
            throw new IllegalArgumentException("Mismatched surface layers");
        Kind[] columns = raw.clone();
        BitSet hard = (BitSet) hardColumns.clone();
        for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) {
            int i = z * width + x;
            if (raw[i] != Kind.GROUND) continue;
            // A single column raised above BOTH opposite neighbours is a wall, not a ravine.
            if (x > 0 && x + 1 < width && wall(raw, heights, i, 1)
                    || z > 0 && z + 1 < depth && wall(raw, heights, i, width)) {
                columns[i] = Kind.BLOCKED;
                hard.set(i);
            }
        }
        Kind[] kinds = columns.clone();
        int[] cover = new int[raw.length];
        for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) {
            int i = z * width + x;
            if (columns[i] != Kind.GROUND) continue;
            int directions = 0;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) continue;
                for (int d = 1; d <= 2; d++) {
                    int nx = x + d * dx, nz = z + d * dz;
                    if (nx < 0 || nz < 0 || nx >= width || nz >= depth) break;
                    int j = nz * width + nx;
                    long rise = (long) heights[j] - heights[i];
                    if (d == 1 && columns[j].walkable && Math.abs(rise) >= 2) kinds[i] = Kind.CLIFF;
                    if (columns[j] == Kind.BLOCKED && hard.get(j) && rise > 0
                            || columns[j] == Kind.GROUND && rise > 0) {
                        directions++;
                        break;
                    }
                }
            }
            if (kinds[i] == Kind.GROUND) cover[i] = (directions * TerrainMap.MAX_COVER + 4) / 8;
        }
        return new TerrainMap(width, depth, originX, originZ, kinds, heights, cover, hard);
    }

    private static boolean wall(Kind[] raw, int[] h, int i, int stride) {
        int a = i - stride, b = i + stride;
        return raw[a] == Kind.GROUND && raw[b] == Kind.GROUND && Math.abs((long) h[a] - h[b]) <= 1
                && (long) h[i] - Math.max(h[a], h[b]) >= 2;
    }
}
