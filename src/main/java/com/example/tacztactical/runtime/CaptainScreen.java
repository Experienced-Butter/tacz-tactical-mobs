package com.example.tacztactical.runtime;

import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.core.terrain.TerrainRouter;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** A destination constraint, never a movement owner, observation or fire authorization. */
record CaptainScreen(Vec3 here, Vec3 axis, double front, double gap, List<Vec3> team) {
    record Ally(Vec3 feet, boolean combatReady) {}
    record Station(Vec3 feet, boolean validSide, boolean free, boolean protectedSide, boolean window) {}

    static boolean eligible(Role role, boolean commanding, double health, boolean busy, boolean withdrawing,
                            double observedDistance) {
        return role == Role.CAPTAIN && commanding && health > MovementThreatPolicy.LOW_HEALTH
                && !busy && !withdrawing && !FocusPolicy.immediateThreat(observedDistance);
    }

    static CaptainScreen form(Vec3 here, Vec3 towards, TacticalDoctrine doctrine, List<Ally> allies) {
        var delta = towards.subtract(here);
        if (delta.horizontalDistanceSqr() < 1) return null;
        var axis = new Vec3(delta.x, 0, delta.z).normalize();
        var line = allies.stream().filter(Ally::combatReady).map(Ally::feet)
                .filter(v -> SquadCoordinationPolicy.inCommandRange(true, v.distanceToSqr(here)))
                .mapToDouble(v -> v.subtract(here).dot(axis)).sorted().toArray();
        if (line.length == 0) return null;
        double front = line[line.length - 1];
        // A lone flanker beyond the main body must not drag the command post after it.
        if (line.length > 1) front = Math.min(front, line[line.length - 2] + 4);
        double gap = switch (doctrine) {
            case OVERWATCH -> 5;
            case FIRE_SUPPORT -> 4;
            case ASSAULT -> 2;
            default -> 3;
        };
        return new CaptainScreen(here, axis, front, gap, allies.stream().map(Ally::feet).toList());
    }

    static CaptainScreen capture(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                 Vec3 towards, boolean report, long now) {
        if (m == null || m.role != Role.CAPTAIN || towards == null || e.captain == null
                || e.members.get(e.captain) != m || p == null || !p.isAlive() || !p.getUUID().equals(m.id)
                || !eligible(m.role, m.id.equals(e.captain),
                SquadTactics.health(p), now < m.hurtUntil || m.wounded.active() || m.reloadStarted >= 0
                        || m.peek != null || m.defence.checkingSide(now) || now < m.relocateUntil,
                e.withdrawing(), report ? p.position().distanceTo(towards) : Double.POSITIVE_INFINITY)) return null;
        if (TaczGunAdapter.snapshot(p).map(g -> g.reloading() || g.loadedRounds() == 0).orElse(true)) return null;
        var allies = new ArrayList<Ally>();
        for (var other : e.members.values()) {
            if (other == m || other.role == Role.SNIPER) continue;
            var ally = SquadManager.loaded(level, e, other.id);
            if (ally == null || !ally.isAlive()) continue;
            boolean ready = SquadTactics.health(ally) > MovementThreatPolicy.LOW_HEALTH && !other.wounded.active()
                    && now >= other.hurtUntil
                    && other.reloadStarted < 0 && TaczGunAdapter.snapshot(ally)
                    .map(g -> g.loadedRounds() > 0 && !g.reloading()).orElse(false);
            allies.add(new Ally(ally.position(), ready));
        }
        return form(p.position(), towards, e.profile.doctrine(), allies);
    }

    private double depth(Vec3 v) { return v.subtract(here).dot(axis); }
    boolean linked(Vec3 v) {
        return team.stream().allMatch(a -> SquadCoordinationPolicy.inCommandRange(true, a.distanceToSqr(v)));
    }
    boolean behind(Vec3 v) { return depth(v) <= front - 1 && linked(v); }
    boolean transit(Vec3 v) {
        // Permit a member already in front to get back out, including rounding to the starting cell.
        return depth(v) <= Math.max(.75, front - .5) && linked(v);
    }

    /** Rank an already legal leg. A crossing remains a fallback, never a new navigation veto. */
    int rank(Vec3 end, net.minecraft.world.level.pathfinder.Path path) {
        if (!behind(end)) return 0;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var b = path.getNodePos(i);
            if (!transit(Vec3.atBottomCenterOf(b))) return 0;
        }
        return depth(end) <= front - gap ? 2 : 1;
    }

    Vec3 aim(Vec3 requested) {
        var offset = requested.subtract(here);
        var side = new Vec3(-axis.z, 0, axis.x);
        double along = Math.min(depth(requested), front - gap);
        return here.add(axis.scale(along)).add(side.scale(Math.clamp(offset.dot(side), -4, 4)));
    }

    Vec3 choose(Vec3 desired, List<Station> candidates, Predicate<Vec3> reachable) {
        return candidates.stream().filter(c -> c.validSide && c.free && behind(c.feet))
                .sorted(Comparator.comparing((Station c) -> !c.window)
                        .thenComparingDouble(c -> c.feet.distanceToSqr(desired) - (c.protectedSide ? 12 : 0)))
                .limit(4).map(Station::feet).filter(reachable).findFirst().orElse(null);
    }

    /** A failed probe leaves the existing controller in charge. Never make a new contact from a search axis. */
    static Vec3 adjust(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Vec3 requested,
                       Vec3 towards, Point eye, long now) {
        if (requested == null || m == null || m.role != Role.CAPTAIN) return requested;
        Vec3 direction = eye == null ? towards : new Vec3(eye.x(), eye.y(), eye.z());
        var screen = capture(level, e, m, p, direction, eye != null, now);
        if (screen == null || screen.behind(requested) && screen.depth(requested) <= screen.front - screen.gap)
            return requested;
        var manager = SquadManager.get(level);
        var map = e.arena ? manager.arena.terrain() : null;
        var field = new CoverField(level, map);
        var desired = screen.aim(requested);
        var origin = BlockPos.containing(desired);
        var stations = new ArrayList<Station>();
        var start = CoverCoordinator.point(screen.here);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int x = origin.getX() + dx, z = origin.getZ() + dz;
            if (map != null && !map.ground(x - map.originX(), z - map.originZ())) continue;
            int y = map == null ? p.getBlockY() : map.height(x - map.originX(), z - map.originZ());
            var foot = new Foot(x, y, z);
            var v = CoverField.center(foot);
            if (!screen.behind(v) || Math.abs(y - p.getBlockY()) > 4 || !field.walkable(foot)
                    || !HazardSensor.cool(level, new BlockPos(x, y, z))
                    || !level.noCollision(p, p.getBoundingBox().move(v.subtract(screen.here)))) continue;
            boolean free = manager.occupancy.free(e.id, m.id, null, foot, now)
                    && screen.team.stream().noneMatch(a -> a.distanceToSqr(v) < 1);
            Point goal = CoverCoordinator.point(v);
            boolean valid = eye == null || CoverSide.station(field, start, goal, eye);
            if (!free || !valid) continue;
            boolean covered = eye != null && CoverSide.protectedAt(field, goal, eye);
            boolean window = eye != null && (covered ? CoverTactics.peeks(field, foot, List.of(eye), m.role, false)
                    .stream().anyMatch(peek -> {
                        var exit = CoverField.center(peek.feet());
                        return screen.transit(exit) && PeekController.corridor(field, foot, peek, List.of(eye))
                                && firingLane(level, e, m, p, exit, direction);
                    }) : firingLane(level, e, m, p, v, direction));
            stations.add(new Station(v, valid, free, covered, window));
        }
        var chosen = screen.choose(desired, stations, v -> screen.route(level, e, p, map, field, v, now));
        if (chosen == null) return requested;
        if (TacticalTrace.enabled()) TacticalTrace.log(level, e, m, "CAPTAIN_SCREEN", "from", screen.here,
                "requested", requested, "goal", chosen, "behind", screen.front - screen.depth(chosen), "report", eye != null);
        return chosen;
    }

    private static boolean firingLane(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
                                      Vec3 feet, Vec3 report) {
        var eye = feet.add(0, p.getEyeHeight(), 0);
        return eye.distanceTo(report) <= FireControl.range(m.role, e.environment)
                && FireControl.laneFrom(level, e, p, eye, report);
    }

    private boolean route(ServerLevel level, Encounter e, Pillager p, TerrainMap map, CoverField field, Vec3 goal, long now) {
        var end = BlockPos.containing(goal);
        if (p.blockPosition().equals(end)) return true;
        Predicate<BlockPos> valid = b -> {
            var f = new Foot(b.getX(), b.getY(), b.getZ());
            return transit(CoverField.center(f)) && field.walkable(f) && HazardSensor.cool(level, b)
                    && SquadManager.get(level).occupancy.free(e.id, p.getUUID(), null, f, now);
        };
        if (map != null) {
            int x = p.getBlockX() - map.originX(), z = p.getBlockZ() - map.originZ();
            if (!map.ground(x, z)) return false;
            var route = TerrainRouter.find(map, x, z, end.getX() - map.originX(), end.getZ() - map.originZ());
            return route.isPresent() && route.get().steps().stream().allMatch(s -> valid.test(TerrainFollow.world(map, s)));
        }
        var path = p.getNavigation().createPath(end, 0);
        if (path == null || path.isDone() || !path.canReach() || path.getNodeCount() == 0
                || !end.equals(path.getNodePos(path.getNodeCount() - 1))) return false;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) if (!valid.test(path.getNodePos(i))) return false;
        return true;
    }
}
