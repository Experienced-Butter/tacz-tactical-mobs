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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Server-thread, per-member route follower. No retained world, mob or mutable vanilla Path. */
final class TerrainWalker {
    final CoverFront front = new CoverFront();
    private boolean exact;
    private Vec3 searchOrder, dispatchedFrom;

    boolean searching() { return owns(searchOrder) && parkedAt == null && failures < 3; }

    boolean stepping() { return shortStep != null || searching(); }

    boolean search(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 target, boolean strict) {
        OpenProne.release(p);
        boolean sent = move(level, e, m, p, target, MovementState.WALK, null, strict, true);
        if (sent && searching() && route != null && issued > cursor && progressedAt == level.getGameTime() && cursor == 0) {
            dispatchedFrom = p.position();
            TacticalTrace.log(level, e, m, "SEARCH_DISPATCH", "pos", p.position(), "goal", target,
                    "issued", issued, "short", shortStep != null);
        }
        return sent;
    }
    private final TerrainFollow.Recovery recovery = new TerrainFollow.Recovery();
    private TerrainMap map;
    private TerrainRoute route;
    private Vec3 goal;
    private LeaderlessAdvance.Leg transfer;
    private MovementState mode;
    private int cursor, issued, failures;
    private boolean partial, escaping;
    private String reason;
    private long seenAt, progressedAt, retryAt, probeAt;
    private long nextWadeLog, nextBlockedLog;
    private BlockPos loggedGoal, parkedAt;
    private TerrainFollow.ShortStep shortStep;
    private int loggedWet;
    private double loggedCost;

    // Identity, not block equality: a replacement order at the same location belongs to its new owner.
    boolean owns(Vec3 destination) { return goal != null && goal == destination; }

    boolean transferring(LeaderlessAdvance.Leg leg) {
        return leg != null && transfer == leg && owns(leg.goal()) && mode == leg.gait()
                && parkedAt == null && failures < 3;
    }

    private boolean transferSegment() {
        return transferring(transfer) && route != null && !escaping && failures == 0;
    }

    // The terrain fallback steers with MoveControl and deliberately stops vanilla navigation.
    // Only an owned, validated paired step counts; never an alignment, failed leg or escape.
    boolean walkingStep() {
        return mode == MovementState.WALK && shortStep != null && transferSegment();
    }

    /** The transfer owner also checks a short recovery step, which has no vanilla path. */
    boolean within(LongGunStandoff limits, Path path) {
        return (shortStep == null || limits.permits(Vec3.atBottomCenterOf(shortStep.to()))) && limits.permitsPath(path);
    }

    void reset() {
        searchOrder = dispatchedFrom = null;
        map = null;
        route = null;
        goal = null;
        transfer = null;
        parkedAt = null;
        shortStep = null;
        recovery.progressed();
        reason = null;
        escaping = partial = false;
        exact = false;
        failures = cursor = issued = 0;
        retryAt = probeAt = 0;
    }

    /**
     * Remaining world-space polyline for display only. Immutable copies leave the server
     * thread immediately; nothing here feeds planning, aim or movement back into the AI.
     */
    List<Vec3> visualPath() {
        if (route == null || map == null || route.steps().isEmpty()) return List.of();
        int first = Math.max(0, Math.min(cursor, route.steps().size() - 1));
        var points = new ArrayList<Vec3>(route.steps().size() - first);
        for (int i = first; i < route.steps().size(); i++) {
            points.add(Vec3.atBottomCenterOf(TerrainFollow.world(map, route.steps().get(i))));
        }
        return Collections.unmodifiableList(points);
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
        if (searching() && dispatchedFrom != null && p.position().subtract(dispatchedFrom).horizontalDistanceSqr() >= 1) {
            TacticalTrace.log(level, e, m, "SEARCH_PROGRESS", "from", dispatchedFrom, "pos", p.position(), "goal", goal);
            dispatchedFrom = null;
        }
        if (betweenOrders && goal != null && parkedAt == null && failures < 3) follow(level, e, m, p, now);
    }

    /** False only for ordinary vanilla orders outside the surveyed overlay. */
    boolean move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 destination, MovementState speed) {
        return move(level, e, m, p, destination, speed, null);
    }

    boolean move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 destination, MovementState speed,
                 LeaderlessAdvance.Leg owner) {
        return move(level, e, m, p, destination, speed, owner, false);
    }

    boolean toStation(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 destination, MovementState speed) {
        return move(level, e, m, p, destination, speed, null, true);
    }

    boolean stalledStation(Vec3 target) {
        return owns(target) && exact && (parkedAt != null || failures >= 3);
    }

    private boolean move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 destination,
                         MovementState speed, LeaderlessAdvance.Leg owner, boolean requireExact) {
        return move(level, e, m, p, destination, speed, owner, requireExact, false);
    }

    private boolean move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 destination,
                         MovementState speed, LeaderlessAdvance.Leg owner, boolean requireExact, boolean search) {
        if (!e.arena) return false;
        ArenaDirector arena = SquadManager.get(level).arena;
        TerrainMap current = arena.terrain();
        if (current == null || !arena.terrainCovers(p.position()) || !arena.terrainCovers(destination)) {
            reset();
            return false;
        }
        long now = level.getGameTime();
        if (map != current || goal == null || exact != requireExact
                || !BlockPos.containing(goal).equals(BlockPos.containing(destination))) {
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
        searchOrder = search ? destination : null;
        if (!search) dispatchedFrom = null;
        exact = requireExact;
        transfer = owner;
        mode = speed;
        seenAt = now;
        follow(level, e, m, p, now);
        return true;
    }

    private void follow(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        int x = p.getBlockX() - map.originX(), z = p.getBlockZ() - map.originZ();
        if (shortStep != null) {
            var state = shortStep.check(now, p.blockPosition(), pos -> liveGround(level, pos),
                    pos -> clearStep(level, p, pos, route == null));
            switch (state) {
                case ARRIVED -> {
                    shortStep = null;
                    if (route == null) reason = "aligned_start";
                }
                case TIMEOUT, UNSAFE -> {
                    failed(level, e, m, p, now, state == TerrainFollow.ShortStep.State.TIMEOUT ? "step_timeout" : "step_unsafe");
                    return;
                }
                case WALKING -> {
                    if (route == null || !TerrainFollow.stalled(now, progressedAt, p.isInWater())) {
                        steer(m, p);
                        return;
                    }
                }
            }
        }
        if (route == null) {
            if (now < retryAt) return;
            int target = TerrainFollow.destination(map, p.blockPosition(), goal, pos -> liveGround(level, pos));
            if (exact && (target < 0 || !BlockPos.containing(goal).equals(new BlockPos(map.originX() + target % map.width(),
                    map.heightAt(target), map.originZ() + target / map.width())))) {
                finish(level, e, m, p, now, "station_endpoint");
                return;
            }
            if (target < 0) {
                BlockPos exit = TerrainFollow.alignment(map, p.position(), pos -> clearStep(level, p, pos, true));
                if (exit != null && TerrainFollow.destination(map, exit, goal, pos -> liveGround(level, pos)) >= 0) {
                    beginStep(level, e, m, p, now, exit);
                    return;
                }
                finish(level, e, m, p, now, "invalid_endpoint");
                return;
            }
            BlockPos resolved = new BlockPos(map.originX() + target % map.width(), map.heightAt(target),
                    map.originZ() + target / map.width());
            if (target == map.index(x, z) || TerrainFollow.arrived(p.position(), resolved,
                    pos -> clearStep(level, p, pos, false))) {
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
            if (exact && (partial || route.steps().stream().anyMatch(step -> step.kind() != TerrainMap.Kind.GROUND
                    || !liveGround(level, TerrainFollow.world(map, step))))) {
                finish(level, e, m, p, now, "station_incomplete");
                return;
            }
            cursor = issued = 0;
            if (!TerrainFollow.withinBudget(route, p.getBlockY(), resolved.getY(), partial)) {
                finish(level, e, m, p, now, "slope_budget");
                return;
            }
            if (partial && (!TerrainFollow.usefulPartial(map, p.blockPosition(), goal, end)
                    || !liveGround(level, TerrainFollow.world(map, end)))) {
                finish(level, e, m, p, now, "no_safe_improvement");
                return;
            }
            progressedAt = now;
            recovery.progressed();
            logPlan(level, e, m, p);
        }

        int advanced = TerrainFollow.advance(route, cursor, issued, x, p.getBlockY(), z);
        if (advanced > cursor) {
            cursor = advanced;
            shortStep = null;
            recovery.progressed();
            progressedAt = now;
            if (!escaping) failures = 0;
        }
        int last = route.steps().size() - 1;
        if (cursor == last || !escaping && !partial && cursor + 1 == last && issued == last
                && TerrainFollow.arrived(p.position(), TerrainFollow.world(map, route.steps().getLast()),
                pos -> clearStep(level, p, pos, false))) {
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
        // Once per unproductive dry leg. Neither action counts as progress or invokes terrain A*.
        if (!escaping && issued > cursor && now >= probeAt && recovery.shorten(now, progressedAt,
                !p.isInWater() && map.ground(x, z) && route.steps().get(cursor + 1).kind() == TerrainMap.Kind.GROUND)) {
            if (tryNextStep(level, e, m, p, now)) return;
            logRecovery(level, e, m, now, "shorter_leg", TerrainFollow.world(map, route.steps().get(cursor + 1)));
            nav.stop();
        }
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
            // A completed intermediate node can precede the next probe by up to three ticks.
            // Keep the gait, not movement input. A rejected or unfinished segment still stops.
            if (!bridgeProbe(transferSegment(), m.movement, issued, cursor, nav.isDone())) stand(m, p);
            return;
        }
        int far = failures == 0 && !recovery.shortened() ? TerrainFollow.ahead(route, cursor) : cursor + 1;
        if (!dispatch(level, e, m, p, now, far)) failed(level, e, m, p, now, "vanilla_rejected");
    }

    private boolean dispatch(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, int far) {
        var nav = p.getNavigation();
        nav.stop();
        // The next scan can hand the actor back to managed recovery before vanilla
        // even consumes its start node. Issue the validated first dry step now.
        if (searching() && !escaping && cursor == 0 && tryNextStep(level, e, m, p, now)) return true;
        probeAt = now + 4;
        // Strictly descending. Never rewrite the loop counter or offer the start as a destination.
        for (int i = far; i > cursor; i--) {
            BlockPos pos = TerrainFollow.world(map, route.steps().get(i));
            if (!level.hasChunkAt(pos) || !level.isPositionEntityTicking(pos)
                    || !Perception.loadedBetween(level, p.position(), Vec3.atBottomCenterOf(pos))) continue;
            if (i == route.steps().size() - 1 && !liveGround(level, pos)) return false;
            Path proposed = nav.createPath(pos, 0);
            if (!safePath(level, p, proposed, i)) continue;
            if (nav.moveTo(proposed, mode.speedMultiplier()) && safePath(level, p, nav.getPath(), i)) {
                issued = i;
                GunnerBrain.movement(m, p, mode);
                if (transferSegment()) nav.setSpeedModifier(GunnerBrain.transferPace(m, p, null).speedMultiplier());
                return true;
            }
            nav.stop();
        }
        return tryNextStep(level, e, m, p, now);
    }

    private boolean tryNextStep(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        Step from = route.steps().get(cursor), next = route.steps().get(cursor + 1);
        if (from.kind() != TerrainMap.Kind.GROUND || next.kind() != TerrainMap.Kind.GROUND
                || p.getBlockX() - map.originX() != from.x() || p.getBlockZ() - map.originZ() != from.z()) return false;
        BlockPos to = TerrainFollow.world(map, next);
        return issueStep(p.blockPosition(), to, pos -> clearStep(level, p, pos, false), pos -> {
            issued = cursor + 1;
            beginStep(level, e, m, p, now, pos);
        });
    }

    static boolean issueStep(BlockPos from, BlockPos to, java.util.function.Predicate<BlockPos> clear,
                             java.util.function.Consumer<BlockPos> move) {
        if (to == null || Math.max(Math.abs(from.getX() - to.getX()), Math.abs(from.getZ() - to.getZ())) != 1
                || Math.abs(from.getY() - to.getY()) > 1 || !clear.test(to)) return false;
        move.accept(to);
        return true;
    }

    private boolean clearStep(ServerLevel level, Pillager p, BlockPos to, boolean aligning) {
        return !p.isInWater() && !p.isInLava() && TerrainFollow.clearStep(map, p.position(), p.getBoundingBox(),
                to, aligning, pos -> liveGround(level, pos) && HazardSensor.cool(level, pos),
                box -> level.noCollision(p, box) && !level.containsAnyLiquid(box));
    }

    private void beginStep(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, BlockPos to) {
        if (transferSegment()) {
            p.getNavigation().stop();
            GunnerBrain.movement(m, p, mode);
        } else stand(m, p);
        shortStep = new TerrainFollow.ShortStep(p.blockPosition().immutable(), to, now);
        logRecovery(level, e, m, now, route == null ? "align_start" : "short_step", to);
        steer(m, p);
    }

    static boolean bridgeProbe(boolean transfer, MovementState gait, int issued, int cursor, boolean done) {
        return transfer && gait == MovementState.RUN && done && issued > 0 && issued == cursor;
    }

    private void steer(Encounter.Member m, Pillager p) {
        BlockPos to = shortStep.to();
        var pace = transferSegment() ? GunnerBrain.transferPace(m, p, Vec3.atBottomCenterOf(to)) : MovementState.WALK;
        p.getMoveControl().setWantedPosition(to.getX() + .5, to.getY(), to.getZ() + .5,
                pace.speedMultiplier());
    }

    private void logRecovery(ServerLevel level, Encounter e, Encounter.Member m, long now, String why, BlockPos to) {
        if (recovery.announce(now)) TacticalTrace.log(level, e, m, "TERRAIN_RECOVER", "reason", why,
                "goal", goal, "waypoint", Vec3.atBottomCenterOf(to), "progress", cursor);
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
        shortStep = null;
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
        shortStep = null;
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
                if (dispatch(level, e, m, p, now, 1)) return;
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
