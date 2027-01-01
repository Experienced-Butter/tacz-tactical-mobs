package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.core.team.TeamPhasePlan.Duty;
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

/** One revocable movement lease, never a shooting duty or a floor receipt. */
final class SupportStation {
    static final int SILENCE = 80, FOLLOW = 8, MAX_PATHS = 3, TIMEOUT = 110;
    enum Mode { FOLLOW_SCREEN, STALEMATE, RELAY, RECONTACT }

    // Only movement may outlive a single visual scan. Never use this memory as an aim point.
    static final class Gap {
        private UUID captain, focus;
        private Vec3 point;
        private long seen = -1, last = -1, quiet;
        private int shots;

        Vec3 observe(long now, UUID issuer, UUID target, Vec3 visual, long visualAt, int fired, boolean incoming) {
            if (issuer == null || !issuer.equals(captain) || last != now - 1 || incoming || fired != shots) quiet = now;
            if (issuer == null || !issuer.equals(captain) || target == null || !target.equals(focus)
                    || last != now - 1) point = null;
            captain = issuer;
            focus = target;
            last = now;
            shots = fired;
            if (visual != null && visualAt >= 0 && visualAt <= now) { point = visual; seen = visualAt; }
            return issuer != null && target != null && now - quiet >= 40 && now - seen <= 48 ? point : null;
        }
    }

    static boolean distant(double distance, int range, boolean team, boolean assigned, boolean allowed) {
        return allowed && team && !assigned && range > 2 && Double.isFinite(distance) && distance > range + 1;
    }

    // An order refresh cannot turn an old shot into a new one, nor extend a route's deadline.
    static boolean renews(Mode mode, long elapsed, boolean sameIssuer, boolean permitted, boolean changed) {
        return sameIssuer && permitted && elapsed >= 0 && elapsed < TIMEOUT
                && (!changed || mode == Mode.RELAY || mode == Mode.RECONTACT || mode == Mode.STALEMATE);
    }

    static Vec3 lookPoint(Mode mode, Vec3 visual, Vec3 destination) {
        return mode == Mode.RECONTACT ? destination : visual;
    }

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

        // Recent fire is precisely when the other gun can bound. Do not make a gun's
        // first shot permanently disqualify it, or reset this clock on each burst.
        boolean relay(long now, double screenLead, boolean usableHere) {
            return issuer != null && last == now && now - since >= FOLLOW && !usableHere
                    && Double.isFinite(screenLead) && screenLead >= 10;
        }
    }

    static boolean spare(Duty duty, boolean currentHold, boolean liveFloorWithoutMover) {
        return duty == Duty.OVERWATCH && currentHold && liveFloorWithoutMover;
    }

    // A fit but pinned/reloading outlier must not extend the bound past the acting screen.
    static LongGunStandoff screened(LongGunStandoff limits, double lead) {
        return new LongGunStandoff(limits.origin(), limits.front(), Math.min(limits.lead(), Math.max(0, lead - 2)),
                limits.radius(), limits.focus(), limits.reports());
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
        return find(mode, feet, eye, report, range, limits, ground, cover, lane, route, null);
    }

    static <T> Route<T> find(Mode mode, Vec3 feet, Vec3 eye, Vec3 report, int range, LongGunStandoff limits,
                             Function<Vec3, Vec3> ground, Predicate<Vec3> cover, Predicate<Vec3> lane,
                             Function<Vec3, T> route, Vec3 pivot) {
        if (mode == null || report == null || limits == null || range <= 2) return null;
        var delta = report.subtract(eye);
        double distance = delta.length();
        boolean relay = mode == Mode.RELAY;
        int radius = mode == Mode.FOLLOW_SCREEN ? 16 : relay ? 24 : 30;
        if (!Double.isFinite(distance) || distance > range + radius || delta.horizontalDistance() < 2
                || mode == Mode.FOLLOW_SCREEN && distance <= range) return null;
        var axis = new Vec3(delta.x, 0, delta.z).normalize();
        var side = new Vec3(-axis.z, 0, axis.x);
        var offset = eye.subtract(feet);
        var options = new ArrayList<Option>();
        double deficit = Math.max(0, distance - range);
        boolean bound = mode == Mode.RECONTACT;
        int[] margins = relay ? new int[]{1, 3, 5, 8, 12, 16, 20}
                : bound ? new int[]{2, 4, 6, 8, 10, 12, 14, 16} : new int[]{1, 3, 6, 9};
        for (int extra : margins) {
            double forward = deficit + extra;
            if (forward > radius + .75) continue;
            for (int across : new int[]{0, 2, -2, 4, -4, 7, -7, 10, -10}) {
                var goal = ground.apply(feet.add(axis.scale(forward)).add(side.scale(across)));
                if (goal == null || !limits.permits(goal) || Math.abs(goal.y - feet.y) > 1) continue;
                double travel = feet.distanceTo(goal);
                if (travel < 1.25 || travel > radius || goal.add(offset).distanceTo(report) > range - .25) continue;
                if (relay && goal.subtract(feet).dot(limits.front()) < 3) continue;
                // Prefer a real shoulder and a few blocks of range margin; an open
                // field is a legal fallback but the enemy face of a wall never is.
                double cost = relay ? travel + Math.max(0, 5 - extra) * 2 : travel;
                if (pivot != null) {
                    if (goal.distanceToSqr(pivot) < 4 || !ForwardHold.bounded(goal, pivot, report)) continue;
                    cost += 2 * goal.distanceTo(pivot);
                }
                options.add(new Option(goal, cost - (cover.test(goal) ? bound ? 32 : relay ? 14 : 4 : 0)));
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
                         Mode mode, long plan, long start, Foot dest, Path path) {}
    private final Contact contact = new Contact();
    private final Gap gap = new Gap();
    private final java.util.Map<UUID, Long> probes = new java.util.HashMap<>();
    private Lease lease;
    private long enabledAt = -1, retryAt, settleUntil;
    private long phase = -1;
    private boolean legacy, regroup, normal;
    private Vec3 report;

    boolean owns(UUID id) { return lease != null && lease.member.equals(id); }
    boolean walking(UUID id) { return owns(id) && lease.mode == Mode.RELAY && lease.plan < 0; }
    boolean deploying(long now) { return lease != null || now < settleUntil; }

    void update(ServerLevel level, Encounter e, long now, boolean free, boolean recovery, boolean refused, boolean incoming, long plan) {
        probes.keySet().retainAll(e.members.keySet());
        var observed = e.arena && e.rival != null && !e.playerMode() && e.captain != null && e.target != null
                && e.lastSeen != null && e.seenAt >= 0 && now >= e.seenAt && now - e.seenAt <= 12
                && !e.paused() && !e.waiting() && !e.withdrawing() ? e.cover.observed(e.target, now, 12) : null;
        contact.tick(now, e.captain, observed != null, observed == null ? 0 : e.shots(), incoming);
        report = observed == null ? null : new Vec3(observed.x(), observed.y(), observed.z());
        var d = e.directiveFor(now, e.captain != null);
        normal = free && report != null && authority(now, e.command, d == null ? null : d.tempo(),
                d != null && d.advance());
        Vec3 last = gap.observe(now, e.captain, e.target, report,
                observed == null ? -1 : e.cover.visualTick(e.target), e.shots(), incoming);
        regroup = recovery && plan < 0 && last != null && e.rival != null && !e.playerMode() && !e.withdrawing();
        if (regroup && report == null) report = last;
        phase = plan;
        legacy = plan < 0 && refused;
        if (lease != null) {
            boolean allowed = lease.mode == Mode.RECONTACT ? regroup : normal;
            boolean changed = lease.plan != plan || !lease.focus.equals(e.target) || !Objects.equals(lease.order, e.command);
            String reason = !lease.issuer.equals(e.captain) || !e.members.containsKey(lease.member) ? "roster"
                    : now - lease.start >= TIMEOUT ? "timeout" : !allowed ? "authority_or_report"
                    : !renews(lease.mode, now - lease.start, lease.issuer.equals(e.captain), allowed, changed)
                    || lease.mode == Mode.STALEMATE && plan >= 0 ? "handoff"
                    : lease.mode == Mode.STALEMATE && contact.mode(now, false, false, false) != Mode.STALEMATE
                    ? "fire_resumed" : null;
            if (reason != null) release(level, e, now, reason);
            // Rebind only the movement. tryRun rechecks the new duty, live floor/partner,
            // screen, weapon, path, endpoint and lane before a single step or round.
            else if (changed)
                lease = new Lease(lease.member, lease.issuer, e.target, e.command, lease.weapon, lease.mode,
                        plan, lease.start, lease.dest, lease.path);
        }
        enabledAt = normal || regroup ? now : -1;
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
        if (m != null) TacticalTrace.log(level, e, m, "SUPPORT_STATION_END", "reason", why, "feet", old.dest,
                "mode", old.mode, "elapsed", now - old.start, "pos", p == null ? null : p.position());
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
            return safe(goal) && level.noCollision(p, p.getBoundingBox().move(center.subtract(p.position())))
                    && CoverFront.station(field, p.position(), center, report) ? center : null;
        }

        boolean shoulder(Vec3 goal) {
            return CoverFront.protectedAt(field, goal, report);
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

    boolean run(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean free,
                Predicate<Vec3> backed) {
        boolean continuing = owns(m.id);
        if (enabledAt != now || !continuing && (lease != null || now < retryAt || now < probes.getOrDefault(m.id, 0L)
                || (now + m.slot) % 4 != 0)) return false;
        boolean moving = tryRun(level, e, m, p, now, free, continuing, backed);
        if (!moving && continuing) release(level, e, now, settleUntil == now + 24 ? "arrived" : "invalid");
        return moving;
    }

    private boolean tryRun(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                           boolean free, boolean continuing, Predicate<Vec3> backed) {
        var d = e.directiveFor(now, true);
        int range = FireControl.range(m.role, e.environment);
        boolean bound = continuing ? lease.mode == Mode.RECONTACT : distant(p.getEyePosition().distanceTo(report),
                range, e.members.size() >= 2, phase >= 0, regroup);
        if (!free || m.id.equals(e.captain) && !bound || m.missingSince >= 0 || !p.isAlive() || p.isNoAi() || m.wounded.active() || m.prone
                || m.peek != null || m.hurtUntil > now || TeamPhaseDirector.pinned(m, now)
                || m.sight != null && m.sightAt >= 0 && now >= m.sightAt && now - m.sightAt <= 10
                && p.position().distanceToSqr(m.sight) <= 12 * 12
                || !bound && phase >= 0 && d != null && d.maneuverRoles().contains(m.role) || m.role.needsWarningShot() && !m.warned
                || !continuing && !p.getNavigation().isDone() && !(bound && m.terrain.searching())) return false;
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (g == null || g.prone() || g.gunId() == null || !g.gunId().toString().equals(m.weapon)
                || !eligible(bound && m.role == Role.CAPTAIN ? Role.RIFLEMAN : m.role,
                Perception.classify(g.gunId().toString()), free, TeamPhaseDirector.fit(p),
                TeamPhaseDirector.ready(m, p, g, now) || continuing && (walking(m.id)
                        ? TeamPhaseDirector.operable(m, g) && !p.isSprinting() && (now < m.nextShot || g.shootCooldownMs() > 0)
                        : LeaderlessAdvance.sprintLockOnly(m, g, now)),
                g.loadedRounds(), g.reloading() || m.reloadStarted >= 0)) return false;
        var captain = SquadManager.loaded(level, e, e.captain);
        var map = SquadManager.get(level).arena.terrain();
        var feet = p.position();
        if (map == null || captain == null || !captain.isAlive() || captain.isNoAi() || !TeamPhaseDirector.fit(captain)
                || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))
                || !map.ground(p.getBlockX() - map.originX(), p.getBlockZ() - map.originZ())
                || !HazardSensor.cool(level, p.blockPosition())) return false;
        if (bound && e.members.values().stream().noneMatch(a -> {
            if (a == m || a.wounded.active() || a.missingSince >= 0 || a.reloadStarted >= 0 || a.needsDraw
                    || a.hurtUntil > now || TeamPhaseDirector.pinned(a, now) || a.terrain.stepping()) return false;
            var ally = SquadManager.loaded(level, e, a.id);
            if (ally == null || !ally.isAlive() || ally.isNoAi() || !TeamPhaseDirector.fit(ally)
                    || !ally.getNavigation().isDone() || ally.isSprinting() || !SquadCoordinationPolicy.inCommandRange(true, ally.distanceToSqr(p))) return false;
            var gun = TaczGunAdapter.snapshot(ally).orElse(null);
            return gun != null && gun.gunId() != null && gun.gunId().toString().equals(a.weapon)
                    && TeamPhaseDirector.ready(a, ally, gun, now) && !gun.reloading() && gun.loadedRounds() > 0;
        })) return false;
        var limits = LongGunStandoff.capture(level, e, m, feet, report, range);
        double lead = screenLead(level, e, captain, limits, now);
        if (continuing ? lease.mode == Mode.RELAY : lead >= 10) limits = screened(limits, lead);
        var survey = new Survey(level, e, p, map, new CoverField(level, map), captain, limits, report, now);
        var eye = p.getEyePosition();
        boolean outside = eye.distanceTo(report) > range;
        boolean useful = !outside && survey.lane(eye) && CoverFront.station(survey.field, feet, feet, report);
        Vec3 pivot = !continuing && normal && lead >= 10 ? pivot(level, e, survey, now) : null;
        boolean follow = pivot != null && !survey.shoulder(feet) && feet.distanceToSqr(pivot) >= 144;
        if (useful && !follow && (!continuing || lease.mode != Mode.RELAY && lease.mode != Mode.RECONTACT
                || feet.distanceToSqr(CoverField.center(lease.dest)) <= .64)) {
            if (continuing) {
                settleUntil = now + 24;
                probes.put(m.id, settleUntil);
            }
            return false;
        }
        var nav = p.getNavigation();
        if (!continuing) {
            Mode mode = normal && !m.id.equals(e.captain) && contact.relay(now, lead, useful && !follow) && backed.test(report)
                    ? Mode.RELAY : bound ? Mode.RECONTACT
                    : !useful && normal && legacy ? contact.mode(now, lead > 0, m.shots == 0, outside) : null;
            if (mode == null || !survey.safe(p.blockPosition())) return false;
            retryAt = now + 4;
            probes.put(m.id, now + 16); // A blocked slot must not monopolise every four-tick survey.
            OpenProne.release(p);
            eye = p.getEyePosition();
            var route = find(mode, feet, eye, report, range, limits, survey::ground, survey::shoulder,
                    survey::lane, survey::path, pivot);
            if (route == null) return false;
            var dest = foot(BlockPos.containing(route.goal));
            if (!CoverCoordinator.reserve(level, e, m, CoverOccupancy.STATION, dest, now)) return false;
            GunnerBrain.stop(m, p);
            var gait = mode == Mode.RELAY && phase < 0 ? MovementState.WALK : MovementState.RUN;
            if (!nav.moveTo(route.path, gait.speedMultiplier()) || !survey.valid(nav.getPath(), dest)) {
                GunnerBrain.stop(m, p);
                SquadManager.get(level).occupancy.releaseStation(e.id, m.id, dest);
                return false;
            }
            lease = new Lease(m.id, e.captain, e.target, e.command, g.gunId().toString(), mode, phase, now, dest, nav.getPath());
            TacticalTrace.log(level, e, m, "SUPPORT_STATION_RUN", "mode", mode, "pos", feet, "goal", route.goal,
                    "focus", TacticalTrace.code(e.target), "range", range, "distance", eye.distanceTo(report),
                    "plan", phase, "gait", gait, "lead", lead, "protected", survey.shoulder(route.goal), "pivot", pivot);
        } else {
            var goal = CoverField.center(lease.dest);
            if (lease.mode == Mode.FOLLOW_SCREEN && lead <= 0
                    || lease.mode == Mode.RELAY && (lead < 2 || !backed.test(report))
                    || lease.path != nav.getPath() || !lease.weapon.equals(g.gunId().toString()) || !limits.permits(goal)
                    || !CoverFront.station(survey.field, feet, goal, report)
                    || !survey.valid(lease.path, lease.dest) || goal.add(eye.subtract(feet)).distanceTo(report) > range
                    || !survey.lane(goal.add(eye.subtract(feet))) || !SquadManager.get(level).occupancy.owns(e.id, m.id, lease.dest, false, now)
                    || !CoverCoordinator.reserve(level, e, m, CoverOccupancy.STATION, lease.dest, now)) return false;
        }
        if (!walking(m.id)) TeamPhaseDirector.lower(m, p);
        nav.setSpeedModifier((walking(m.id) ? MovementState.WALK : MovementState.RUN).speedMultiplier());
        GunnerBrain.movement(m, p, walking(m.id) ? MovementState.WALK : MovementState.RUN);
        var look = lookPoint(lease.mode, report, CoverField.center(lease.dest));
        p.getLookControl().setLookAt(look.x, look.y, look.z, 30, 25);
        return true;
    }

    private static Vec3 pivot(ServerLevel level, Encounter e, Survey survey, long now) {
        for (var a : e.members.values()) {
            if (a.role != Role.ASSAULTER && a.role != Role.SHOTGUNNER || a.missingSince >= 0
                    || a.hurtUntil > now || TeamPhaseDirector.pinned(a, now)) continue;
            var ally = SquadManager.loaded(level, e, a.id);
            if (ally == null || !ally.isAlive() || ally.isNoAi() || !TeamPhaseDirector.fit(ally)) continue;
            var point = e.shortRange.pivot(e, a, ally, survey.field, survey.report, now);
            if (point != null && point.subtract(survey.limits.origin()).dot(survey.limits.front()) >= 10) return point;
        }
        return null;
    }

    private static double screenLead(ServerLevel level, Encounter e, Pillager captain, LongGunStandoff limits, long now) {
        double lead = 0;
        for (var a : e.members.values()) {
            if (a.role != Role.ASSAULTER && a.role != Role.SHOTGUNNER || a.missingSince >= 0 || a.wounded.active()
                    || a.reloadStarted >= 0 || a.hurtUntil > now || TeamPhaseDirector.pinned(a, now)) continue;
            var ally = SquadManager.loaded(level, e, a.id);
            if (ally != null && ally.isAlive() && !ally.isNoAi() && TeamPhaseDirector.fit(ally)
                    && ally.position().subtract(captain.position()).dot(limits.front()) >= 5)
                lead = Math.max(lead, ally.position().subtract(limits.origin()).dot(limits.front()));
        }
        return lead;
    }
}
