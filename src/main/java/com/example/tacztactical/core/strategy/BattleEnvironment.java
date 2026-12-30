package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.terrain.BattlefieldPlanner;
import com.example.tacztactical.core.terrain.BattlefieldPlanner.Position;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainMap.Kind;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import static com.example.tacztactical.core.strategy.EnvironmentKind.*;

/** One shared deployment-time estimate. Never a live line-of-fire test. */
public record BattleEnvironment(EnvironmentKind kind, Metrics metrics, boolean reliableLane) {
    private static final int RADIUS = 2 * BattlefieldPlanner.SITE_RADIUS;

    public record Metrics(int cells, int ground, int rays, int clearLanes, double occlusion,
                          double cover, double blocked, double hard, double roughness,
                          double water, double hazard) {}

    public BattleEnvironment {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(metrics);
    }

    /** Explicit policy preset, not a survey. Zero samples distinguish it in traces. */
    public static BattleEnvironment of(EnvironmentKind kind) {
        return new BattleEnvironment(kind, new Metrics(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), kind != CLOSE);
    }

    public static BattleEnvironment assess(TerrainMap map, BattlefieldPlanner.Deployment deployment) {
        return assess(map, deployment.red(), deployment.blue());
    }

    /** Local positions, anchor first as in BattlefieldPlanner. No dependence on world origin. */
    public static BattleEnvironment assess(TerrainMap map, List<Position> red, List<Position> blue) {
        checkSite(map, red);
        checkSite(map, blue);
        Position a = red.getFirst(), b = blue.getFirst();
        // Canonical orientation makes rounding at half-column boundaries side independent.
        if (map.index(a.x(), a.z()) > map.index(b.x(), b.z())) return assess(map, blue, red);
        int dx = b.x() - a.x(), dz = b.z() - a.z();
        double lengthSq = (double) dx * dx + (double) dz * dz;
        int minX = Math.max(0, Math.min(a.x(), b.x()) - RADIUS);
        int maxX = Math.min(map.width() - 1, Math.max(a.x(), b.x()) + RADIUS);
        int minZ = Math.max(0, Math.min(a.z(), b.z()) - RADIUS);
        int maxZ = Math.min(map.depth() - 1, Math.max(a.z(), b.z()) + RADIUS);
        int cells = 0, ground = 0, hard = 0, blocked = 0, cliff = 0, water = 0, hazard = 0;
        long coverSum = 0;
        for (int z = minZ; z <= maxZ; z++) for (int x = minX; x <= maxX; x++) {
            double px = x - a.x(), pz = z - a.z();
            double t = lengthSq == 0 ? 0 : Math.clamp((px * dx + pz * dz) / lengthSq, 0, 1);
            double rx = px - t * dx, rz = pz - t * dz;
            if (rx * rx + rz * rz > RADIUS * RADIUS) continue;
            cells++;
            int i = map.index(x, z);
            switch (map.kindAt(i)) {
                case GROUND -> { ground++; coverSum += map.coverAt(i); }
                case BLOCKED -> { blocked++; if (map.hardObstacleAt(i)) hard++; }
                case CLIFF -> cliff++;
                case WATER -> water++;
                case HAZARD -> hazard++;
            }
        }

        int rays = 0, intercepted = 0, clearLanes = 0;
        for (Position from : red) for (Position to : blue) {
            double distance = Math.hypot(to.x() - from.x(), to.z() - from.z());
            if (distance < 2) continue;
            rays++;
            if (intercepted(map, from, to)) intercepted++;
            else if (distance >= 12) clearLanes++;
        }
        var metrics = new Metrics(cells, ground, rays, clearLanes, intercepted / (double) Math.max(1, rays),
                coverSum / (double) Math.max(1, ground) / TerrainMap.MAX_COVER, blocked / (double) cells,
                hard / (double) cells, cliff / (double) cells, water / (double) cells, hazard / (double) cells);
        return new BattleEnvironment(classify(metrics), metrics, clearLanes >= 2 && clearLanes >= rays * .25);
    }

    private static void checkSite(TerrainMap map, List<Position> team) {
        if (team.isEmpty() || team.size() > 16) throw new IllegalArgumentException("Expected 1..16 positions per site");
        for (Position p : team) {
            if (!map.inside(p.x(), p.z())) throw new IllegalArgumentException("Expected local map positions");
        }
    }

    private static boolean intercepted(TerrainMap map, Position a, Position b) {
        int steps = Math.max(Math.abs(b.x() - a.x()), Math.abs(b.z() - a.z()));
        int from = map.height(a.x(), a.z()), to = map.height(b.x(), b.z());
        for (int i = 1; i < steps; i++) {
            int j = steps - i;
            int x = (int) Math.round(((double) a.x() * j + (double) b.x() * i) / steps);
            int z = (int) Math.round(((double) a.z() * j + (double) b.z() * i) / steps);
            int cell = map.index(x, z);
            if (map.hardObstacleAt(cell)) return true;
            Kind terrain = map.kindAt(cell);
            double eye = 1.5 + ((double) from * j + (double) to * i) / steps;
            if ((terrain == Kind.GROUND || terrain == Kind.CLIFF) && map.heightAt(cell) >= eye) return true;
        }
        return false;
    }

    static EnvironmentKind classify(Metrics m) {
        // A lone ridge can block every spawn-to-spawn ray: require local evidence as well.
        // In forests only a subset of blocked columns are solid trunks. Soft columns matter
        // for movement only when both actual sight loss and surrounding cover corroborate them.
        if (m.hard >= .10 || m.hard >= .06 && m.occlusion >= .60
                || m.blocked >= .10 && m.occlusion >= .50 && m.cover >= .20
                || m.roughness >= .15 && m.cover >= .20 && m.occlusion >= .85) return CLOSE;
        if (m.hard >= .025 || m.occlusion >= .35 || m.roughness >= .06 || m.cover >= .18) return BROKEN;
        return OPEN;
    }

    public String summary() {
        return String.format(Locale.ROOT,
                "%s,cells=%d,ground=%d,rays=%d,clearLanes=%d,occlusion=%.3f,cover=%.3f,blocked=%.3f,hard=%.3f,roughness=%.3f,water=%.3f,hazard=%.3f,lane=%b",
                kind, metrics.cells, metrics.ground, metrics.rays, metrics.clearLanes, metrics.occlusion,
                metrics.cover, metrics.blocked, metrics.hard, metrics.roughness, metrics.water, metrics.hazard, reliableLane);
    }
}
