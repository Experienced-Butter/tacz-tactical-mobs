package com.example.tacztactical.runtime;

import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.Candidate;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamPhasePlanner;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.*;

/** Arena only. One ordinary lease; the existing conflict director is the sole emergency owner. */
final class TeamPhaseDirector {
    private static final int FRESH = 12, START_WAIT = 5, SHOT_TTL = 8;
    private static final EngagementBand MISSING = new EngagementBand(1, 1);
    private TeamPhasePlan plan;
    private UUID issuer, focus, noFireFocus;
    private boolean managed, emergency, recovering, recoveryReload;
    private long retryAt, reloadClaim = -1;
    private final Set<UUID> evading = new HashSet<>();
    private final Map<UUID, Candidate> reserved = new HashMap<>();
    private final Map<UUID, EngagementBand> bands = new HashMap<>();
    private final Map<UUID, Long> shots = new HashMap<>();
    private final Map<UUID, Progress> moving = new HashMap<>();
    private final Map<UUID, String> weapons = new HashMap<>();
    private final Map<UUID, TeamExposureDirector.Observation> personal = new HashMap<>();
    private final Map<UUID, TeamExposureDirector.Burst> aimedBursts = new HashMap<>();
    private TeamExposureDirector exposure;
    // Kept until the end of the lease, including after release. A spent sortie never becomes a fixed gun.
    private UUID extra;
    private record Progress(double remaining, long tick) {}
    private record Leg(Path path, int eta) {}

    boolean localRecovery() { return recovering && !emergency && plan == null; }
    boolean canPeek(UUID id) { return localRecovery() && !evading.contains(id) && !exposing(id); }
    private Assignment order(UUID id) { return plan == null ? null : plan.assignments().get(id.toString()); }
    boolean aimed(UUID id) { var a = order(id); return a != null && (a.duty() == AIMED_FIRE || exposing(id)); }
    boolean exposing(UUID id) { return exposure != null && exposure.id.equals(id); }
    TeamExposureDirector sortie(UUID id) { return exposing(id) ? exposure : null; }

    void observe(Encounter.Member m, UUID focus, long now) {
        if (focus != null && m.sight != null && m.sightAt == now)
            personal.put(m.id, new TeamExposureDirector.Observation(focus, m.sight, now));
    }

    private void handOff(ServerLevel level, Encounter e, String reason) {
        if (exposure == null) return;
        exposure.release(level, e, level.getGameTime(), reason);
        exposure = null;
    }

    // No continuously measured hostile behaviour, active guns, suppression effect or pursuit yet.
    // In particular neither zero damage nor a successful trigger pull is evidence of suppression.
    static Optional<TeamPhasePlan> decide(String captain, long now, Posture posture, boolean pinned,
                                          List<Member> members, boolean observed) {
        if (captain == null || !observed || members.stream().noneMatch(m -> m.id().equals(captain)
                && m.role() == Role.CAPTAIN) || members.stream().anyMatch(Member::closeConflict)) return Optional.empty();
        var snapshot = new TeamSnapshot(now, true, posture, pinned, members,
                new Window(true, -1, -1, -1, false), Optional.empty(), Feint.DISABLED);
        return TeamPhasePlanner.plan(snapshot).plan().filter(p -> p.phase() == HOLD_FIRE || p.phase() == LIMITED_ADVANCE);
    }

    static boolean current(TeamPhasePlan plan, long now, UUID issuer, UUID captain, UUID focus, UUID target,
                           Set<UUID> linked) {
        return plan != null && now >= plan.issuedAt() && now - plan.issuedAt() < plan.leaseTicks()
                && issuer != null && issuer.equals(captain) && focus != null && focus.equals(target)
                && linked.contains(issuer) && linked.size() == plan.assignments().size()
                && linked.stream().allMatch(id -> plan.assignments().containsKey(id.toString()));
    }

    static boolean fired(FireControl.Outcome result) {
        return result == FireControl.Outcome.SHOT || result == FireControl.Outcome.LAST_SHOT;
    }

    static boolean supports(Assignment gun, Assignment mover, long issued, Long shot, long now, boolean usable) {
        return usable && gun != null && gun.duty() == SUPPRESS && mover.duty() == MOVE
                && gun.sector().equals(mover.sector()) && shot != null && shot >= issued && shot <= now
                && now - shot <= SHOT_TTL;
    }

    static boolean reloadAllowed(Assignment a, boolean recovery, boolean empty, boolean hard,
                                 boolean busy, boolean retainedFire) {
        return hard && !busy && (recovery ? empty && a == null : a != null && a.duty() == RELOAD && retainedFire);
    }

    private static Foot foot(Pillager p) { return new Foot(p.getBlockX(), p.getBlockY(), p.getBlockZ()); }
    private static double distance(Vec3 from, Point eye) { return Math.hypot(from.x - eye.x(), from.z - eye.z()); }
    private static boolean safe(CoverField field, Foot f, List<Point> threats) {
        return !threats.isEmpty() && field.walkable(f)
                && CoverTactics.assess(field, f, threats).status() == CoverTactics.Status.SAFE;
    }
    private static boolean protectedHere(CoverField field, Pillager p, List<Point> threats) {
        return safe(field, foot(p), threats)
                && PeekController.protectedAt(field, p.position(), CoverTactics.Stance.STANDING, threats);
    }
    static boolean fit(Pillager p) { return SquadTactics.health(p) > WithdrawalPolicy.CRITICAL_HEALTH; }
    static boolean pinned(Encounter.Member m, long now) {
        return now < m.peekHoldUntil || m.nearMissStress >= MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD;
    }
    private static boolean ammo(TaczGunAdapter.State g) {
        return g != null && g.capacity() > 0 && g.magazine() >= 0 && g.magazine() <= g.capacity()
                && g.loadedRounds() >= 0 && g.loadedRounds() <= (long) g.capacity() + 1;
    }
    static boolean operable(Encounter.Member m, TaczGunAdapter.State g) {
        return ammo(g) && !m.needsDraw && !g.reloading() && !g.bolting() && !g.needsBolt() && g.drawCooldownMs() <= 0;
    }
    private static Gun sample(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!ammo(g)) return new Gun(MISSING, 0, 0, false, false, false, false);
        FireControl.observeLoadout(level, e, m, g);
        var band = EngagementBand.estimate(m.role, Perception.classify(g.gunId().toString()), m.handling(),
                g.capacity(), FireControl.range(m.role, e.environment));
        boolean ready = operable(m, g) && fit(p) && g.canFire() && !p.isSprinting() && g.shootCooldownMs() <= 0
                && now >= m.nextShot && now >= m.relocateUntil;
        return new Gun(band, g.loadedRounds(), g.capacity(), ready, m.role.needsWarningShot() && !m.warned,
                g.reloading(), operable(m, g) && g.magazine() < g.capacity() && m.reloadStarted < 0);
    }

    /** Suppression is a point from perception memory. Never resolve a hidden body for this lane. */
    private static Vec3 pressure(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var seen = e.cover.observed(e.target, now, FRESH);
        if (seen == null || m.role.needsWarningShot() && !m.warned) return null;
        var end = new Vec3(seen.x(), seen.y(), seen.z());
        double d = p.getEyePosition().distanceTo(end);
        return d > .2 && d <= FireControl.range(m.role, e.environment) && FireControl.lane(level, e, p, end) ? end : null;
    }
    private static boolean direct(ServerLevel level, Encounter e, Encounter.Member m, Pillager p) {
        var enemy = CombatTarget.resolve(level, e);
        return Perception.visible(level, e, p, enemy, FireControl.range(m.role, e.environment))
                && FireControl.lane(level, e, p, enemy.getBoundingBox().getCenter());
    }

    // Flat, short, dry legs only. Include the initial support wait, turn windup and acceleration.
    static int eta(double blocks) { return 11 + (int) Math.ceil(blocks / .14); }

    static boolean stillForward(EngagementBand band, double here, double remaining, boolean underway) {
        return (underway || here > band.outer()) && remaining >= band.ideal()
                && (underway || remaining < here) && !FocusPolicy.immediateThreat(remaining);
    }
    private static Leg leg(ServerLevel level, Encounter e, Pillager p, CoverField field, Candidate candidate,
                           Point eye, long now) {
        Foot f = candidate.hide();
        if (!safe(field, f, e.cover.threats) || !SquadManager.get(level).occupancy.free(e.id, p.getUUID(),
                candidate.id(), f, now)) return null;
        var end = new BlockPos(f.x(), f.y(), f.z());
        if (f.y() != p.getBlockY() || !level.noCollision(p, p.getBoundingBox().move(CoverField.center(f).subtract(p.position()))))
            return null;
        for (var id : e.members.keySet()) {
            var ally = SquadManager.loaded(level, e, id);
            if (ally != null && ally != p && foot(ally).equals(f)) return null;
        }
        var path = p.getNavigation().createPath(end, 0);
        if (path == null || path.isDone() || !path.canReach() || path.getNodeCount() == 0
                || !end.equals(path.getNodePos(path.getNodeCount() - 1))) return null;
        double length = 0;
        Vec3 prev = p.position();
        double min = CoverCoordinator.range(f, eye);
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var b = path.getNodePos(i);
            var step = new Foot(b.getX(), b.getY(), b.getZ());
            if (b.getY() != f.y() || !field.walkable(step) || !HazardSensor.cool(level, b)
                    || CoverCoordinator.range(step, eye) + .01 < min) return null;
            for (var threat : e.cover.threats) if (CoverCoordinator.range(step, threat) < 4) return null;
            Vec3 next = CoverField.center(step);
            length += prev.distanceTo(next);
            prev = next;
        }
        return eta(length) <= 48 ? new Leg(path, eta(length)) : null;
    }

    private static Map<Route, Destination> forward(ServerLevel level, Encounter e, Encounter.Member m, Pillager p,
            TerrainMap map, CoverField field, int[] segments, Point eye, Gun gun, long now, Map<UUID, Candidate> choices) {
        double here = distance(p.position(), eye);
        if (!gun.live() || m.role.defaultWeapon() == WeaponCategory.CLOSE || here <= gun.band().outer()
                || now < m.hurtUntil || pinned(m, now) || SquadTactics.health(p) <= MovementThreatPolicy.LOW_HEALTH)
            return Map.of();
        var costs = CoverField.dryCosts(map, foot(p), true);
        for (int i = 0; i < costs.length; i++) if (costs[i] > 6) costs[i] = -1;
        int attempts = 0;
        for (var c : field.candidates(e.cover.threats, costs, segments, Set.of())) {
            double remaining = CoverCoordinator.range(c.hide(), eye);
            if (remaining >= here - .5 || remaining < gun.band().ideal() || FocusPolicy.immediateThreat(remaining)
                    || c.hide().equals(foot(p)) || choices.values().stream().anyMatch(o -> o.id().equals(c.id())
                    || o.hide().equals(c.hide()))) continue;
            if (++attempts > 4) break;
            var path = leg(level, e, p, field, c, eye, now);
            if (path == null) continue;
            choices.put(m.id, c);
            return Map.of(Route.FORWARD, new Destination(c.hide(), remaining, path.eta(), true));
        }
        return Map.of();
    }

    private void end(ServerLevel level, Encounter e, String reason) {
        if (plan == null) return;
        if (exposure != null) exposure.withdraw(level, e, level.getGameTime(), reason);
        for (var id : reserved.keySet()) {
            var m = e.members.get(id);
            if (m == null) continue;
            CoverCoordinator.release(level, e, m, false, reason); // Never release a newly claimed CQB exit.
            var p = SquadManager.loaded(level, e, id);
            if (p != null && !evading.contains(id) && !emergency) GunnerBrain.stop(m, p);
        }
        TacticalTrace.log(level, e, null, "TEAM_PHASE_END", "plan", plan.issuedAt(), "reason", reason);
        plan = null;
        extra = null;
        aimedBursts.clear();
        reserved.clear();
        bands.clear();
        shots.clear();
        moving.clear();
        weapons.clear();
    }

    void interrupt(ServerLevel level, Encounter e, Encounter.Member m) {
        evading.add(m.id);
        if (exposing(m.id)) handOff(level, e, "hazard");
        if (order(m.id) != null) end(level, e, "hazard");
    }

    /** Return true only when the old allocator may offer a peek from the current station. */
    boolean update(ServerLevel level, Encounter e, TerrainMap map, long now, boolean cqb) {
        emergency = cqb;
        recovering = false;
        recoveryReload = false;
        evading.clear();
        personal.entrySet().removeIf(s -> !e.members.containsKey(s.getKey()) || !s.getValue().fresh(e.target, now, FRESH));
        if (exposure != null && (cqb || map == null || e.withdrawing() || e.reactingToFirstContact(now)
                || SquadManager.loaded(level, e, exposure.id) == null))
            handOff(level, e, cqb ? "cqb" : "unavailable_or_withdraw");
        e.cover.refreshReports(e.target, e.lastSeen, e.seenAt, now);
        var seen = e.cover.observed(e.target, now, FRESH);
        boolean recent = e.cover.knows(e.target, now) || e.clue != null && now >= e.seenAt && now - e.seenAt <= 80;
        managed = cqb || e.target != null && !e.withdrawing() && !e.reactingToFirstContact(now) && recent;
        if (!managed || cqb) {
            noFireFocus = null;
            end(level, e, cqb ? "cqb" : "search_react_or_withdraw");
            return false;
        }
        var captain = SquadManager.loaded(level, e, e.captain);
        boolean command = captain != null && e.members.containsKey(e.captain) && e.members.get(e.captain).role == Role.CAPTAIN;
        boolean withdrawal = command && e.command != null && e.command.canStart(now, true, true)
                && (e.command.type() == OrderType.WITHDRAW_TEAM || e.command.type() == OrderType.WITHDRAW_REAR);
        var directive = e.directiveFor(now, command);
        boolean defensive = now < e.holdUntil || directive != null && directive.tempo() == Tempo.DEFENSIVE;
        var team = new LinkedHashMap<UUID, Pillager>();
        boolean pinned = now < e.threatUntil;
        for (var m : e.members.values()) {
            var p = SquadManager.loaded(level, e, m.id);
            if (p == null) continue;
            if (m.hazards.avoid(level, e, m, p, now)) {
                if (exposing(m.id)) handOff(level, e, "hazard");
                evading.add(m.id);
                continue;
            }
            if (!command || !SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p))) continue;
            team.put(m.id, p);
            pinned |= pinned(m, now) || now < m.hurtUntil;
        }
        if (withdrawal || map == null || !team.containsKey(e.captain) || team.size() < WithdrawalPolicy.MIN_TEAM
                || seen == null) {
            if (withdrawal) handOff(level, e, "withdraw_order");
            end(level, e, withdrawal ? "withdraw_order" : "no_command_or_observation");
            recovering = !withdrawal && map != null && e.cover.knows(e.target, now);
            recoveryReload = recovering && (!team.containsKey(e.captain) || team.size() < WithdrawalPolicy.MIN_TEAM);
            noFireFocus = null;
            return recovering;
        }
        if (plan != null) {
            String reason = !current(plan, now, issuer, e.captain, focus, e.target, team.keySet()) ? "lease_roster_or_focus"
                    : plan.phase() == LIMITED_ADVANCE && (pinned || defensive) ? "pinned_or_defensive"
                    : invalid(level, e, team, now);
            if (reason == null) return false;
            end(level, e, reason);
            retryAt = now + 1;
        }
        if (exposure != null) return false; // The only surviving action is the bounded unarmed return.
        if (now < retryAt) {
            recovering = recoveryReload = e.target.equals(noFireFocus);
            return recovering;
        }
        retryAt = now + 5;
        var field = new CoverField(level, map);
        var choices = new HashMap<UUID, Candidate>();
        var samples = new ArrayList<Member>();
        int[] segments = defensive || pinned ? null : e.cover.segments(map);
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            var gun = sample(level, e, m, p, now);
            var contact = new Contact(e.target.toString(), distance(p.position(), seen), gun.live() && direct(level, e, m, p),
                    gun.live() && pressure(level, e, m, p, now) != null, false, now < m.hurtUntil, m.nearMissStress);
            samples.add(new Member(m.id.toString(), m.role, Math.clamp(SquadTactics.health(p), .0001, 1), gun,
                    contact, protectedHere(field, p, e.cover.threats), m.lastAdvanceAt, segments == null ? Map.of()
                    : forward(level, e, m, p, map, field, segments, seen, gun, now, choices)));
        }
        plan = decide(e.captain.toString(), now, defensive ? Posture.DEFENSIVE : Posture.FREE, pinned, samples, true).orElse(null);
        noFireFocus = plan == null ? e.target : null;
        if (plan == null) {
            recovering = recoveryReload = true;
            TacticalTrace.log(level, e, e.members.get(e.captain), "TEAM_RECOVERY", "reason", "NO_ACTIVE_FIRE", "members", team.size());
            return true;
        }
        issuer = e.captain;
        focus = e.target;
        for (var sample : samples) bands.put(UUID.fromString(sample.id()), sample.gun().band());
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            if (m.peek != null) m.peek.cancel(level, e, m, p, now, "team_phase", false);
            else GunnerBrain.stop(m, p);
            weapons.put(m.id, m.weapon);
            if (order(m.id).duty() == MOVE) {
                var c = choices.get(m.id);
                if (c == null || !CoverCoordinator.reserve(level, e, m, c.id(), c.hide(), now)) {
                    end(level, e, "reservation_failed");
                    return false;
                }
                reserved.put(m.id, c);
            }
        }
        // The draft already has independent minimum fire. No hypothetical side window entered its snapshot.
        if (plan.phase() == HOLD_FIRE && covered(level, e, null, now)) {
            for (var sample : samples) {
                if (!TeamExposureDirector.eligible(plan, sample)) continue;
                var id = UUID.fromString(sample.id());
                exposure = TeamExposureDirector.offer(level, e, e.members.get(id), team.get(id), map, field, plan,
                        personal.get(id), now);
                if (exposure == null) continue;
                extra = id;
                plan = TeamExposureDirector.publish(plan, sample.id());
                break;
            }
        }
        TacticalTrace.log(level, e, e.members.get(issuer), "TEAM_PHASE", "plan", now, "phase", plan.phase(),
                "until", now + plan.leaseTicks(), "minimumFire", plan.minimumFire(), "members", team.size(), "movers", reserved.size());
        for (var id : team.keySet()) {
            var a = order(id);
            TacticalTrace.log(level, e, e.members.get(id), "TEAM_ASSIGN", "plan", now, "duty", a.duty(),
                    "profile", a.profile(), "sector", a.sector(), "minimumRounds", a.minimumRounds(), "sortie", id.equals(extra),
                    "feet", a.destination().map(Destination::feet).orElse(null), "eta", a.destination().map(Destination::etaTicks).orElse(0));
        }
        return false;
    }

    private String invalid(ServerLevel level, Encounter e, Map<UUID, Pillager> team, long now) {
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            var a = order(m.id);
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            if (!Objects.equals(weapons.get(m.id), g == null ? null : g.gunId().toString())) return "weapon_changed";
            if (m.id.equals(extra)) continue; // Hidden/outbound/returning are not fixed firing positions.
            if (a.duty() == RELOAD && (g == null || !g.reloading() && (m.reloadStarted >= plan.issuedAt()
                    || 3L * g.loadedRounds() >= g.capacity()))) return "reload_finished_or_lost";
            if (a.duty() == OVERWATCH && m.reloadStarted >= 0 && g != null && !g.reloading()) return "reload_finished";
            if (a.activeFire() || a.duty() == MOVE) {
                if (!operable(m, g) || g.loadedRounds() < 1 || !fit(p)) return "gun_or_health";
                if (a.duty() == MOVE) {
                    var c = reserved.get(m.id);
                    if (PeekController.arrived(p.position(), c.hide())) {
                        var field = new CoverField(level, SquadManager.get(level).arena.terrain());
                        return protectedHere(field, p, e.cover.threats) ? "arrived" : "hide_exposed";
                    }
                    if (SquadTactics.health(p) <= MovementThreatPolicy.LOW_HEALTH || !SquadManager.get(level).occupancy
                            .owns(e.id, m.id, c.hide(), false, now) || !CoverCoordinator.reserve(level, e, m, c.id(), c.hide(), now))
                        return "movement_invalid";
                } else if (a.duty() == SUPPRESS ? pressure(level, e, m, p, now) == null
                        : !direct(level, e, m, p) && continuation(level, e, m, p, now) == null)
                    return "lane_lost";
            }
        }
        return null;
    }

    /** Recheck live shooters at the point of consumption, not just at issue. Cooling guns need shot evidence. */
    private boolean covered(ServerLevel level, Encounter e, Assignment mover, long now) {
        int count = 0;
        for (var m : e.members.values()) {
            var a = order(m.id);
            if (a == null || !a.activeFire() || m.id.equals(extra) || evading.contains(m.id)) continue;
            var p = SquadManager.loaded(level, e, m.id);
            if (p == null || !fit(p) || p.isSprinting() || !p.getNavigation().isDone()
                    || p.getDeltaMovement().horizontalDistanceSqr() >= .003) continue;
            var g = TaczGunAdapter.snapshot(p).orElse(null);
            if (!operable(m, g) || g.loadedRounds() <= 0 || !g.gunId().toString().equals(weapons.get(m.id))
                    || m.role.needsWarningShot() && !m.warned) continue;
            boolean lane = a.duty() == SUPPRESS ? pressure(level, e, m, p, now) != null : direct(level, e, m, p);
            Long shot = shots.get(m.id);
            if (mover != null) {
                if (supports(a, mover, plan.issuedAt(), shot, now, lane && g.aiming())) return true;
            } else if (lane && (g.canFire() && now >= m.nextShot || shot != null && now - shot <= SHOT_TTL)
                    && ++count >= plan.minimumFire()) return true;
        }
        return false;
    }

    boolean authorizeReload(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now, boolean empty) {
        var map = SquadManager.get(level).arena.terrain();
        if (!managed || emergency || e.withdrawing() || map == null || reloadClaim == now || evading.contains(m.id)
                || plan == null && !recoveryReload || !e.cover.knows(e.target, now) || !p.getNavigation().isDone()
                || p.isSprinting() || p.getDeltaMovement().horizontalDistanceSqr() >= .003) return false;
        var a = order(m.id);
        if (plan != null && (a == null || a.duty() != RELOAD || !issuer.equals(e.captain) || !focus.equals(e.target)
                || now - plan.issuedAt() >= plan.leaseTicks())) return false;
        boolean busy = false;
        for (var other : e.members.values()) {
            var ally = SquadManager.loaded(level, e, other.id);
            if (ally != null && (other.reloadStarted >= 0
                    || TaczGunAdapter.snapshot(ally).map(TaczGunAdapter.State::reloading).orElse(false))) {
                busy = true;
                break;
            }
        }
        if (!reloadAllowed(a, localRecovery(), empty, protectedHere(new CoverField(level, map), p, e.cover.threats),
                busy, plan != null && covered(level, e, null, now))) return false;
        reloadClaim = now;
        TacticalTrace.log(level, e, m, "TEAM_RELOAD_GRANT", "plan", plan == null ? -1 : plan.issuedAt(),
                "recovery", localRecovery(), "empty", empty);
        return true;
    }

    static void lower(Encounter.Member m, Pillager p) {
        GunnerBrain.stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
    }

    private void move(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Assignment a, long now) {
        var c = reserved.get(m.id);
        var progress = moving.get(m.id);
        if (!covered(level, e, a, now)) {
            GunnerBrain.stop(m, p);
            lower(m, p);
            if (progress != null || now - plan.issuedAt() >= START_WAIT) end(level, e, "support_lost");
            return;
        }
        var eye = e.cover.observed(e.target, now, FRESH);
        var manager = SquadManager.get(level);
        var field = new CoverField(level, manager.arena.terrain());
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (eye == null || !operable(m, g) || g.loadedRounds() < (progress == null ? a.minimumRounds() : 1)
                || !manager.occupancy.owns(e.id, m.id, c.hide(), false, now)
                || !stillForward(bands.get(m.id), distance(p.position(), eye), CoverCoordinator.range(c.hide(), eye), progress != null)) {
            end(level, e, "leg_invalid"); return;
        }
        double d = p.position().distanceTo(CoverField.center(c.hide()));
        if (progress != null && now - progress.tick() > 12) { end(level, e, "no_progress"); return; }
        if (progress != null && foot(p).equals(c.hide())) {
            if (!safe(field, c.hide(), e.cover.threats)) { end(level, e, "hide_lost"); return; }
            var center = CoverField.center(c.hide());
            p.getMoveControl().setWantedPosition(center.x, center.y, center.z, Math.min(1, d * 1.5));
            if (a.profile() == ASSAULT_WALK) shoot(level, e, m, p, now, true, true);
            else lower(m, p);
            return;
        }
        var leg = leg(level, e, p, field, c, eye, now);
        if (leg == null) { end(level, e, "path_blocked"); return; }
        boolean walk = a.profile() == ASSAULT_WALK;
        if (walk && pressure(level, e, m, p, now) == null) { end(level, e, "walk_lane_lost"); return; }
        var mode = walk ? MovementState.WALK : MovementState.RUN;
        if (p.getNavigation().getPath() != leg.path() && !p.getNavigation().moveTo(leg.path(), mode.speedMultiplier())) {
            end(level, e, "navigation_failed"); return;
        }
        if (progress == null) {
            m.lastAdvanceAt = now;
            TacticalTrace.log(level, e, m, "TEAM_MOVE_START", "plan", plan.issuedAt(), "profile", a.profile(), "feet", c.hide());
        }
        if (progress == null || d < progress.remaining() - .1) moving.put(m.id, new Progress(d, now));
        GunnerBrain.movement(m, p, mode);
        if (walk) shoot(level, e, m, p, now, true, true);
        else lower(m, p);
    }

    private Vec3 continuation(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var burst = aimedBursts.get(m.id);
        if (plan == null || plan.phase() != HOLD_FIRE || burst == null || !burst.canContinue(e.target, now)
                || now < m.hurtUntil || pinned(m, now) || now < m.relocateUntil
                || Perception.visible(level, e, p, CombatTarget.resolve(level, e), FireControl.range(m.role, e.environment)))
            return null; // A friendly crossing a visible lane isn't a license to suppress.
        var point = burst.lastVisible.point();
        return p.getEyePosition().distanceTo(point) <= FireControl.range(m.role, e.environment)
                && FireControl.lane(level, e, p, point) ? point : null;
    }

    void recordShot(ServerLevel level, Encounter e, Encounter.Member m, long now, FireControl.Outcome result,
                    String intent, boolean fixed) {
        var a = order(m.id);
        if (a == null || !fired(result)) return;
        if (fixed && !m.id.equals(extra)) shots.put(m.id, now);
        TacticalTrace.log(level, e, m, "TEAM_SHOT", "plan", plan.issuedAt(), "duty", a.duty(), "result", result,
                "intent", intent, "sortie", m.id.equals(extra));
    }

    private void shoot(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now,
                       boolean suppress, boolean walking) {
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (!operable(m, g) || g.loadedRounds() == 0) {
            lower(m, p);
            FireControl.service(level, e, m, p, now, false);
            return;
        }
        Vec3 point = suppress ? pressure(level, e, m, p, now)
                : FireControl.clearShot(level, e, m, p, now) ? m.sight : null;
        boolean aimedHold = !suppress && plan != null && plan.phase() == HOLD_FIRE && aimed(m.id);
        boolean continuing = aimedHold && point == null;
        if (continuing) point = continuation(level, e, m, p, now);
        else if (aimedHold) aimedBursts.computeIfAbsent(m.id, ignored -> new TeamExposureDirector.Burst())
                .seen(new TeamExposureDirector.Observation(e.target, point, now));
        if (point == null) { lower(m, p); return; }
        GunnerBrain.stance(m, p, true, false);
        p.getLookControl().setLookAt(point.x, point.y, point.z, 30, 25);
        if (!m.aiming || !TaczGunAdapter.snapshot(p).map(TaczGunAdapter.State::aiming).orElse(false)) {
            m.aimSince = -1;
            return;
        }
        if (m.aimSince < 0) m.aimSince = now;
        if (!g.canFire() || now < m.nextShot) return;
        var result = suppress || continuing ? FireControl.fireSuppression(level, e, m, p, now, OrderType.SUPPRESS, point, walking)
                : FireControl.fire(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD,
                        false, Integer.MAX_VALUE);
        var intent = continuing ? TeamExposureDirector.Intent.SUPPRESSIVE_CONTINUE
                : suppress ? TeamExposureDirector.Intent.SUPPRESSIVE_BURST : TeamExposureDirector.Intent.AIMED_FIRE;
        if (aimedHold) aimedBursts.get(m.id).record(intent, result, now);
        recordShot(level, e, m, now, result, intent.name(), !walking && !continuing);
    }

    boolean execute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        if (!managed && !exposing(m.id)) return false;
        if (plan != null && (!issuer.equals(e.captain) || !focus.equals(e.target) || e.withdrawing()
                || SquadManager.loaded(level, e, issuer) == null)) end(level, e, "command_interrupted");
        if (exposing(m.id)) {
            if (exposure.execute(level, e, m, p, now)) exposure = null;
            return true;
        }
        if (m.id.equals(extra)) {
            GunnerBrain.stop(m, p);
            lower(m, p);
            FireControl.service(level, e, m, p, now, false);
            return true;
        }
        var a = order(m.id);
        if (a == null && canPeek(m.id) && m.peek != null && m.peek.assignment.member().purpose() == CoverTactics.Purpose.STATION) {
            if (m.peek.tick(level, e, m, p, now, TacticAdvisor.advise(m.local.primary(now)), OrderType.HOLD, false)) return true;
        }
        if (m.peek != null) m.peek.cancel(level, e, m, p, now, "phase_owner", false);
        if (a != null && a.duty() == MOVE) { move(level, e, m, p, a, now); return true; }
        GunnerBrain.stop(m, p);
        if (a != null && a.activeFire()) shoot(level, e, m, p, now, a.duty() == SUPPRESS, false);
        else if (a != null && a.duty() == RELOAD) {
            lower(m, p);
            FireControl.service(level, e, m, p, now, true);
        } else if (!emergency && fit(p) && (a == null && plan == null || m.role.needsWarningShot() && !m.warned)) {
            // Unlinked / recovery self-defence, or the original non-live warning. Never count these as support.
            shoot(level, e, m, p, now, false, false);
        } else {
            lower(m, p);
            if (!emergency) FireControl.service(level, e, m, p, now, false);
        }
        return true;
    }
}
