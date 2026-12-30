package com.example.tacztactical.core.terrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

/**
 * Deterministic A* on the tactical terrain layer. Dry ground costs 1, water costs
 * {@link TerrainMap#WATER_STEP_COST}, and HAZARD / CLIFF / BLOCKED are never entered. The router
 * first chooses dry connectivity, then minimizes weighted travel cost within that constraint.
 * Diagonal moves cannot cut either side of a corner or skip a steep edge.
 */
public final class TerrainRouter {
    private static final double SQRT2 = Math.sqrt(2.0);
    private TerrainRouter() {}

    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    // Primitive scratch only: no routes, members or terrain retained between searches. Larger
    // than the largest runtime survey (127 x 127) is supported but not pinned on a worker.
    private static final ThreadLocal<Scratch> LOCAL = new ThreadLocal<>();
    private static final int MAX_RETAINED_CELLS = 16_384;

    private static final class Scratch {
        final double[] g, f;
        final int[] came, mark, heap, position;
        int epoch, size;

        Scratch(int n) {
            g = new double[n];
            f = new double[n];
            came = new int[n];
            mark = new int[n];
            heap = new int[n];
            position = new int[n];
        }

        static Scratch begin(int n) {
            Scratch s = LOCAL.get();
            if (s == null || s.g.length < n) {
                s = new Scratch(n);
                if (n <= MAX_RETAINED_CELLS) LOCAL.set(s);
            }
            // +epoch = open, -epoch = closed. All other values denote untouched cells.
            if (++s.epoch <= 0) {
                Arrays.fill(s.mark, 0);
                s.epoch = 1;
            }
            s.size = 0;
            return s;
        }

        // A single open entry per cell. All keys are finite, non-negative costs.
        private boolean before(int a, int b) {
            if (f[a] != f[b]) return f[a] < f[b];
            if (g[a] != g[b]) return g[a] > g[b];
            return a < b;
        }

        private void put(int at, int cell) {
            heap[at] = cell;
            position[cell] = at;
        }

        void offer(int cell, double cost, double estimate) {
            boolean known = mark[cell] == epoch;
            int at = known ? position[cell] : size++;
            mark[cell] = epoch;
            g[cell] = cost;
            // A smaller g can round to the same f, in which case the descending g tie-break
            // makes this key *worse*. Blind decrease-key would violate heap ordering.
            if (known && estimate == f[cell]) {
                sink(at, cell);
                return;
            }
            f[cell] = estimate;
            while (at > 0) {
                int parent = (at - 1) >>> 1;
                if (!before(cell, heap[parent])) break;
                put(at, heap[parent]);
                at = parent;
            }
            put(at, cell);
        }

        int poll() {
            int cell = heap[0];
            mark[cell] = -epoch;
            if (--size > 0) sink(0, heap[size]);
            return cell;
        }

        private void sink(int at, int cell) {
            while (at < (size >>> 1)) {
                int child = at * 2 + 1;
                if (child + 1 < size && before(heap[child + 1], heap[child])) child++;
                if (!before(heap[child], cell)) break;
                put(at, heap[child]);
                at = child;
            }
            put(at, cell);
        }
    }

    public static Optional<TerrainRoute> find(TerrainMap map, int startX, int startZ, int goalX, int goalZ) {
        return route(map, startX, startZ, goalX, goalZ, false);
    }

    /** As find, but for an unreachable in-map goal return the closest reachable improvement. */
    public static Optional<TerrainRoute> findPartial(TerrainMap map, int startX, int startZ, int goalX, int goalZ) {
        return route(map, startX, startZ, goalX, goalZ, true);
    }

    private static Optional<TerrainRoute> route(TerrainMap map, int startX, int startZ, int goalX, int goalZ,
                                                boolean partial) {
        if (!map.walkable(startX, startZ) || !map.inside(goalX, goalZ)
                || !partial && !map.walkable(goalX, goalZ)) return Optional.empty();
        int start = map.index(startX, startZ), goal = map.index(goalX, goalZ);
        if (map.dryConnected(start, goal)) {
            int dx = Math.abs(startX - goalX), dz = Math.abs(startZ - goalZ);
            if (dx == 0 || dz == 0 || dx == dz) {
                var direct = dryLine(map, startX, startZ, goalX, goalZ, Math.max(dx, dz));
                if (direct != null) return Optional.of(direct);
            }
            return search(map, startX, startZ, goalX, goalZ, true, Nearest.EXACT);
        }
        // All weighted fallbacks use the same target resolution, including dry banks
        // separated by a river. Never substitute a merely closer cell for a reachable goal.
        boolean connected = map.walkConnected(start, goal);
        if (!connected && !partial) return Optional.empty();
        Nearest nearest = partial ? nearestImprovement(map, start, goalX, goalZ, connected) : Nearest.EXACT;
        if (nearest == null) return Optional.empty();
        if (connected && (!map.ground(startX, startZ) || !map.ground(goalX, goalZ))) {
            // A wet endpoint is compulsory, not a licence to cut across an unrelated pool.
            var dry = search(map, startX, startZ, goalX, goalZ, true, Nearest.EXACT);
            if (dry.isPresent()) return dry;
        }
        return search(map, startX, startZ, goalX, goalZ, false, nearest);
    }

    private record Nearest(double distance, int count) {
        static final Nearest EXACT = new Nearest(0, 1);
    }

    private static Nearest nearestImprovement(TerrainMap map, int start, int gx, int gz, boolean connected) {
        if (connected) return Nearest.EXACT; // distance zero, unique, no component scan needed
        int w = map.width();
        double initial = heuristic(start % w, start / w, gx, gz), best = initial;
        int count = 0;
        for (int i = 0; i < map.cellCount(); i++) {
            if (!map.walkConnected(start, i)) continue;
            double d = heuristic(i % w, i / w, gx, gz);
            if (d < best) {
                best = d;
                count = 1;
            } else if (d == best) count++;
        }
        return best < initial ? new Nearest(best, count) : null;
    }

    private static Optional<TerrainRoute> search(TerrainMap map, int startX, int startZ, int goalX, int goalZ,
                                                 boolean dry, Nearest nearest) {
        int start = map.index(startX, startZ), goal = map.index(goalX, goalZ);
        Scratch s = Scratch.begin(map.cellCount());
        double[] g = s.g;
        int[] came = s.came, mark = s.mark;
        int epoch = s.epoch;
        int closest = -1, left = nearest.count;
        s.offer(start, 0, heuristic(startX, startZ, goalX, goalZ));
        while (s.size > 0) {
            int current = s.poll();
            if (current == goal) return Optional.of(reconstruct(map, came, g, start, goal));
            int cx = current % map.width(), cz = current / map.width();
            double cost = g[current];
            // Keep the original goal heuristic (and therefore the original path tie-breaks).
            // Stop only after every equally close candidate has its final cost.
            if (nearest.distance > 0 && heuristic(cx, cz, goalX, goalZ) == nearest.distance) {
                if (closest < 0 || cost < g[closest] || cost == g[closest] && current < closest) closest = current;
                if (--left == 0) return Optional.of(reconstruct(map, came, g, start, closest));
            }
            for (int d = 0; d < 8; d++) {
                int nx = cx + DX[d], nz = cz + DZ[d];
                if (!canStep(map, cx, cz, nx, nz)) continue;
                int ni = map.index(nx, nz);
                if (mark[ni] == -epoch || dry && ni != goal && !map.ground(nx, nz)) continue;
                if (d >= 4 && !clearCorner(map, cx, cz, nx, nz, dry)) continue;
                double step = map.kindAt(ni).stepCost * (d >= 4 ? SQRT2 : 1.0);
                double ng = cost + step;
                if (mark[ni] != epoch || ng < g[ni]) {
                    came[ni] = current;
                    s.offer(ni, ng, ng + heuristic(nx, nz, goalX, goalZ));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean canStep(TerrainMap map, int x, int z, int nx, int nz) {
        if (!map.walkable(nx, nz)) return false;
        return Math.abs((long) map.height(nx, nz) - map.height(x, z)) <= 1;
    }

    private static boolean clearCorner(TerrainMap map, int x, int z, int nx, int nz, boolean dry) {
        return canStep(map, x, z, nx, z) && canStep(map, x, z, x, nz)
                && canStep(map, nx, nz, nx, z) && canStep(map, nx, nz, x, nz)
                && (!(dry || map.ground(x, z) && map.ground(nx, nz))
                    || map.ground(nx, z) && map.ground(x, nz));
    }

    // Only axes and perfect diagonals have a unique sequence attaining the octile lower
    // bound. Validate every edge first, then emit every step, including the occupied start.
    private static TerrainRoute dryLine(TerrainMap map, int sx, int sz, int gx, int gz, int length) {
        int dx = Integer.compare(gx, sx), dz = Integer.compare(gz, sz);
        boolean diagonal = dx != 0 && dz != 0;
        double cost = 0;
        for (int k = 0, x = sx, z = sz; k < length; k++, x += dx, z += dz) {
            int nx = x + dx, nz = z + dz;
            if (!map.ground(nx, nz) || !canStep(map, x, z, nx, nz)
                    || diagonal && !clearCorner(map, x, z, nx, nz, true)) return null;
            cost += diagonal ? SQRT2 : 1;
        }
        var steps = new ArrayList<TerrainRoute.Step>(length + 1);
        for (int k = 0, x = sx, z = sz; k <= length; k++, x += dx, z += dz) {
            steps.add(new TerrainRoute.Step(x, z, map.height(x, z), TerrainMap.Kind.GROUND));
        }
        return new TerrainRoute(steps, cost, heuristic(sx, sz, gx, gz), 0);
    }

    private static double heuristic(int x, int z, int gx, int gz) {
        int dx = Math.abs(gx - x), dz = Math.abs(gz - z);
        return (dx + dz) + (SQRT2 - 2.0) * Math.min(dx, dz);
    }

    private static TerrainRoute reconstruct(TerrainMap map, int[] came, double[] g, int start, int goal) {
        var steps = new ArrayList<TerrainRoute.Step>();
        int wet = 0;
        for (int i = goal; i >= 0; i = came[i]) {
            int x = i % map.width(), z = i / map.width();
            TerrainMap.Kind kind = map.kindAt(i);
            if (i != start && kind == TerrainMap.Kind.WATER) wet++;
            steps.add(new TerrainRoute.Step(x, z, map.heightAt(i), kind));
            if (i == start) break;
        }
        Collections.reverse(steps);
        int sx = steps.getFirst().x(), sz = steps.getFirst().z();
        int gx = steps.getLast().x(), gz = steps.getLast().z();
        return new TerrainRoute(steps, g[goal], heuristic(sx, sz, gx, gz), wet);
    }
}
