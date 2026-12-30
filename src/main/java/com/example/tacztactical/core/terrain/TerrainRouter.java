package com.example.tacztactical.core.terrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.PriorityQueue;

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

    private record Node(double f, double g, int index) {}

    public static Optional<TerrainRoute> find(TerrainMap map, int startX, int startZ, int goalX, int goalZ) {
        return route(map, startX, startZ, goalX, goalZ, false);
    }

    /** As find, but on exhaustion return the closest reachable improvement towards an in-map goal. */
    public static Optional<TerrainRoute> findPartial(TerrainMap map, int startX, int startZ, int goalX, int goalZ) {
        return route(map, startX, startZ, goalX, goalZ, true);
    }

    private static Optional<TerrainRoute> route(TerrainMap map, int startX, int startZ, int goalX, int goalZ,
                                                boolean partial) {
        if (!map.walkable(startX, startZ) || !map.inside(goalX, goalZ)
                || !partial && !map.walkable(goalX, goalZ)) return Optional.empty();
        if (!map.walkable(goalX, goalZ) || map.ground(startX, startZ) && map.ground(goalX, goalZ)) {
            boolean dry = map.dryConnected(map.index(startX, startZ), map.index(goalX, goalZ));
            return search(map, startX, startZ, goalX, goalZ, dry, partial);
        }
        // A wet endpoint is compulsory, not a licence to cut across an unrelated pool.
        return search(map, startX, startZ, goalX, goalZ, true, false)
                .or(() -> search(map, startX, startZ, goalX, goalZ, false, partial));
    }

    private static Optional<TerrainRoute> search(TerrainMap map, int startX, int startZ, int goalX, int goalZ,
                                                 boolean dry, boolean partial) {
        int start = map.index(startX, startZ), goal = map.index(goalX, goalZ);
        int n = map.cellCount();
        double[] g = new double[n];
        Arrays.fill(g, Double.POSITIVE_INFINITY);
        int[] came = new int[n];
        Arrays.fill(came, -1);
        boolean[] closed = new boolean[n];
        var open = new PriorityQueue<Node>((a, b) -> {
            int cmp = Double.compare(a.f, b.f);
            if (cmp == 0) cmp = Double.compare(b.g, a.g);
            return cmp != 0 ? cmp : Integer.compare(a.index, b.index);
        });
        g[start] = 0;
        int closest = start;
        double remaining = heuristic(startX, startZ, goalX, goalZ);
        open.add(new Node(remaining, 0, start));
        while (!open.isEmpty()) {
            Node cur = open.poll();
            if (closed[cur.index] || cur.g != g[cur.index]) continue;
            closed[cur.index] = true;
            if (cur.index == goal) return Optional.of(reconstruct(map, came, g, start, goal));
            int cx = cur.index % map.width(), cz = cur.index / map.width();
            if (partial) {
                double distance = heuristic(cx, cz, goalX, goalZ);
                if (distance < remaining || distance == remaining && (cur.g < g[closest]
                        || cur.g == g[closest] && cur.index < closest)) {
                    closest = cur.index;
                    remaining = distance;
                }
            }
            for (int d = 0; d < 8; d++) {
                int nx = cx + DX[d], nz = cz + DZ[d];
                if (!canStep(map, cx, cz, nx, nz)) continue;
                int ni = map.index(nx, nz);
                if (closed[ni] || dry && ni != goal && !map.ground(nx, nz)) continue;
                if (d >= 4 && (!canStep(map, cx, cz, nx, cz) || !canStep(map, cx, cz, cx, nz)
                        || !canStep(map, nx, nz, nx, cz) || !canStep(map, nx, nz, cx, nz)
                        || (dry || map.ground(cx, cz) && map.ground(nx, nz))
                        && (!map.ground(nx, cz) || !map.ground(cx, nz)))) continue;
                double step = map.kindAt(ni).stepCost * (d >= 4 ? SQRT2 : 1.0);
                double ng = cur.g + step;
                if (ng < g[ni]) {
                    g[ni] = ng;
                    came[ni] = cur.index;
                    open.add(new Node(ng + heuristic(nx, nz, goalX, goalZ), ng, ni));
                }
            }
        }
        return closest == start ? Optional.empty() : Optional.of(reconstruct(map, came, g, start, closest));
    }

    private static boolean canStep(TerrainMap map, int x, int z, int nx, int nz) {
        if (!map.walkable(nx, nz)) return false;
        return Math.abs((long) map.height(nx, nz) - map.height(x, z)) <= 1;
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
