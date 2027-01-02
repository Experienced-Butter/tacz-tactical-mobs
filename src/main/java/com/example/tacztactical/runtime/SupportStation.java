package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverSide;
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
    enum Mode { FOLLOW_SCREEN, STALEMATE, RELAY, RECONTACT, LATE_RANGE }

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
        return mode == Mode.RECONTACT || mode == Mode.LATE_RANGE || visual == null ? destination : visual;
    }

    // Departure plan fixes the gait (and its real sprint/shot cooldown), not today's fire authority.
    // A missed scan never writes a visual, changes focus, or buys another 110 ticks.
    record Leg(Mode mode, long start, long departurePlan, UUID issuer, UUID focus, Vec3 point,
               CommandState order, int shots, boolean screened) {
        String stop(long now, UUID captain, UUID target, CommandState command, long plan,
                    boolean safe, boolean normal, boolean incoming, int fired) {
            if (!issuer.equals(captain)) return "roster";
            if (now < start || now - start >= TIMEOUT) return "timeout";
            if (!safe || point == null) return "safety";
            // Refreshes of the FLANK order are common in a command gap. They cannot extend
            // this leg, switch targets, or take precedence over an actual assignment.
            if (mode == Mode.LATE_RANGE) {
                if (incoming || fired != shots) return "fire_resumed";
                return plan < 0 && focus.equals(target) ? null : "handoff";
            }
            if (mode == Mode.STALEMATE && (incoming || fired != shots)) return "fire_resumed";
            boolean changed = departurePlan != plan || !focus.equals(target) || !Objects.equals(order, command);
            return renews(mode, now - start, issuer.equals(captain), normal || mode != Mode.FOLLOW_SCREEN, changed)
                    ? null : "handoff";
        }

        Leg observe(UUID target, Vec3 visual) {
            if (target == null || visual == null || target.equals(focus) && visual.equals(point)) return this;
            return new Leg(mode, start, departurePlan, issuer, target, visual, order, shots, screened);
        }

        boolean walking() { return mode == Mode.RELAY && departurePlan < 0; }

        boolean mayCover(long plan, boolean normal, boolean available) {
            return walking() && plan < 0 && normal && available;
        }
    }

    static boolean dispatch(Mode active, boolean available, boolean clear, boolean planned, boolean sparePost) {
        if (!clear) return false;
        if (active == Mode.LATE_RANGE) return available && !planned;
        if (active == null || active == Mode.FOLLOW_SCREEN) return available;
        return !planned || sparePost;
    }

    static String routeFailure(boolean screened, double lead, boolean backed, boolean path,
                               boolean owns, boolean behindFront) {
        if (screened && !(lead >= 2)) return "screen";
        if (!backed) return "support";
        if (!owns) return "occupancy";
        if (!behindFront) return "front";
        return path ? null : "path";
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
        return find(mode, feet, eye, report, range, limits, ground, cover, lane, route, pivot, java.util.List.of());
    }

    static <T> Route<T> find(Mode mode, Vec3 feet, Vec3 eye, Vec3 report, int range, LongGunStandoff limits,
                             Function<Vec3, Vec3> ground, Predicate<Vec3> cover, Predicate<Vec3> lane,
                             Function<Vec3, T> route, Vec3 pivot, java.util.List<MachineGunCoordinator.Peer> peers) {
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
                double spacing = MachineGunCoordinator.spacing(goal, report, peers);
                if (!Double.isFinite(spacing)) continue;
                options.add(new Option(goal, cost + spacing - (cover.test(goal) ? bound ? 32 : relay ? 14 : 4 : 0)));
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

    private record Lease(UUID member, String weapon, Leg leg, Foot dest, Path path, Vec3 pivot, boolean slope) {}
    private final Contact contact = new Contact();
    private final Gap gap = new Gap();
    private final java.util.Map<UUID, Long> probes = new java.util.HashMap<>();
    private final MachineGunCoordinator.Turns turns = new MachineGunCoordinator.Turns();
    private Lease lease;
    private long enabledAt = -1, retryAt, settleUntil;
    private long phase = -1;
    private boolean legacy, regroup, normal, lateRange, freshRecovery;
    private Vec3 departurePoint;
    private boolean mayCover;
    private String failure;

    boolean owns(UUID id) { return lease != null && lease.member.equals(id); }
    boolean walking(UUID id) { return owns(id) && lease.leg.walking(); }
    boolean covering(UUID id) { return owns(id) && mayCover; }
    UUID focus(UUID id) { return owns(id) ? lease.leg.focus : null; }
    boolean deploying(long now) { return lease != null || now < settleUntil; }

    void update(ServerLevel level, Encounter e, long now, boolean free, boolean recovery, boolean refused,
                boolean incoming, long plan, boolean transitSafe, boolean lateIdle) {
        probes.keySet().retainAll(e.members.keySet());
        mayCover = false;
        var observed = e.arena && e.rival != null && !e.playerMode() && e.captain != null && e.target != null
                && e.lastSeen != null && e.seenAt >= 0 && now >= e.seenAt && now - e.seenAt <= 12
                && !e.paused() && !e.waiting() && !e.withdrawing() ? e.cover.observed(e.target, now, 12) : null;
        contact.tick(now, e.captain, observed != null, observed == null ? 0 : e.shots(), incoming);
        Vec3 visual = observed == null ? null : new Vec3(observed.x(), observed.y(), observed.z());
        var d = e.directiveFor(now, e.captain != null);
        // Unlike RECONTACT this does not need a recent formal rejection. NO_COMMANDER
        // never runs the planner. The captain's id is a roster key, not firing authority.
        lateRange = lateIdle && visual != null && plan < 0 && !incoming && transitSafe
                && LateRangeRecovery.roster(e.members.size(), e.members.values().stream().anyMatch(m ->
                        !LateRangeRecovery.longRole(m.role) || m.weapon == null || Perception.classify(m.weapon) == WeaponCategory.CLOSE),
                e.shots(), now >= settleUntil, contact.mode(now, false, false, true) == Mode.STALEMATE)
                && SquadManager.get(level).arena.terrainCovers(visual);
        normal = free && visual != null && authority(now, e.command, d == null ? null : d.tempo(),
                d != null && d.advance());
        Vec3 last = gap.observe(now, e.captain, e.target, visual,
                observed == null ? -1 : e.cover.visualTick(e.target), e.shots(), incoming);
        regroup = recovery && plan < 0 && last != null && e.rival != null && !e.playerMode() && !e.withdrawing();
        freshRecovery = regroup && visual != null && !incoming && transitSafe && now >= settleUntil;
        departurePoint = visual != null ? visual : regroup ? last : null;
        phase = plan;
        legacy = plan < 0 && refused;
        if (lease != null) {
            var member = e.members.get(lease.member);
            boolean safe = transitSafe && e.arena && e.rival != null && !e.playerMode() && !e.paused()
                    && !e.waiting() && !e.withdrawing() && e.members.size() >= 2
                    && (d == null || d.tempo() != Tempo.DEFENSIVE)
                    && (e.command == null || e.command.type() != OrderType.WITHDRAW_TEAM
                    && e.command.type() != OrderType.WITHDRAW_REAR);
            if (lease.leg.mode == Mode.LATE_RANGE && !lateRange) safe = false;
            String reason = member == null || member.missingSince >= 0 ? "roster"
                    : lease.leg.stop(now, e.captain, e.target, e.command, plan, safe, normal, incoming, e.shots());
            if (reason != null) release(level, e, now, reason);
            else {
                var next = lease.leg.observe(e.target, visual);
                if (next != lease.leg) lease = new Lease(lease.member, lease.weapon, next, lease.dest, lease.path, lease.pivot, lease.slope);
            }
        }
        enabledAt = lease != null || normal || regroup || lateRange ? now : -1;
    }

    void release(ServerLevel level, Encounter e, long now, String why) {
        if (lease == null) return;
        var old = lease;
        lease = null;
        retryAt = now + 5;
        var m = e.members.get(old.member);
        var p = m == null ? null : SquadManager.loaded(level, e, old.member);
        if (p != null && p.getNavigation().getPath() == old.path) {
            TeamPhaseDirector.lower(m, p);
            GunnerBrain.stop(m, p);
        }
        SquadManager.get(level).occupancy.releaseStation(e.id, old.member, old.dest);
        if (m != null) TacticalTrace.log(level, e, m, "SUPPORT_STATION_END", "reason", why, "feet", old.dest,
                "mode", old.leg.mode, "elapsed", now - old.leg.start, "pos", p == null ? null : p.position());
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

    boolean run(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean available,
                boolean clear, boolean sparePost, Predicate<Vec3> backed) {
        boolean continuing = owns(m.id);
        if (enabledAt != now) return false;
        boolean permitted = dispatch(continuing ? lease.leg.mode : null, available, clear, phase >= 0, sparePost);
        if (!continuing) {
            long retry = probes.getOrDefault(m.id, 0L);
            if (!permitted || now < retry) return false;
            boolean due = probeSlot(lease != null, now, m.slot, retryAt, retry);
            if (MachineGunCoordinator.paired(e, m)) {
                boolean granted = turns.probe(m.id, now, due);
                if (due || lease != null && (now + m.slot) % 4 == 0)
                    e.phase.machineGuns.trace(level, e, m, now, granted ? "MG_STATION_PROBE" : "MG_STATION_WAIT",
                            "reason", granted ? "turn" : lease != null ? "lease" : "fifo");
                if (!granted) return false;
            } else if (!due) return false;
        }
        failure = permitted ? "member" : "duty";
        boolean moving = permitted && tryRun(level, e, m, p, now, available, continuing, backed);
        if (!moving && continuing) {
            boolean arrived = settleUntil == now + 24;
            release(level, e, now, arrived ? "arrived" : failure);
            // Do not fall through into another movement/aim request on a blind arrival tick.
            return arrived && !normal;
        }
        return moving;
    }

    static boolean probeSlot(boolean occupied, long now, int slot, long retryAt, long memberRetry) {
        return !occupied && now >= retryAt && now >= memberRetry && (now + slot) % 4 == 0;
    }

    private boolean tryRun(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                           boolean available, boolean continuing, Predicate<Vec3> backed) {
        Vec3 report = continuing ? lease.leg.point : departurePoint;
        if (report == null) return false;
        var d = e.directiveFor(now, true);
        int range = FireControl.range(m.role, e.environment);
        boolean late = continuing ? lease.leg.mode == Mode.LATE_RANGE : lateRange;
        if (late && !continuing && e.awaitingDirective(now, true)) return false;
        boolean bound = continuing ? lease.leg.mode == Mode.RECONTACT : distant(p.getEyePosition().distanceTo(report),
                range, e.members.size() >= 2, phase >= 0, regroup);
        if (m.id.equals(e.captain) && !bound && !late || m.missingSince >= 0 || !p.isAlive() || p.isNoAi() || m.wounded.active() || m.prone
                || m.peek != null || m.hurtUntil > now || TeamPhaseDirector.pinned(m, now)
                || m.sight != null && m.sightAt >= 0 && now >= m.sightAt && now - m.sightAt <= 10
                && p.position().distanceToSqr(m.sight) <= 12 * 12
                || !bound && phase >= 0 && d != null && d.maneuverRoles().contains(m.role) || m.role.needsWarningShot() && !m.warned
                || !continuing && !p.getNavigation().isDone() && !((bound || late) && m.terrain.searching())) return false;
        failure = "weapon";
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (g == null || g.prone() || g.gunId() == null || !g.gunId().toString().equals(m.weapon)) return false;
        boolean ready = TeamPhaseDirector.ready(m, p, g, now) || continuing && (walking(m.id)
                ? TeamPhaseDirector.operable(m, g) && !p.isSprinting() && (now < m.nextShot || g.shootCooldownMs() > 0)
                : LeaderlessAdvance.sprintLockOnly(m, g, now));
        var category = Perception.classify(m.weapon);
        boolean reload = g.reloading() || m.reloadStarted >= 0;
        if (late ? !LateRangeRecovery.equipped(m.role, category, TeamPhaseDirector.fit(p), ready, g.loadedRounds(),
                reload, now < e.threatUntil)
                : !eligible(bound && m.role == Role.CAPTAIN ? Role.RIFLEMAN : m.role, category, true,
                TeamPhaseDirector.fit(p), ready, g.loadedRounds(), reload)) return false;
        failure = "command_or_terrain";
        var captain = SquadManager.loaded(level, e, e.captain);
        var map = SquadManager.get(level).arena.terrain();
        var feet = p.position();
        if (map == null || captain == null || !captain.isAlive() || captain.isNoAi() || !late && !TeamPhaseDirector.fit(captain)
                || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))
                || !map.ground(p.getBlockX() - map.originX(), p.getBlockZ() - map.originZ())
                || !HazardSensor.cool(level, p.blockPosition())) return false;
        failure = "partner";
        if (late && !continuing && !LateRangeRecovery.stranded(level, e, report, now)) return false;
        if (!late && (bound || continuing && lease.leg.mode == Mode.STALEMATE) && !hasPartner(level, e, m, p, now)) return false;
        var limits = LongGunStandoff.capture(level, e, m, feet, report, range);
        double lead = screenLead(level, e, captain, limits, now);
        if (continuing ? lease.leg.screened : lead >= 10) limits = screened(limits, lead);
        var survey = new Survey(level, e, p, map, new CoverField(level, map), captain, limits, report, now);
        var eye = p.getEyePosition();
        if (continuing && lease.slope && (!CoverSide.screenedStep(survey.field, lease.dest, CoverFront.point(report))
                || !limits.permits(CoverField.center(lease.dest)))) {
            failure = "lost_slope";
            return false;
        }
        boolean outside = eye.distanceTo(report) > range;
        boolean useful = !outside && survey.lane(eye) && CoverFront.station(survey.field, feet, feet, report);
        Vec3 pivot = !continuing && normal && lead >= 10 ? pivot(level, e, survey, now) : null;
        boolean follow = pivot != null && !survey.shoulder(feet) && feet.distanceToSqr(pivot) >= 144;
        // Crossing the range edge in open ground is not an arrival. Finish at the reserved shoulder.
        boolean atStation = !continuing || (late
                ? foot(p.blockPosition()).equals(lease.dest) && survey.shoulder(feet)
                : lease.leg.mode != Mode.RELAY && lease.leg.mode != Mode.RECONTACT
                        || feet.distanceToSqr(CoverField.center(lease.dest)) <= .64);
        if (continuing) {
            Vec3 station = useful && !follow && atStation ? feet : CoverField.center(lease.dest);
            String conflict = MachineGunCoordinator.renewedConflict(level, e, m, station, report);
            if (conflict != null) {
                failure = "mg_" + conflict;
                e.phase.machineGuns.trace(level, e, m, now, "MG_STATION_RELEASE", "reason", conflict);
                return false;
            }
        }
        if (useful && !follow && atStation) {
            if (continuing) {
                failure = "occupancy";
                if (!survey.safe(p.blockPosition()) || !SquadManager.get(level).occupancy.owns(e.id, m.id, lease.dest, false, now)) return false;
                settleUntil = now + 24;
                probes.put(m.id, settleUntil);
            }
            return false;
        }
        var nav = p.getNavigation();
        if (!continuing) {
            Mode mode = late ? Mode.LATE_RANGE : normal && !m.id.equals(e.captain) && contact.relay(now, lead, useful && !follow) && backed.test(report)
                    ? Mode.RELAY : bound ? Mode.RECONTACT
                    : !useful && normal && legacy ? contact.mode(now, lead > 0, m.shots == 0, outside) : null;
            if (mode == null || !survey.safe(p.blockPosition())
                    || mode == Mode.STALEMATE && !hasPartner(level, e, m, p, now)) return false;
            var peers = MachineGunCoordinator.peers(level, e, m, now);
            if (!peers.isEmpty() && peers.stream().noneMatch(MachineGunCoordinator.Peer::covering)
                    && (!outside && survey.lane(eye) || FireControl.clearShot(level, e, m, p, now))) {
                e.phase.machineGuns.trace(level, e, m, now, "MG_STATION_WAIT", "reason", "last_lane");
                return false;
            }
            Function<Vec3, Vec3> separated = proposed -> {
                var goal = survey.ground(proposed);
                if (goal == null || peers.isEmpty()) return goal;
                String conflict = MachineGunCoordinator.conflict(goal, report, peers);
                if (conflict == null) return goal;
                e.phase.machineGuns.trace(level, e, m, now, "MG_STATION_REJECT", "reason", conflict);
                return null;
            };
            retryAt = now + 4;
            probes.put(m.id, now + 16); // A blocked slot must not monopolise every four-tick survey.
            OpenProne.release(p);
            eye = p.getEyePosition();
            int[] remaining = {MAX_PATHS};
            Function<Vec3, Path> checked = goal -> remaining[0]-- > 0 ? survey.path(goal) : null;
            var route = late ? LateRangeRecovery.find(survey.field, feet, eye, report, range, limits,
                    separated, survey::lane, survey::path)
                    : find(mode, feet, eye, report, range, limits, separated, survey::shoulder,
                            survey::lane, checked, pivot, peers);
            // Same single lease and physical screen as the ordinary route. Never promote the
            // captain or a remembered contact, and never budget another MAX_PATHS attempts.
            boolean slope = route == null && bound && !late && freshRecovery && remaining[0] > 0
                    && !m.id.equals(e.captain) && (mode == Mode.RECONTACT || mode == Mode.RELAY)
                    && limits.lead() > 0 && report.subtract(feet).horizontalDistance() <= range + HillBound.MAX_TRAVEL;
            if (slope) {
                double speed = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                        * (mode == Mode.RELAY ? MovementState.WALK : MovementState.RUN).speedMultiplier();
                route = HillBound.station(survey.field, survey.field.slopeSteps(foot(p.blockPosition())),
                        feet, eye, report, range, limits, pivot, separated, survey::lane, goal -> {
                            if (mode == Mode.RELAY && goal.subtract(feet).dot(survey.limits.front()) < 3) return null;
                            var path = checked.apply(goal);
                            return HillBound.timely(path, feet, speed, TIMEOUT) ? path : null;
                        });
            }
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
            var leg = new Leg(mode, now, phase, e.captain, e.target, report, e.command, e.shots(), lead >= 10);
            lease = new Lease(m.id, g.gunId().toString(), leg, dest, nav.getPath(), pivot, slope);
            if (!peers.isEmpty()) TacticalTrace.log(level, e, m, "MG_STATION", "feet", dest,
                    "peers", peers.size(), "mode", mode, "spacingCost", MachineGunCoordinator.spacing(route.goal, report, peers));
            TacticalTrace.log(level, e, m, "SUPPORT_STATION_RUN", "mode", mode, "pos", feet, "goal", route.goal,
                    "focus", TacticalTrace.code(e.target), "range", range, "distance", eye.distanceTo(report),
                    "plan", phase, "gait", gait, "lead", lead, "protected", survey.shoulder(route.goal), "pivot", pivot, "slope", slope);
        } else {
            var goal = CoverField.center(lease.dest);
            failure = "weapon";
            if (!lease.weapon.equals(g.gunId().toString())) return false;
            failure = routeFailure(lease.leg.screened, lead,
                    lease.leg.mode != Mode.RELAY || backed.test(report),
                    lease.path == nav.getPath() && survey.valid(lease.path, lease.dest),
                    SquadManager.get(level).occupancy.owns(e.id, m.id, lease.dest, false, now),
                    limits.permits(goal) && CoverFront.station(survey.field, feet, goal, report)
                            && (!late || survey.shoulder(goal) && goal.equals(survey.ground(goal)))
                            && (lease.pivot == null || ForwardHold.bounded(goal, lease.pivot, report)));
            if (failure != null) return false;
            failure = "screen";
            if (lease.leg.mode == Mode.FOLLOW_SCREEN && lead <= 0) return false;
            failure = "lane_or_range";
            var endpointEye = goal.add(eye.subtract(feet));
            if (endpointEye.distanceTo(report) > range || !survey.lane(endpointEye)) return false;
            failure = "occupancy";
            if (!CoverCoordinator.reserve(level, e, m, CoverOccupancy.STATION, lease.dest, now)) return false;
        }
        mayCover = lease.leg.mayCover(phase, normal, available);
        if (!mayCover) TeamPhaseDirector.lower(m, p);
        nav.setSpeedModifier((walking(m.id) ? MovementState.WALK : MovementState.RUN).speedMultiplier());
        GunnerBrain.movement(m, p, walking(m.id) ? MovementState.WALK : MovementState.RUN);
        var look = lookPoint(lease.leg.mode, normal && available ? report : null, CoverField.center(lease.dest));
        p.getLookControl().setLookAt(look.x, look.y, look.z, 30, 25);
        return true;
    }

    static boolean hasPartner(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        return e.members.values().stream().anyMatch(a -> {
            if (a == m || a.wounded.active() || a.missingSince >= 0 || a.reloadStarted >= 0 || a.needsDraw
                    || a.hurtUntil > now || TeamPhaseDirector.pinned(a, now) || a.terrain.stepping()) return false;
            var ally = SquadManager.loaded(level, e, a.id);
            if (ally == null || !ally.isAlive() || ally.isNoAi() || !TeamPhaseDirector.fit(ally)
                    || !ally.getNavigation().isDone() || ally.isSprinting() || !SquadCoordinationPolicy.inCommandRange(true, ally.distanceToSqr(p))) return false;
            var gun = TaczGunAdapter.snapshot(ally).orElse(null);
            return gun != null && gun.gunId() != null && gun.gunId().toString().equals(a.weapon)
                    && TeamPhaseDirector.ready(a, ally, gun, now) && !gun.reloading() && gun.loadedRounds() > 0;
        });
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
