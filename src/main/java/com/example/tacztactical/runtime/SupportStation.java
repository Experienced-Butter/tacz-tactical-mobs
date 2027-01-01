package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** One revocable movement lease between team plans. It never owns a shooting duty. */
final class SupportStation {
    static final int SILENCE = 80, FOLLOW = 8, MAX_PATHS = 3, TIMEOUT = 110;
    enum Mode { FOLLOW_SCREEN, STALEMATE }

    // Contact is squad-wide: ordinary re-issues and switches between freshly reported rivals
    // are not shots. A *route*, on the other hand, belongs to exactly one focus and order.
    static final class Contact {
        private UUID issuer;
        private long last = -1, since, quiet;
        private int fired;

        void tick(long now, UUID captain, boolean fresh, int shots, boolean incoming) {
            if (!fresh || captain == null) { issuer = null; return; }
            if (!captain.equals(issuer) || last != now - 1) since = quiet = now;
            if (incoming || shots != fired) quiet = now;
            issuer = captain;
            last = now;
            fired = shots;
        }

        Mode mode(long now, boolean screen, boolean unfired, boolean outOfRange) {
            if (issuer == null || last != now) return null;
            if (now - quiet >= SILENCE) return Mode.STALEMATE;
            return screen && unfired && outOfRange && now - since >= FOLLOW ? Mode.FOLLOW_SCREEN : null;
        }
    }

    static boolean authority(long now, CommandState order, Tempo tempo, boolean advance) {
        if (tempo == Tempo.DEFENSIVE) return false;
        return NoPlanWindow.rotation(now, order, tempo) || advance && order != null
                && order.type() == OrderType.FLANK && now > order.deliveryTick() && order.canStart(now, true, true);
    }

    static boolean eligible(Role role, WeaponCategory category, boolean free, boolean fit, boolean ready,
                            int rounds, boolean reloading) {
        return free && fit && ready && !reloading && rounds >= 6 && category != null && category != WeaponCategory.CLOSE
                && (role == Role.MACHINE_GUNNER || role == Role.RIFLEMAN);
    }

    private record Option(Vec3 goal, double cost) {}
    record Route<T>(Vec3 goal, T path) {}

    // Sample the shooter's range edge, not every block in the arena. Cell and path checks
    // are deliberately separate: a connected dry region does not prove vanilla can reach it.
    static <T> Route<T> find(Mode mode, Vec3 feet, Vec3 eye, Vec3 report, int range, LongGunStandoff limits,
                             Function<Vec3, Vec3> ground, Predicate<Vec3> cover, Predicate<Vec3> lane,
                             Function<Vec3, T> route) {
        if (mode == null || report == null || limits == null || range <= 2) return null;
        var delta = report.subtract(eye);
        double distance = delta.length();
        int radius = mode == Mode.FOLLOW_SCREEN ? 16 : 30;
        if (!Double.isFinite(distance) || distance > range + radius || delta.horizontalDistance() < 2
                || mode == Mode.FOLLOW_SCREEN && distance <= range) return null;
        var axis = new Vec3(delta.x, 0, delta.z).normalize();
        var side = new Vec3(-axis.z, 0, axis.x);
        var offset = eye.subtract(feet);
        var options = new ArrayList<Option>();
        for (int extra : new int[]{1, 3, 6, 9}) {
            double forward = Math.max(0, distance - range) + extra;
            if (forward > radius + .75) continue;
            for (int across : new int[]{0, 2, -2, 4, -4, 7, -7, 10, -10}) {
                var goal = ground.apply(feet.add(axis.scale(forward)).add(side.scale(across)));
                if (goal == null || !limits.permits(goal) || Math.abs(goal.y - feet.y) > 1) continue;
                double travel = feet.distanceTo(goal);
                if (travel < 1.25 || travel > radius || goal.add(offset).distanceTo(report) > range - .25) continue;
                // A usable shoulder can beat a slightly shorter exposed route, never the safety vetoes.
                options.add(new Option(goal, travel - (cover.test(goal) ? 4 : 0)));
            }
        }
        options.sort(Comparator.comparingDouble(Option::cost));
        int paths = 0;
        for (var option : options) {
            if (!lane.test(option.goal.add(offset))) continue;
            T path = route.apply(option.goal);
            if (path != null) return new Route<>(option.goal, path);
            if (++paths == MAX_PATHS) break;
        }
        return null;
    }

    private record Lease(UUID member, UUID issuer, UUID focus, CommandState order, String weapon,
                         Mode mode, long start, Foot dest, Path path) {}
    private final Contact contact = new Contact();
    private final java.util.Map<UUID, Long> probes = new java.util.HashMap<>();
    private Lease lease;
    private long enabledAt = -1, retryAt, settleUntil;
    private Vec3 report;

    boolean owns(UUID id) { return lease != null && lease.member.equals(id); }
    boolean deploying(long now) { return lease != null || now < settleUntil; }

    void update(ServerLevel level, Encounter e, long now, boolean free, boolean refused, boolean incoming) {
        probes.keySet().retainAll(e.members.keySet());
        var observed = e.arena && e.rival != null && !e.playerMode() && e.captain != null && e.target != null
                && e.lastSeen != null && e.seenAt >= 0 && now >= e.seenAt && now - e.seenAt <= 12
                && !e.paused() && !e.waiting() && !e.withdrawing() ? e.cover.observed(e.target, now, 12) : null;
        contact.tick(now, e.captain, observed != null, observed == null ? 0 : e.shots(), incoming);
        report = observed == null ? null : new Vec3(observed.x(), observed.y(), observed.z());
        var d = e.directiveFor(now, e.captain != null);
        boolean permitted = free && report != null && authority(now, e.command, d == null ? null : d.tempo(),
                d != null && d.advance());
        if (lease != null && (!permitted || now - lease.start >= TIMEOUT || !lease.issuer.equals(e.captain)
                || !lease.focus.equals(e.target) || !Objects.equals(lease.order, e.command)
                || !e.members.containsKey(lease.member) || lease.mode == Mode.STALEMATE
                && contact.mode(now, false, false, false) != Mode.STALEMATE)) {
            release(level, e, now, "handoff");
        }
        enabledAt = permitted && (lease != null || refused) ? now : -1;
    }

    void release(ServerLevel level, Encounter e, long now, String why) {
        if (lease == null) return;
        var old = lease;
        lease = null;
        retryAt = now + 5;
        var m = e.members.get(old.member);
        var p = m == null ? null : SquadManager.loaded(level, e, old.member);
        if (p != null && p.getNavigation().getPath() == old.path) GunnerBrain.stop(m, p);
        SquadManager.get(level).occupancy.releaseStation(e.id, old.member, old.dest);
        if (m != null) TacticalTrace.log(level, e, m, "SUPPORT_STATION_END", "reason", why, "feet", old.dest);
    }

    private static Foot foot(BlockPos pos) { return new Foot(pos.getX(), pos.getY(), pos.getZ()); }

    private record Survey(ServerLevel level, Encounter e, Pillager p, TerrainMap map, CoverField field,
                          Pillager captain, LongGunStandoff limits, Vec3 report, long now) {
        boolean safe(BlockPos pos) {
            var f = foot(pos);
            return level.hasChunkAt(pos) && field.walkable(f) && HazardSensor.cool(level, pos)
                    && SquadManager.get(level).occupancy.free(e.id, p.getUUID(), null, f, now)
                    && SquadCoordinationPolicy.inCommandRange(true, captain.position().distanceToSqr(Vec3.atBottomCenterOf(pos)));
        }

        Vec3 ground(Vec3 proposed) {
            var pos = BlockPos.containing(proposed);
            int x = pos.getX() - map.originX(), z = pos.getZ() - map.originZ();
            if (!map.ground(x, z) || !map.dryConnected(field.index(foot(p.blockPosition())), map.index(x, z))) return null;
            var goal = new BlockPos(pos.getX(), map.height(x, z), pos.getZ());
            var center = Vec3.atBottomCenterOf(goal);
            return safe(goal) && level.noCollision(p, p.getBoundingBox().move(center.subtract(p.position()))) ? center : null;
        }

        boolean shoulder(Vec3 goal) {
            var b = BlockPos.containing(goal);
            for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var neighbor = b.relative(dir);
                if (level.hasChunkAt(neighbor) && field.hard(neighbor.getX(), b.getY() + 1, neighbor.getZ())) return true;
            }
            return false;
        }

        boolean lane(Vec3 eye) {
            return Perception.loadedBetween(level, eye, report) && FireControl.laneFrom(level, e, p, eye, report);
        }

        boolean valid(Path path, Foot dest) {
            if (path == null || path.isDone() || !path.canReach() || path.getNodeCount() > 40
                    || !dest.equals(foot(path.getNodePos(path.getNodeCount() - 1))) || !limits.permitsPath(path)) return false;
            var from = p.blockPosition();
            for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
                var node = path.getNodePos(i);
                int dx = node.getX() - from.getX(), dz = node.getZ() - from.getZ();
                if (!safe(node) || Math.abs(node.getY() - from.getY()) > 1 || Math.abs(dx) > 1 || Math.abs(dz) > 1
                        || dx != 0 && dz != 0 && (!safe(from.offset(dx, 0, 0)) || !safe(from.offset(0, 0, dz)))) return false;
                from = node;
            }
            return true;
        }

        Path path(Vec3 goal) {
            var pos = BlockPos.containing(goal);
            // Vanilla constructs a navigation region around the mover, not just the straight line.
            int r = (int) Math.ceil(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE)) + 8;
            if (r > 128 || !level.hasChunksAt(p.blockPosition().offset(-r, 0, -r), p.blockPosition().offset(r, 0, r))
                    || !Perception.loadedBetween(level, p.position(), goal)) return null;
            var path = p.getNavigation().createPath(pos, 0);
            return valid(path, foot(pos)) ? path : null;
        }
    }

    boolean run(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean free) {
        boolean continuing = owns(m.id);
        if (enabledAt != now || !continuing && (lease != null || now < retryAt || now < probes.getOrDefault(m.id, 0L)
                || (now + m.slot) % 4 != 0)) return false;
        boolean moving = tryRun(level, e, m, p, now, free, continuing);
        if (!moving && continuing) release(level, e, now, "arrival_or_invalid");
        return moving;
    }

    private boolean tryRun(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                           boolean free, boolean continuing) {
        var d = e.directiveFor(now, true);
        if (!free || m.missingSince >= 0 || !p.isAlive() || p.isNoAi() || m.wounded.active() || m.prone
                || d != null && d.maneuverRoles().contains(m.role) || m.role.needsWarningShot() && !m.warned
                || !continuing && !p.getNavigation().isDone()) return false;
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (g == null || !eligible(m.role, Perception.classify(g.gunId().toString()), free, TeamPhaseDirector.fit(p),
                TeamPhaseDirector.ready(m, p, g, now) || continuing && LeaderlessAdvance.sprintLockOnly(m, g, now),
                g.loadedRounds(), g.reloading() || m.reloadStarted >= 0)) return false;
        var captain = SquadManager.loaded(level, e, e.captain);
        var map = SquadManager.get(level).arena.terrain();
        var feet = p.position();
        if (map == null || captain == null || !captain.isAlive() || captain.isNoAi() || !TeamPhaseDirector.fit(captain)
                || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))
                || !map.ground(p.getBlockX() - map.originX(), p.getBlockZ() - map.originZ())
                || !HazardSensor.cool(level, p.blockPosition())) return false;
        int range = FireControl.range(m.role, e.environment);
        var limits = LongGunStandoff.capture(level, e, m, feet, report, range);
        var survey = new Survey(level, e, p, map, new CoverField(level, map), captain, limits, report, now);
        var eye = p.getEyePosition();
        boolean outside = eye.distanceTo(report) > range;
        if (!outside && survey.lane(eye)) {
            if (continuing) settleUntil = now + 24;
            return false;
        }
        var nav = p.getNavigation();
        if (!continuing) {
            Mode mode = contact.mode(now, screen(level, e, captain, limits), m.shots == 0, outside);
            if (mode == null || !survey.safe(p.blockPosition())) return false;
            retryAt = now + 4;
            probes.put(m.id, now + 16); // A blocked slot must not monopolise every four-tick survey.
            var route = find(mode, feet, eye, report, range, limits, survey::ground, survey::shoulder, survey::lane, survey::path);
            if (route == null) return false;
            var dest = foot(BlockPos.containing(route.goal));
            if (!CoverCoordinator.reserve(level, e, m, CoverOccupancy.STATION, dest, now)) return false;
            GunnerBrain.stop(m, p);
            if (!nav.moveTo(route.path, MovementState.RUN.speedMultiplier()) || !survey.valid(nav.getPath(), dest)) {
                GunnerBrain.stop(m, p);
                SquadManager.get(level).occupancy.releaseStation(e.id, m.id, dest);
                return false;
            }
            lease = new Lease(m.id, e.captain, e.target, e.command, g.gunId().toString(), mode, now, dest, nav.getPath());
            TacticalTrace.log(level, e, m, "SUPPORT_STATION_RUN", "mode", mode, "pos", feet, "goal", route.goal,
                    "focus", TacticalTrace.code(e.target), "range", range, "distance", eye.distanceTo(report));
        } else {
            var goal = CoverField.center(lease.dest);
            if (lease.mode == Mode.FOLLOW_SCREEN && !screen(level, e, captain, limits)
                    || lease.path != nav.getPath() || !lease.weapon.equals(g.gunId().toString()) || !limits.permits(goal)
                    || !survey.valid(lease.path, lease.dest) || goal.add(eye.subtract(feet)).distanceTo(report) > range
                    || !survey.lane(goal.add(eye.subtract(feet))) || !SquadManager.get(level).occupancy.owns(e.id, m.id, lease.dest, false, now)
                    || !CoverCoordinator.reserve(level, e, m, CoverOccupancy.STATION, lease.dest, now)) return false;
        }
        TeamPhaseDirector.lower(m, p);
        GunnerBrain.movement(m, p, MovementState.RUN);
        p.getLookControl().setLookAt(report.x, report.y, report.z, 30, 25);
        return true;
    }

    private static boolean screen(ServerLevel level, Encounter e, Pillager captain, LongGunStandoff limits) {
        for (var a : e.members.values()) {
            if (a.role != Role.ASSAULTER && a.role != Role.SHOTGUNNER || a.missingSince >= 0 || a.wounded.active()) continue;
            var ally = SquadManager.loaded(level, e, a.id);
            if (ally != null && ally.isAlive() && !ally.isNoAi() && TeamPhaseDirector.fit(ally)
                    && ally.position().subtract(captain.position()).dot(limits.front()) >= 5) return true;
        }
        return false;
    }
}
