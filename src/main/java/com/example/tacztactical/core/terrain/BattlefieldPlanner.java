package com.example.tacztactical.core.terrain;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Chooses two opposing natural-terrain stances from a surveyed terrain overlay.
 *
 * <p>This is intentionally not the old "open firing lane" formation: trees, ridges and small
 * terraces between the stances are desirable because they break line of sight. Both teams must
 * still get a compact, safe set of footing cells in reachable dry ground with some nearby natural
 * cover. Lava, steep drops and water margins are hard rejections for a stance; the planner also
 * penalises wet corridors and vetoes hot or steep axes. The score is deterministic.</p>
 */
public final class BattlefieldPlanner {
    public static final int MIN_SEPARATION = 14;
    public static final int MAX_SEPARATION = 30;
    public static final int SITE_RADIUS = 4;
    public static final int MAX_SITE_HEIGHT_SPREAD = 3;
    public static final int MAX_ANCHOR_HEIGHT_DIFFERENCE = 4;
    public static final double MIN_COVER = 0.06;
    public static final double MAX_COVER_GAP = 0.25;
    private static final int CANDIDATE_SITES = 220;
    private record Offset(int x, int z) {}
    private static final List<Offset> OFFSETS = offsets();

    public record Position(int x, int z, int height, int cover) {}

    public record Deployment(List<Position> red, List<Position> blue, double score, double coverRed,
                             double coverBlue, int blockedOnAxis, int ridgeOnAxis, int waterOnAxis,
                             int heightRangeRed, int heightRangeBlue, int elevationDifference,
                             double separation) {
        public Deployment {
            red = List.copyOf(red);
            blue = List.copyOf(blue);
        }

        /** Trees/trunks plus terrain ridges that break a straight ground-level firing line. */
        public int terrainOnAxis() { return blockedOnAxis + ridgeOnAxis; }
    }

    private record Site(int x, int z, int height, List<Position> positions, double cover, int range,
                        double localScore) {}
    private record Axis(int blocked, int ridges, int water, int hazard, int cliffs) {}

    private BattlefieldPlanner() {}

    public static Optional<Deployment> plan(TerrainMap map, int teamSize) {
        return plan(map, teamSize, new BitSet());
    }

    /**
     * @param excluded cells unavailable to a stance (for example, occupied by online players).
     *                 Excluded cells still act as terrain/obstacles for sight-line evaluation.
     */
    public static Optional<Deployment> plan(TerrainMap map, int teamSize, BitSet excluded) {
        return plan(map, teamSize, excluded, MIN_SEPARATION, MAX_SEPARATION, 20.0);
    }

    /**
     * Explicit opening-distance range for controlled encounters. The default plan keeps its
     * historical 14..30 / preferred-20 policy; arena tests can ask for a wider spawn opening
     * without changing natural or existing planning.
     */
    public static Optional<Deployment> plan(TerrainMap map, int teamSize, BitSet excluded,
                                            int minimumSeparation, int maximumSeparation, double preferredSeparation) {
        if (map == null || teamSize < 1 || teamSize > 16) throw new IllegalArgumentException("teamSize must be in [1,16]");
        if (minimumSeparation < 0 || maximumSeparation < minimumSeparation || !Double.isFinite(preferredSeparation))
            throw new IllegalArgumentException("invalid opening separation range");
        if (map.width() < 2 * (SITE_RADIUS + 1) || map.depth() < 2 * (SITE_RADIUS + 1)) return Optional.empty();
        int centerX = map.width() / 2, centerZ = map.depth() / 2;
        int anchorRadius = Math.max(0, Math.min(map.width(), map.depth()) / 2 - SITE_RADIUS - 2);
        long radiusSquared = (long) anchorRadius * anchorRadius;
        var safe = new BitSet(map.cellCount());
        for (int z = 2; z < map.depth() - 2; z++) for (int x = 2; x < map.width() - 2; x++) {
            if (safeFooting(map, x, z, excluded)) safe.set(map.index(x, z));
        }
        var candidates = new ArrayList<Site>();
        for (int z = SITE_RADIUS + 1; z < map.depth() - SITE_RADIUS - 1; z++) {
            for (int x = SITE_RADIUS + 1; x < map.width() - SITE_RADIUS - 1; x++) {
                long dx = x - centerX, dz = z - centerZ;
                if (dx * dx + dz * dz > radiusSquared || map.kind(x, z) != TerrainMap.Kind.GROUND) continue;
                Site site = buildSite(map, x, z, teamSize, safe);
                if (site != null && site.cover >= MIN_COVER) candidates.add(site);
            }
        }
        candidates.sort(Comparator.comparingDouble(Site::localScore).reversed()
                .thenComparingInt(Site::x).thenComparingInt(Site::z));
        // Keep spatial diversity instead of letting a single dense patch consume the pair budget.
        var sites = new ArrayList<Site>();
        var occupied = new BitSet(map.cellCount());
        for (Site candidate : candidates) {
            int tile = map.index(candidate.x / 4, candidate.z / 4);
            if (!occupied.get(tile)) {
                sites.add(candidate);
                occupied.set(tile);
                if (sites.size() == CANDIDATE_SITES) break;
            }
        }
        if (sites.size() < CANDIDATE_SITES) {
            for (Site candidate : candidates) {
                if (!sites.contains(candidate)) sites.add(candidate);
                if (sites.size() == CANDIDATE_SITES) break;
            }
        }

        Deployment best = null;
        for (int i = 0; i < sites.size(); i++) {
            Site a = sites.get(i);
            for (int j = i + 1; j < sites.size(); j++) {
                Site b = sites.get(j);
                double separation = Math.hypot(a.x - b.x, a.z - b.z);
                if (separation < minimumSeparation || separation > maximumSeparation) continue;
                int elevation = Math.abs(a.height - b.height);
                if (elevation > MAX_ANCHOR_HEIGHT_DIFFERENCE) continue;
                if (tooClose(a.positions, b.positions, 6.0)) continue;
                if (Math.abs(a.cover - b.cover) > MAX_COVER_GAP) continue;
                if (!map.dryConnected(map.index(a.x, a.z), map.index(b.x, b.z))) continue;
                Axis axis = axis(map, a, b);
                // Never deliberately place a duel across lava or a ravine. Trees/ridges are good.
                if (axis.hazard > 0 || axis.cliffs > 0) continue;
                int shelter = axis.blocked + axis.ridges;
                double terrain = Math.max(a.range, b.range) + Math.min(2, shelter) * 0.5;
                // Requiring a real terrain feature rejects a featureless flat platform.
                if (shelter == 0) continue;
                double score = 3.0 * (a.cover + b.cover)
                        + 1.6 * Math.min(1.0, shelter / 3.0)
                        + 0.45 * Math.min(1.0, terrain / 3.0)
                        - 1.2 * Math.abs(a.cover - b.cover)
                        - 0.35 * elevation
                        - 0.08 * axis.water
                        - 0.05 * Math.abs(separation - preferredSeparation)
                        - 0.02 * Math.hypot((a.x + b.x) * 0.5 - centerX, (a.z + b.z) * 0.5 - centerZ);
                if (best == null || score > best.score() + 1e-9) {
                    best = new Deployment(a.positions, b.positions, score, a.cover, b.cover,
                            axis.blocked, axis.ridges, axis.water, a.range, b.range, elevation, separation);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean tooClose(List<Position> a, List<Position> b, double minimum) {
        double sq = minimum * minimum;
        for (Position p : a) for (Position q : b) {
            int dx = p.x - q.x, dz = p.z - q.z;
            if (dx * dx + dz * dz < sq) return true;
        }
        return false;
    }

    private static List<Offset> offsets() {
        var offsets = new ArrayList<Offset>();
        for (int dz = -SITE_RADIUS; dz <= SITE_RADIUS; dz++) for (int dx = -SITE_RADIUS; dx <= SITE_RADIUS; dx++) {
            offsets.add(new Offset(dx, dz));
        }
        offsets.sort(Comparator.comparingInt((Offset o) -> o.x * o.x + o.z * o.z)
                .thenComparingInt(Offset::x).thenComparingInt(Offset::z));
        return List.copyOf(offsets);
    }

    private static Site buildSite(TerrainMap map, int ax, int az, int teamSize, BitSet safe) {
        int anchor = map.index(ax, az);
        if (!safe.get(anchor)) return null;
        int baseHeight = map.heightAt(anchor);
        var selected = new ArrayList<Position>();
        int minH = baseHeight, maxH = baseHeight, coverSum = 0;
        for (Offset offset : OFFSETS) {
            int x = ax + offset.x, z = az + offset.z, cell = map.index(x, z);
            if (!safe.get(cell) || !map.dryConnected(anchor, cell)) continue;
            boolean spaced = true;
            for (Position p : selected) {
                int dx = p.x - x, dz = p.z - z;
                if (dx * dx + dz * dz < 4) { spaced = false; break; }
            }
            if (!spaced) continue;
            int h = map.heightAt(cell);
            int nextMin = Math.min(minH, h), nextMax = Math.max(maxH, h);
            if (nextMax - nextMin > MAX_SITE_HEIGHT_SPREAD) continue;
            selected.add(new Position(x, z, h, map.coverAt(cell)));
            coverSum += map.coverAt(cell);
            minH = nextMin;
            maxH = nextMax;
            if (selected.size() == teamSize) break;
        }
        if (selected.size() < teamSize) return null;
        double cover = (double) coverSum / (teamSize * TerrainMap.MAX_COVER);
        int range = maxH - minH;
        return new Site(ax, az, baseHeight, List.copyOf(selected), cover, range, cover * 2.0 + range * 0.25);
    }

    /** Stance foot cells stay clear of hot/steep cells and do not stand in or immediately beside water. */
    private static boolean safeFooting(TerrainMap map, int x, int z, BitSet excluded) {
        if (map.kind(x, z) != TerrainMap.Kind.GROUND || excluded.get(map.index(x, z))) return false;
        for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            int nx = x + dx, nz = z + dz;
            if (!map.inside(nx, nz)) return false; // no stances at the map edge
            TerrainMap.Kind k = map.kind(nx, nz);
            int chebyshev = Math.max(Math.abs(dx), Math.abs(dz));
            if ((k == TerrainMap.Kind.HAZARD || k == TerrainMap.Kind.CLIFF) && chebyshev <= 2) return false;
            if (k == TerrainMap.Kind.WATER && chebyshev <= 1) return false;
        }
        return true;
    }

    private static Axis axis(TerrainMap map, Site a, Site b) {
        int dx = b.x - a.x, dz = b.z - a.z;
        double length = Math.hypot(dx, dz);
        int samples = Math.max(1, (int) Math.ceil(length * 2.0));
        int blocked = 0, ridges = 0, water = 0, hazard = 0, cliffs = 0;
        int previous = -1;
        for (int i = 0; i <= samples; i++) {
            double t = (double) i / samples;
            int x = (int) Math.round(a.x + dx * t), z = (int) Math.round(a.z + dz * t);
            if (!map.inside(x, z)) continue;
            int idx = map.index(x, z);
            if (idx == previous) continue;
            previous = idx;
            TerrainMap.Kind k = map.kindAt(idx);
            switch (k) {
                case BLOCKED -> { if (map.hardObstacleAt(idx)) blocked++; }
                case WATER -> water++;
                case HAZARD -> hazard++;
                case CLIFF -> cliffs++;
                case GROUND -> {
                    // A one-block lip can mask lower torsos without blocking an eye-level ray.
                    double along = ((x - a.x) * dx + (z - a.z) * dz) / (double) (dx * dx + dz * dz);
                    double sightHeight = a.height + (b.height - a.height) * along;
                    if (map.heightAt(idx) >= sightHeight + 0.75) ridges++;
                }
            }
        }
        return new Axis(blocked, ridges, water, hazard, cliffs);
    }
}
