package com.example.tacztactical.core.terrain;

import java.util.Arrays;
import java.util.BitSet;
import java.util.OptionalInt;

/**
 * Coarse block-resolution tactical terrain layer. Coordinates are world block columns for the
 * runtime survey, while the pure model itself only depends on these local indices.
 *
 * <p>The layer is deliberately an overlay, not a duplicate world: it records what the squad
 * judges navigable, what slows it down and how much hard cover surrounds a stance. Dynamic
 * threats (primed TNT, moving mobs, opened doors) remain the responsibility of the live sensors.</p>
 */
public final class TerrainMap {
    public static final double WATER_STEP_COST = 7.0;
    public static final double WATER_MOBILITY = 0.25;
    public static final int MAX_COVER = 100;

    /** WATER is walkable but several times as expensive as dry ground; HAZARD/CLIFF/BLOCKED are hard vetoes. */
    public enum Kind {
        GROUND(1.0, true, 1.0),
        WATER(WATER_STEP_COST, true, WATER_MOBILITY),
        HAZARD(0.0, false, 0.0),
        CLIFF(0.0, false, 0.0),
        BLOCKED(0.0, false, 0.0);

        public final double stepCost;
        public final boolean walkable;
        public final double scoutingMobility;

        Kind(double stepCost, boolean walkable, double scoutingMobility) {
            this.stepCost = stepCost;
            this.walkable = walkable;
            this.scoutingMobility = scoutingMobility;
        }
    }

    public record Summary(int ground, int water, int hazard, int cliff, int blocked, double meanCover) {
        public int total() { return ground + water + hazard + cliff + blocked; }
    }

    private final int width, depth, originX, originZ;
    private final Kind[] kinds;
    private final int[] heights, cover, dryRegion;
    private volatile int[] walkRegion;
    private final BitSet hardObstacles;

    public TerrainMap(int width, int depth, int originX, int originZ, Kind[] kinds, int[] heights, int[] cover) {
        this(width, depth, originX, originZ, kinds, heights, cover, null);
    }

    /** In synthetic maps BLOCKED means wall unless a more precise obstacle mask is supplied. */
    public TerrainMap(int width, int depth, int originX, int originZ, Kind[] kinds, int[] heights, int[] cover,
                      BitSet obstacles) {
        if (width < 1 || depth < 1) throw new IllegalArgumentException("Terrain map must be non-empty");
        int n = Math.multiplyExact(width, depth);
        if (kinds == null || heights == null || cover == null || kinds.length != n || heights.length != n || cover.length != n) {
            throw new IllegalArgumentException("Terrain layers must all match width * depth");
        }
        this.width = width;
        this.depth = depth;
        this.originX = originX;
        this.originZ = originZ;
        this.kinds = Arrays.copyOf(kinds, n);
        this.heights = Arrays.copyOf(heights, n);
        this.cover = Arrays.copyOf(cover, n);
        this.hardObstacles = obstacles == null ? new BitSet(n) : (BitSet) obstacles.clone();
        boolean water = false;
        for (int i = 0; i < n; i++) {
            if (this.kinds[i] == null) throw new IllegalArgumentException("Missing terrain kind");
            water |= this.kinds[i] == Kind.WATER;
            if (this.cover[i] < 0 || this.cover[i] > MAX_COVER) throw new IllegalArgumentException("Cover must be in [0,100]");
            if (obstacles == null && this.kinds[i] == Kind.BLOCKED) hardObstacles.set(i);
        }
        dryRegion = labelRegions(false);
        if (!water) walkRegion = dryRegion;
    }

    public int width() { return width; }
    public int depth() { return depth; }
    public int originX() { return originX; }
    public int originZ() { return originZ; }
    public int cellCount() { return kinds.length; }
    public int index(int x, int z) {
        if (x < 0 || x >= width || z < 0 || z >= depth) throw new IndexOutOfBoundsException(x + "," + z);
        return z * width + x;
    }
    public boolean inside(int x, int z) { return x >= 0 && z >= 0 && x < width && z < depth; }
    public Kind kind(int x, int z) { return kinds[index(x, z)]; }
    public Kind kindAt(int i) { return kinds[i]; }
    public int height(int x, int z) { return heights[index(x, z)]; }
    public int heightAt(int i) { return heights[i]; }
    public int cover(int x, int z) { return cover[index(x, z)]; }
    public int coverAt(int i) { return cover[i]; }
    public boolean walkable(int x, int z) { return inside(x, z) && kinds[index(x, z)].walkable; }
    public boolean ground(int x, int z) { return inside(x, z) && kinds[index(x, z)] == Kind.GROUND; }
    public boolean hardObstacleAt(int i) { return kinds[i] == Kind.BLOCKED && hardObstacles.get(i); }

    /** Shared by planning and routing. A legal dry diagonal also has two legal cardinal paths. */
    public boolean dryConnected(int a, int b) { return dryRegion[a] != 0 && dryRegion[a] == dryRegion[b]; }

    // Legal diagonals have cardinal alternatives even when wet. Compute the extra labels
    // only on the first dry-disconnected request; publish the complete result to all readers.
    boolean walkConnected(int a, int b) {
        int[] labels = walkRegion;
        if (labels == null) labels = initWalkRegions();
        return labels[a] != 0 && labels[a] == labels[b];
    }

    private synchronized int[] initWalkRegions() {
        if (walkRegion == null) walkRegion = labelRegions(true);
        return walkRegion;
    }

    private int[] labelRegions(boolean includeWater) {
        int[] labels = new int[kinds.length], queue = new int[kinds.length];
        int next = 0;
        for (int root = 0; root < kinds.length; root++) {
            if (labels[root] != 0 || !(includeWater ? kinds[root].walkable : kinds[root] == Kind.GROUND)) continue;
            labels[root] = ++next;
            queue[0] = root;
            int end = 1;
            for (int head = 0; head < end; head++) {
                int i = queue[head], x = i % width, z = i / width;
                for (int d = 0; d < 4; d++) {
                    int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                    int nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (!(includeWater ? walkable(nx, nz) : ground(nx, nz))) continue;
                    int j = index(nx, nz);
                    if (labels[j] == 0 && Math.abs((long) heights[i] - heights[j]) <= 1) {
                        labels[j] = next;
                        queue[end++] = j;
                    }
                }
            }
        }
        return labels;
    }

    /** Closest walkable cell to a local cell, preferring GROUND over WATER and smaller height changes. */
    public OptionalInt nearestWalkable(int x, int z, int radius, int referenceHeight, int maxHeightDelta) {
        int best = -1;
        double bestCost = Double.MAX_VALUE;
        for (int dz = -radius; dz <= radius; dz++) for (int dx = -radius; dx <= radius; dx++) {
            int nx = x + dx, nz = z + dz;
            if (!inside(nx, nz)) continue;
            int i = index(nx, nz);
            Kind k = kinds[i];
            long delta = Math.abs((long) heights[i] - referenceHeight);
            if (!k.walkable || delta > maxHeightDelta) continue;
            double cost = Math.hypot(dx, dz) + delta * 0.5 + (k == Kind.WATER ? 0.75 : 0);
            if (cost < bestCost) {
                bestCost = cost;
                best = i;
            }
        }
        return best < 0 ? OptionalInt.empty() : OptionalInt.of(best);
    }

    public Summary summary() {
        int ground = 0, water = 0, hazard = 0, cliff = 0, blocked = 0;
        long coverSum = 0;
        for (int i = 0; i < kinds.length; i++) {
            switch (kinds[i]) {
                case GROUND -> { ground++; coverSum += cover[i]; }
                case WATER -> water++;
                case HAZARD -> hazard++;
                case CLIFF -> cliff++;
                case BLOCKED -> blocked++;
            }
        }
        return new Summary(ground, water, hazard, cliff, blocked, ground == 0 ? 0 : (double) coverSum / ground);
    }

    /** Row-major north-to-south picture, for operator inspection and archived evidence. */
    public String ascii() {
        var out = new StringBuilder(width * depth + depth);
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                int i = index(x, z);
                out.append(switch (kinds[i]) {
                    case GROUND -> cover[i] >= 67 ? '+' : cover[i] >= 34 ? ':' : '.';
                    case WATER -> '~';
                    case HAZARD -> '!';
                    case CLIFF -> '^';
                    case BLOCKED -> '#';
                });
            }
            out.append('\n');
        }
        return out.toString();
    }
}
