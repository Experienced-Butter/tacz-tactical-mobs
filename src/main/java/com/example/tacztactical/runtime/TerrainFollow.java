package com.example.tacztactical.runtime;

import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainRoute;
import com.example.tacztactical.core.terrain.TerrainRoute.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/** Pure checks shared by the preflight, accepted-path and live-path checks. No Level or Entity. */
final class TerrainFollow {
    static final int LOOKAHEAD = 4;
    static final double LEG_COST = 16;

    private TerrainFollow() {}

    static BlockPos world(TerrainMap map, Step step) {
        // The survey records the first air block above water; ground navigation targets the fluid.
        int y = step.height() - (step.kind() == TerrainMap.Kind.WATER ? 1 : 0);
        return new BlockPos(map.originX() + step.x(), y, map.originZ() + step.z());
    }

    /** Map-only projection for a surveyed column, without a specific actor or live-world veto. */
    static int destination(TerrainMap map, int x, int z) {
        if (!map.inside(x, z)) return -1;
        BlockPos column = new BlockPos(map.originX() + x, map.height(x, z), map.originZ() + z);
        return selectGround(map, column, column, -1, pos -> true);
    }

    /** Raw tactical vectors may land in a wall, in water or at eye height. Never snap the actor. */
    static int destination(TerrainMap map, BlockPos feet, Vec3 raw, Predicate<BlockPos> liveGround) {
        if (!Double.isFinite(raw.x) || !Double.isFinite(raw.y) || !Double.isFinite(raw.z)) return -1;
        int x = feet.getX() - map.originX(), z = feet.getZ() - map.originZ();
        if (!map.walkable(x, z) || Math.abs((long) map.height(x, z) - feet.getY()) > 1) return -1;
        return selectGround(map, feet, BlockPos.containing(raw), map.index(x, z), liveGround);
    }

    private static int selectGround(TerrainMap map, BlockPos feet, BlockPos raw, int start, Predicate<BlockPos> liveGround) {
        int x = raw.getX() - map.originX(), z = raw.getZ() - map.originZ();
        if (!map.inside(x, z)) return -1;
        int best = -1;
        int bestDistance = Integer.MAX_VALUE;
        for (int r = 0; r <= 2; r++) {
            for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r || !map.ground(x + dx, z + dz)) continue;
                int index = map.index(x + dx, z + dz), y = map.heightAt(index);
                if (!heightFits(feet, raw, y)) continue;
                // Preserve an exact dry order across a ford; prefer same-bank alternatives for invalid orders.
                int distance = dx * dx + dz * dz + Math.abs(y - raw.getY());
                if (start >= 0 && !map.dryConnected(start, index)) distance += 16;
                if (distance >= bestDistance || !liveGround.test(new BlockPos(raw.getX() + dx, y, raw.getZ() + dz))) continue;
                if (r == 0) return index;
                best = index;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static boolean heightFits(BlockPos feet, BlockPos raw, int y) {
        return Math.abs((long) y - raw.getY()) <= 2 && Math.abs((long) y - feet.getY()) <= 4;
    }

    /** A partial route must improve on the original order, not just on its projected alternative. */
    static boolean usefulPartial(TerrainMap map, BlockPos feet, Vec3 raw, Step end) {
        if (!map.ground(end.x(), end.z()) || !heightFits(feet, BlockPos.containing(raw), end.height())) return false;
        return Vec3.atBottomCenterOf(world(map, end)).distanceToSqr(raw) < Vec3.atBottomCenterOf(feet).distanceToSqr(raw);
    }

    /** Inclusive endpoint. If already at the end there is no candidate, not an index-zero retry. */
    static int ahead(TerrainRoute route, int cursor) {
        var steps = route.steps();
        int last = cursor;
        double cost = 0;
        while (last < cursor + LOOKAHEAD && last + 1 < steps.size()) {
            Step a = steps.get(last), b = steps.get(last + 1);
            cost += b.kind().stepCost * (a.x() != b.x() && a.z() != b.z() ? Math.sqrt(2) : 1);
            if (cost > LEG_COST) break;
            last++;
        }
        return last;
    }

    /** Only credit an occupied column on the issued leg, never a nearby cell across a hairpin. */
    static int advance(TerrainRoute route, int cursor, int issued, int x, int y, int z) {
        for (int i = issued; i > cursor; i--) {
            Step s = route.steps().get(i);
            if (s.x() == x && s.z() == z && Math.abs(s.height() - y) <= 1) return i;
        }
        return cursor;
    }

    static boolean stalled(long now, long progressedAt, boolean wading) {
        return now - progressedAt >= (wading ? 60 : 32);
    }

    /** Validate the remaining vanilla nodes, including any shortcut between the mob and next node. */
    static boolean complies(TerrainMap map, TerrainRoute route, int cursor, int issued, BlockPos feet, Path path) {
        if (path == null || path.isDone() || !path.canReach() || path.getNodeCount() > 2 * LOOKAHEAD + 1) return false;
        int px = feet.getX() - map.originX(), pz = feet.getZ() - map.originZ();
        if (!map.walkable(px, pz) || Math.abs(feet.getY() - map.height(px, pz)) > 1) return false;
        int py = feet.getY();
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            BlockPos pos = path.getNodePos(i);
            int x = pos.getX() - map.originX(), z = pos.getZ() - map.originZ();
            if (!map.walkable(x, z) || Math.abs(px - x) > 1 || Math.abs(pz - z) > 1
                    || Math.abs(map.height(px, pz) - map.height(x, z)) > 1
                    || Math.abs(pos.getY() - map.height(x, z)) > 1 || Math.abs(pos.getY() - py) > 1) return false;
            // A crossing later in the route does not authorize cutting through a different pond.
            if (!map.ground(x, z) && !plannedWater(route, cursor, issued, x, z)) return false;
            if (px != x && pz != z) {
                boolean dry = map.ground(px, pz) && map.ground(x, z);
                int a = map.height(px, pz), b = map.height(x, z);
                if (!shoulder(map, px, z, a, b, dry) || !shoulder(map, x, pz, a, b, dry)) return false;
            }
            px = x;
            pz = z;
            py = pos.getY();
        }
        Step target = route.steps().get(issued);
        return px == target.x() && pz == target.z();
    }

    private static boolean plannedWater(TerrainRoute route, int cursor, int issued, int x, int z) {
        for (int i = cursor; i <= issued; i++) {
            Step s = route.steps().get(i);
            if (s.kind() == TerrainMap.Kind.WATER && s.x() == x && s.z() == z) return true;
        }
        return false;
    }

    private static boolean shoulder(TerrainMap map, int x, int z, int a, int b, boolean dry) {
        return (dry ? map.ground(x, z) : map.walkable(x, z))
                && Math.abs(map.height(x, z) - a) <= 1 && Math.abs(map.height(x, z) - b) <= 1;
    }
}
