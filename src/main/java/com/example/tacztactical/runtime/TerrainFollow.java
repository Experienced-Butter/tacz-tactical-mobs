package com.example.tacztactical.runtime;

import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainRoute;
import com.example.tacztactical.core.terrain.TerrainRoute.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/** Checks shared by preflight and execution. No retained Level, Entity or mutable path. */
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
        if (!validStart(map, feet)) return -1;
        return selectGround(map, feet, BlockPos.containing(raw), map.index(x, z), liveGround);
    }

    static boolean validStart(TerrainMap map, BlockPos feet) {
        int x = feet.getX() - map.originX(), z = feet.getZ() - map.originZ();
        return map.walkable(x, z) && Math.abs((long) map.height(x, z) - feet.getY()) <= 1;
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
                if (!heightFits(feet, raw, y) && !distantSlope(map, start, index, raw)) continue;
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

    // A long hillside can gain more than four blocks without any steep step. Require a dry
    // connection and a continuing surface, not just a high point at the requested X/Z.
    private static boolean distantSlope(TerrainMap map, int start, int index, BlockPos raw) {
        if (start < 0 || !map.dryConnected(start, index)) return false;
        int y = map.heightAt(index), x = index % map.width(), z = index / map.width();
        long rise = Math.abs((long) y - map.heightAt(start));
        if (Math.abs((long) y - raw.getY()) > 2 || rise > 10
                || Math.hypot(x - start % map.width(), z - start / map.width()) < Math.max(15, rise * 3)) return false;
        return shoulder(map, x - 1, z, y, y, true) && shoulder(map, x + 1, z, y, y, true)
                || shoulder(map, x, z - 1, y, y, true) && shoulder(map, x, z + 1, y, y, true);
    }

    /** A recovery candidate is a physical step, never a substitute for the occupied start of A*. */
    static BlockPos alignment(TerrainMap map, Vec3 feet, Predicate<BlockPos> canStep) {
        BlockPos here = BlockPos.containing(feet), best = null;
        if (validStart(map, here)) return null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos next = here.relative(dir);
            int x = next.getX() - map.originX(), z = next.getZ() - map.originZ();
            if (!map.ground(x, z)) continue;
            BlockPos to = new BlockPos(next.getX(), map.height(x, z), next.getZ());
            double distance = Vec3.atBottomCenterOf(to).distanceToSqr(feet);
            if (distance < nearest && canStep.test(to)) {
                nearest = distance;
                best = to;
            }
        }
        return best;
    }

    static boolean arrived(Vec3 feet, BlockPos to, Predicate<BlockPos> clearStep) {
        if (BlockPos.containing(feet).equals(to)) return true;
        return feet.distanceToSqr(Vec3.atBottomCenterOf(to)) <= .7 * .7 && clearStep.test(to);
    }

    static boolean withinBudget(TerrainRoute route, int feetY, int targetY, boolean partial) {
        long rise = Math.abs((long) feetY - targetY);
        return rise <= 4 || rise <= 10 && !partial && route.dry() && route.cost() <= 6 * LEG_COST;
    }

    record ShortStep(BlockPos from, BlockPos to, long started) {
        enum State { WALKING, ARRIVED, TIMEOUT, UNSAFE }

        State check(long now, BlockPos feet, Predicate<BlockPos> supported, Predicate<BlockPos> canContinue) {
            if (feet.getX() == to.getX() && feet.getZ() == to.getZ()) {
                return feet.getY() >= to.getY() && feet.getY() <= to.getY() + 1 && supported.test(to)
                        ? State.ARRIVED : State.UNSAFE;
            }
            if (now - started >= 8) return State.TIMEOUT;
            return feet.getX() == from.getX() && feet.getZ() == from.getZ() && canContinue.test(to)
                    ? State.WALKING : State.UNSAFE;
        }
    }

    /** Conservative one-edge sweep. Check both supports, both diagonal shoulders and the full
     * body volume, including lift and landing. Only an already occupied, non-hard column may
     * disagree with the survey, and only for a level cardinal exit verified on the live surface. */
    static boolean clearStep(TerrainMap map, Vec3 feet, AABB body, BlockPos to, boolean aligning,
                             Predicate<BlockPos> liveGround, Predicate<AABB> clear) {
        BlockPos here = BlockPos.containing(feet);
        int x = here.getX() - map.originX(), z = here.getZ() - map.originZ();
        int tx = to.getX() - map.originX(), tz = to.getZ() - map.originZ(), y = to.getY();
        if (!map.inside(x, z) || !map.ground(tx, tz) || map.height(tx, tz) != y
                || Math.max(Math.abs(x - tx), Math.abs(z - tz)) != 1) return false;
        boolean diagonal = x != tx && z != tz;
        if (aligning) {
            if (diagonal || map.kind(x, z) == TerrainMap.Kind.WATER || map.kind(x, z) == TerrainMap.Kind.HAZARD
                    || map.hardObstacleAt(map.index(x, z))) return false;
        } else if (!map.ground(x, z)) return false;
        int fromY = aligning ? y : map.height(x, z);
        if (Math.abs((long) fromY - y) > 1 || feet.y < fromY || feet.y - fromY > 1.25
                || Math.abs(feet.y - y) > 1 || !liveGround.test(new BlockPos(here.getX(), fromY, here.getZ()))
                || !liveGround.test(to)) return false;
        if (diagonal && (fromY != y || !map.ground(x, tz) || !map.ground(tx, z)
                || map.height(x, tz) != y || map.height(tx, z) != y
                || !liveGround.test(new BlockPos(here.getX(), y, to.getZ()))
                || !liveGround.test(new BlockPos(to.getX(), y, here.getZ())))) return false;

        double dx = to.getX() + .5 - feet.x, dz = to.getZ() + .5 - feet.z;
        double lift = Math.max(0, y - feet.y);
        AABB sweep = body.move(0, lift, 0).expandTowards(dx, 0, dz);
        // Do not steer a body protruding into a third, unchecked row (including unloaded chunks).
        if (sweep.minX < Math.min(here.getX(), to.getX()) - 1e-6
                || sweep.maxX > Math.max(here.getX(), to.getX()) + 1.000001
                || sweep.minZ < Math.min(here.getZ(), to.getZ()) - 1e-6
                || sweep.maxZ > Math.max(here.getZ(), to.getZ()) + 1.000001) return false;
        return clear.test(body.expandTowards(0, lift, 0))
                && clear.test(sweep.expandTowards(0, y > fromY ? .25 : 0, 0))
                && clear.test(body.move(dx, lift, dz).expandTowards(0, y - feet.y - lift, 0));
    }

    /** One early retry per real progress interval; order changes do not bypass log throttling. */
    static final class Recovery {
        private boolean shortened;
        private long nextLog;

        void progressed() { shortened = false; }
        boolean shortened() { return shortened; }

        boolean shorten(long now, long progressedAt, boolean dry) {
            if (shortened || !dry || now - progressedAt < 12 || stalled(now, progressedAt, false)) return false;
            shortened = true;
            return true;
        }

        boolean announce(long now) {
            if (now < nextLog) return false;
            nextLog = now + 20;
            return true;
        }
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
