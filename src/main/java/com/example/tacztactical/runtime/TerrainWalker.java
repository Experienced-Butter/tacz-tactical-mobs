package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainRoute;
import com.example.tacztactical.core.terrain.TerrainRoute.Step;
import com.example.tacztactical.core.terrain.TerrainRouter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Server-thread, per-member route follower. No retained world, mob or mutable vanilla Path. */
final class TerrainWalker {
    private TerrainMap map;
    private TerrainRoute route;
    private Vec3 goal;
    private MovementState mode;
    private int cursor, issued, failures;
    private boolean partial, escaping;
    private String reason;
    private long seenAt, progressedAt, retryAt, probeAt;
    private long nextWadeLog, nextBlockedLog;
    private BlockPos loggedGoal, parkedAt;
    private int loggedWet;
    private double loggedCost;

    void reset() {
        map = null;
        route = null;
        goal = null;
        parkedAt = null;
        reason = null;
        escaping = partial = false;
        failures = cursor = issued = 0;
        retryAt = probeAt = 0;
    }

    /** Continue short legs between tactical decisions, never taking over a hazard response. */
    void tick(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean betweenOrders) {
        if (!e.arena) return;
        ArenaDirector arena = SquadManager.get(level).arena;
        TerrainMap current = arena.terrain();
        if (current != null && now >= nextWadeLog && arena.terrainCovers(p.position())) {
            int x = p.getBlockX() - current.originX(), z = p.getBlockZ() - current.originZ();
            if (current.inside(x, z) && current.kind(x, z) == TerrainMap.Kind.WATER) {
                nextWadeLog = now + 20;
                TacticalTrace.log(level, e, m, "TERRAIN_WADE", "pos", p.position(), "cell", TerrainMap.Kind.WATER,
                        "inWater", p.isInWater());
            }
        }
        if (goal != null && (now != seenAt + 1 || current != map || !arena.terrainCovers(p.position())
                || !arena.terrainCovers(goal))) {
            reset();
            stand(m, p);
        }
        seenAt = now;
        if (betweenOrders && goal != null && parkedAt == null && failures < 3) follow(level, e, m, p, now);
    }

    /** False only for ordinary vanilla orders outside the surveyed overlay. */
    boolean move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 destination, MovementState speed) {
        if (!e.arena) return false;
        ArenaDirector arena = SquadManager.get(level).arena;
        TerrainMap current = arena.terrain();
        if (current == null || !arena.terrainCovers(p.position()) || !arena.terrainCovers(destination)) {
            reset();
            return false;
        }
        long now = level.getGameTime();
        if (map != current || goal == null || !BlockPos.containing(goal).equals(BlockPos.containing(destination))) {
            boolean changed = goal != null;
            reset();
            map = current;
            reason = changed ? "goal_changed" : null;
            p.getNavigation().stop();
        } else if (parkedAt != null) {
            if (parkedAt.equals(p.blockPosition())) return true;
            parkedAt = null;
            reason = "displaced";
        } else if (failures >= 3 && now >= retryAt) {
            failures = 0; // A fresh tactical order after the cooldown can open another retry window.
        }
        goal = destination;
        mode = speed;
        seenAt = now;
        follow(level, e, m, p, now);
        return true;
    }

    private void follow(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        int x = p.getBlockX() - map.originX(), z = p.getBlockZ() - map.originZ();
        if (route == null) {
            if (now < retryAt) return;
            int target = TerrainFollow.destination(map, p.blockPosition(), goal, pos -> liveGround(level, pos));
            if (target < 0) {
                finish(level, e, m, p, now, "invalid_endpoint");
                return;
            }
            if (target == map.index(x, z)) {
                finish(level, e, m, p, now, null);
                return;
            }
            if (reason != null) TacticalTrace.log(level, e, m, "TERRAIN_REPLAN", "reason", reason, "goal", goal);
            reason = null;
            route = TerrainRouter.findPartial(map, x, z, target % map.width(), target / map.width()).orElse(null);
            if (route == null) {
                finish(level, e, m, p, now, "unreachable");
                return;
            }
            Step end = route.steps().getLast();
            partial = map.index(end.x(), end.z()) != target;
            cursor = issued = 0;
            if (partial && (!TerrainFollow.usefulPartial(map, p.blockPosition(), goal, end)
                    || !liveGround(level, TerrainFollow.world(map, end)))) {
                finish(level, e, m, p, now, "no_safe_improvement");
                return;
            }
            progressedAt = now;
            logPlan(level, e, m, p);
        }

        int advanced = TerrainFollow.advance(route, cursor, issued, x, p.getBlockY(), z);
        if (advanced > cursor) {
            cursor = advanced;
            progressedAt = now;
            if (!escaping) failures = 0;
        }
        if (cursor == route.steps().size() - 1) {
            if (escaping) {
                stand(m, p);
                escaping = false;
                reason = "sidestep";
                route = null;
                retryAt = Math.max(now + 1, retryAt);
            } else finish(level, e, m, p, now, partial ? "partial_end" : null);
            return;
        }
        if (TerrainFollow.stalled(now, progressedAt, p.isInWater())) {
            TacticalTrace.log(level, e, m, "TERRAIN_STUCK", "pos", p.position(), "goal", goal,
                    "progress", cursor, "issued", issued, "ticks", now - progressedAt);
            failed(level, e, m, p, now, "stuck");
            return;
        }
        var nav = p.getNavigation();
        if (issued > cursor && !nav.isDone()) {
            Path live = nav.getPath();
            if (TerrainFollow.complies(map, route, cursor, issued, p.blockPosition(), live)
                    && safeNode(level, live.getNextNodePos())) {
                if (m.movement != mode) nav.setSpeedModifier(mode.speedMultiplier());
                GunnerBrain.movement(m, p, mode);
                return;
            }
            nav.stop(); // vanilla may have recomputed or skipped a corner since preflight
        }
        if (now < probeAt) {
            stand(m, p);
            return;
        }
        int far = failures == 0 ? TerrainFollow.ahead(route, cursor) : cursor + 1;
        if (!dispatch(level, m, p, now, far)) failed(level, e, m, p, now, "vanilla_rejected");
    }

    private boolean dispatch(ServerLevel level, Encounter.Member m, Pillager p, long now, int far) {
        var nav = p.getNavigation();
        nav.stop();
        probeAt = now + 4;
        // Strictly descending. Never rewrite the loop counter or offer the start as a destination.
        for (int i = far; i > cursor; i--) {
            BlockPos pos = TerrainFollow.world(map, route.steps().get(i));
            if (!level.hasChunkAt(pos) || !level.isPositionEntityTicking(pos)
                    || !Perception.loadedBetween(level, p.position(), Vec3.atBottomCenterOf(pos))) continue;
            if (i == route.steps().size() - 1 && !liveGround(level, pos)) break;
            Path proposed = nav.createPath(pos, 0);
            if (!safePath(level, p, proposed, i)) continue;
            if (nav.moveTo(proposed, mode.speedMultiplier()) && safePath(level, p, nav.getPath(), i)) {
                issued = i;
                GunnerBrain.movement(m, p, mode);
                return true;
            }
            nav.stop();
        }
        return false;
    }

    private boolean safePath(ServerLevel level, Pillager p, Path path, int end) {
        if (!TerrainFollow.complies(map, route, cursor, end, p.blockPosition(), path)) return false;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            if (!safeNode(level, path.getNodePos(i))) return false;
        }
        return true;
    }

    private boolean safeNode(ServerLevel level, BlockPos pos) {
        if (!HazardSensor.cool(level, pos) || !level.isPositionEntityTicking(pos)) return false;
        int x = pos.getX() - map.originX(), z = pos.getZ() - map.originZ();
        return !map.ground(x, z) || (!level.getFluidState(pos).is(FluidTags.WATER)
                && !level.getFluidState(pos.below()).is(FluidTags.WATER));
    }

    private static boolean liveGround(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.isPositionEntityTicking(pos)) return false;
        var cell = TerrainSurvey.classify(level, pos.getX(), pos.getZ());
        return cell.kind() == TerrainMap.Kind.GROUND && cell.height() == pos.getY();
    }

    /** A terminal order stays parked until the target, map or occupied block changes. */
    private void finish(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, String why) {
        if (why != null) logBlocked(level, e, m, p, now, why);
        parkedAt = p.blockPosition().immutable();
        route = null;
        failures = cursor = issued = 0;
        retryAt = probeAt = 0;
        stand(m, p);
    }

    private void logBlocked(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, String why) {
        if (now >= nextBlockedLog) {
            nextBlockedLog = now + 20;
            TacticalTrace.log(level, e, m, "TERRAIN_BLOCKED", "pos", p.position(), "goal", goal,
                    "reason", why, "steps", route == null ? 0 : route.steps().size() - 1, "progress", cursor);
        }
    }

    private void failed(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, String why) {
        logBlocked(level, e, m, p, now, why);
        failures++;
        reason = why;
        retryAt = now + (failures >= 3 ? 80 : 16);
        // One sideways dry step on the second execution failure, never for a static unreachable goal.
        if (failures == 2 && !escaping && route != null && cursor + 1 < route.steps().size()) {
            route = sidestep(p, route.steps().get(cursor + 1));
            if (route != null) {
                cursor = issued = 0;
                progressedAt = now;
                escaping = true;
                if (dispatch(level, m, p, now, 1)) return;
            }
        }
        route = null;
        escaping = false;
        stand(m, p);
    }

    private TerrainRoute sidestep(Pillager p, Step obstructed) {
        int x = p.getBlockX() - map.originX(), z = p.getBlockZ() - map.originZ();
        if (!map.walkable(x, z)) return null;
        Step from = new Step(x, z, map.height(x, z), map.kind(x, z));
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            int dx = dir.getStepX(), dz = dir.getStepZ();
            int ox = obstructed.x() - x, oz = obstructed.z() - z;
            // For a diagonal obstruction try one of its two cardinal shoulders instead.
            if (ox != 0 && oz != 0 ? dx * ox + dz * oz <= 0 : dx * ox + dz * oz != 0) continue;
            int nx = x + dx, nz = z + dz;
            if (!map.ground(nx, nz) || Math.abs(map.height(nx, nz) - from.height()) > 1) continue;
            Step to = new Step(nx, nz, map.height(nx, nz), TerrainMap.Kind.GROUND);
            return new TerrainRoute(List.of(from, to), 1, 1, 0);
        }
        return null;
    }

    private void logPlan(ServerLevel level, Encounter e, Encounter.Member m, Pillager p) {
        BlockPos target = BlockPos.containing(goal);
        if (target.equals(loggedGoal) && route.wetSteps() == loggedWet && Math.abs(route.cost() - loggedCost) < .01) return;
        loggedGoal = target;
        loggedWet = route.wetSteps();
        loggedCost = route.cost();
        TacticalTrace.log(level, e, m, "TERRAIN_PATH", "from", p.position(), "goal", goal,
                "steps", route.steps().size() - 1, "cost", route.cost(), "straight", route.straightLineCost(),
                "wetSteps", route.wetSteps(), "dryDetour", route.dry() && route.detourCost() > .01,
                "partial", partial, "end", Vec3.atBottomCenterOf(TerrainFollow.world(map, route.steps().getLast())));
    }

    private static void stand(Encounter.Member m, Pillager p) {
        p.getNavigation().stop();
        GunnerBrain.movement(m, p, MovementState.WALK);
    }
}
