package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.terrain.TerrainMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/** One server-thread snapshot, never retained by an encounter. No chunk tickets or world edits. */
final class CoverField implements Field {
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, 1, -1, 1, -1, 1, -1};
    static final int MAX_TRAVEL = 16;
    private static final byte UNKNOWN = 1, SOFT = 2, HARD = 3;
    private final ServerLevel level;
    private final TerrainMap map;
    private final Long2ByteOpenHashMap voxels = new Long2ByteOpenHashMap();
    private final Map<Foot, Boolean> footing = new HashMap<>();

    CoverField(ServerLevel level, TerrainMap map) {
        this.level = level;
        this.map = map;
    }

    static Vec3 center(Foot f) { return new Vec3(f.x() + .5, f.y(), f.z() + .5); }

    private byte voxel(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        byte value = voxels.get(key);
        if (value != 0) return value;
        BlockPos pos = new BlockPos(x, y, z);
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)) {
            value = UNKNOWN;
        } else {
            var state = level.getBlockState(pos);
            value = !state.isAir() && state.getFluidState().isEmpty() && !state.is(BlockTags.LEAVES)
                    && !state.is(BlockTags.IMPERMEABLE) && state.isSolidRender(level, pos)
                    && state.isCollisionShapeFullBlock(level, pos) ? HARD : SOFT;
        }
        voxels.put(key, value);
        return value;
    }

    @Override public boolean known(int x, int y, int z) { return voxel(x, y, z) != UNKNOWN; }
    @Override public boolean hard(int x, int y, int z) { return voxel(x, y, z) == HARD; }

    @Override public boolean walkable(Foot feet) { return footing.computeIfAbsent(feet, this::dry); }

    private boolean dry(Foot f) {
        // A natural encounter has no arena overlay; the live survey is still mandatory.
        if (map != null) {
            int x = f.x() - map.originX(), z = f.z() - map.originZ();
            if (!map.ground(x, z) || map.height(x, z) != f.y()) return false;
        }
        if (voxel(f.x(), f.y(), f.z()) != SOFT || voxel(f.x(), f.y() + 1, f.z()) != SOFT
                || !level.isPositionEntityTicking(new BlockPos(f.x(), f.y(), f.z()))) return false;
        // Live survey checks floor support, two collision-free cells, fluids, fire and other hazards.
        var live = TerrainSurvey.classify(level, f.x(), f.z());
        return live.kind() == TerrainMap.Kind.GROUND && live.height() == f.y();
    }

    /** Cardinal-only reference metric; allocation uses the eight-way dry graph below. */
    static int[] distances(TerrainMap map, Foot start) {
        return Arrays.stream(dryCosts(map, start, false)).mapToInt(d -> (int) d).toArray();
    }

    private record Node(int index, double cost) {}

    /** One bounded Dijkstra per free member. Both dry shoulders must connect to both endpoints. */
    static double[] dryCosts(TerrainMap map, Foot start, boolean diagonal) {
        double[] dist = new double[map.cellCount()];
        Arrays.fill(dist, -1);
        int sx = start.x() - map.originX(), sz = start.z() - map.originZ();
        if (!map.ground(sx, sz) || Math.abs((long) map.height(sx, sz) - start.y()) > 1) return dist;
        var queue = new PriorityQueue<>(Comparator.comparingDouble(Node::cost));
        int origin = map.index(sx, sz);
        dist[origin] = 0;
        queue.add(new Node(origin, 0));
        while (!queue.isEmpty()) {
            var node = queue.remove();
            int i = node.index(), cx = i % map.width(), cz = i / map.width();
            if (node.cost() != dist[i] || dist[i] + 1 > MAX_TRAVEL) continue;
            for (int d = 0; d < (diagonal ? 8 : 4); d++) {
                int x = cx + DX[d], z = cz + DZ[d];
                if (!map.ground(x, z)) continue;
                int j = map.index(x, z);
                double cost = dist[i] + (d < 4 ? 1 : Math.sqrt(2));
                if (cost > MAX_TRAVEL || dist[j] >= 0 && dist[j] <= cost
                        || Math.abs((long) map.heightAt(i) - map.heightAt(j)) > 1) continue;
                if (d >= 4 && (!shoulder(map, x, cz, i, j) || !shoulder(map, cx, z, i, j))) continue;
                dist[j] = cost;
                queue.add(new Node(j, cost));
            }
        }
        return dist;
    }

    private static boolean shoulder(TerrainMap map, int x, int z, int from, int to) {
        return map.ground(x, z) && Math.abs((long) map.height(x, z) - map.heightAt(from)) <= 1
                && Math.abs((long) map.height(x, z) - map.heightAt(to)) <= 1;
    }

    /** Stable component roots, with large obstacles split into small independently reservable sections. */
    static int[] segments(TerrainMap map) {
        int[] root = new int[map.cellCount()];
        Arrays.fill(root, -1);
        int[] queue = new int[5];
        for (int seed = 0; seed < root.length; seed++) {
            if (root[seed] != -1 || !map.hardObstacleAt(seed)) continue;
            root[seed] = queue[0] = seed;
            int tail = 1;
            for (int head = 0; head < tail; head++) {
                int i = queue[head];
                for (int d = 0; d < 4 && tail < queue.length; d++) {
                    int x = i % map.width() + DX[d], z = i / map.width() + DZ[d];
                    if (!map.inside(x, z)) continue;
                    int j = map.index(x, z);
                    if (root[j] != -1 || !map.hardObstacleAt(j)) continue;
                    root[j] = seed;
                    queue[tail++] = j;
                }
            }
        }
        return root;
    }

    int index(Foot f) { return map.index(f.x() - map.originX(), f.z() - map.originZ()); }

    List<Candidate> candidates(List<Point> threats, double[] nearest, int[] segments, Set<String> reserved) {
        return candidates(threats, nearest, segments, reserved, null);
    }

    private Foot cellFoot(int i) {
        return new Foot(map.originX() + i % map.width(), map.heightAt(i), map.originZ() + i / map.width());
    }

    List<HillBound.Step> slopeSteps(Foot start) {
        if (map == null || !walkable(start)) return List.of();
        var costs = dryCosts(map, start, true);
        var steps = new ArrayList<HillBound.Step>();
        for (int i = 0; i < costs.length; i++) {
            if (costs[i] > 0 && costs[i] <= HillBound.MAX_TRAVEL && map.heightAt(i) != start.y())
                steps.add(new HillBound.Step(cellFoot(i), costs[i]));
        }
        return steps;
    }

    List<Candidate> candidates(List<Point> threats, double[] nearest, int[] segments, Set<String> reserved,
                               Predicate<Foot> preferred) {
        return candidates(threats, nearest, segments, reserved, preferred, null);
    }

    List<Candidate> candidates(List<Point> threats, double[] nearest, int[] segments, Set<String> reserved,
                               Predicate<Foot> preferred, RecoveryScanAudit audit) {
        var cells = new ArrayList<Integer>();
        for (int i = 0; i < nearest.length; i++) {
            if (nearest[i] < 0) continue;
            if (audit != null) audit.dryCell();
            int x = i % map.width(), z = i / map.width();
            for (int d = 0; d < 4; d++) {
                int nx = x + DX[d], nz = z + DZ[d];
                if (map.inside(nx, nz) && segments[map.index(nx, nz)] >= 0
                        && hard(map.originX() + nx, map.heightAt(i) + 1, map.originZ() + nz)) {
                    cells.add(i);
                    break;
                }
            }
        }
        cells.sort(Comparator.comparingDouble(i -> nearest[i]));
        return scan(cells, preferred == null ? null : i -> preferred.test(cellFoot(i)), i -> {
            int x = i % map.width(), z = i / map.width();
            Foot hide = cellFoot(i);
            var face = CoverTactics.assess(this, hide, threats).face().orElse(null);
            if (face == null) {
                if (audit != null) audit.missingFace();
                return null;
            }
            int nx = x + face.dx(), nz = z + face.dz();
            int root = map.inside(nx, nz) ? segments[map.index(nx, nz)] : -1;
            if (root < 0) {
                if (audit != null) audit.invalidSegment();
                return null;
            }
            String id = (map.originX() + root % map.width()) + ":" + (map.originZ() + root / map.width());
            if (reserved.contains(id)) {
                if (audit != null) audit.reservedSegment();
                return null;
            }
            return new Candidate(id, hide);
        }, audit);
    }

    /** Stable priority within the existing budget. Only assessment can produce a hide. */
    static <T> List<T> scan(List<Integer> nearestFirst, IntPredicate preferred, IntFunction<T> assess) {
        return scan(nearestFirst, preferred, assess, null);
    }

    static <T> List<T> scan(List<Integer> nearestFirst, IntPredicate preferred, IntFunction<T> assess,
                            RecoveryScanAudit audit) {
        final int maxChecks = 96, maxHides = 32;
        List<Integer> order = nearestFirst;
        int priority = -1;
        if (preferred != null && nearestFirst.size() > maxHides) {
            order = new ArrayList<>(nearestFirst.size());
            var deferred = new ArrayList<Integer>();
            for (var i : nearestFirst) (preferred.test(i) ? order : deferred).add(i);
            priority = order.size();
            order.addAll(deferred);
        }
        var result = new ArrayList<T>();
        int checks = 0;
        for (int i : order) {
            if (checks >= maxChecks || result.size() >= maxHides) break;
            checks++;
            T hide = assess.apply(i);
            if (hide != null) result.add(hide);
        }
        if (audit != null) audit.scanned(order.size(), priority, checks, result.size(),
                checks == maxChecks, result.size() == maxHides);
        return result;
    }
}
