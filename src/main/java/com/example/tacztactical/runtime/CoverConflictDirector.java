package com.example.tacztactical.runtime;

import com.example.tacztactical.core.AdvancePolicy;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.ShortRangePolicy;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamPhasePlanner;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import com.example.tacztactical.core.terrain.TerrainMap;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.*;

/** One emergency command boundary, before ordinary advance/peek. No retained world/entity or aim point. */
final class CoverConflictDirector {
    private static final int LEG = 12;
    // The receipt is still valid for only three ticks. Allow ADS to settle BEFORE the first receipt.
    private static final int WALL_AIM = 24;
    // CQB uses no engagement-band decisions. Don't simulate the rest of the team snapshot.
    private static final EngagementBand UNUSED = new EngagementBand(1, 2);
    private Map<String, Assignment> orders = Map.of();
    private Map<UUID, UUID> conflicts = Map.of();
    private UUID focus, issuer;
    private long issued, until;
    private final Set<UUID> interrupted = new HashSet<>();
    private final Map<UUID, Long> liveShots = new HashMap<>();
    private final ProximityAudit audit = new ProximityAudit();
    private final WallSortie local = new WallSortie();
    private long retryWallAt;
    private boolean wallPlan;
    private Map<UUID, UUID> unsupported = Map.of();
    private long unsupportedUntil;

    private void releaseWall(Map<UUID, UUID> pairs, long now) {
        unsupported = Map.copyOf(pairs);
        unsupportedUntil = now + LEG;
    }

    static boolean supportTimedOut(boolean wall, long elapsed) {
        return elapsed >= (wall ? WALL_AIM : 3);
    }

    static boolean coordinatedWall(Map<String, Assignment> draft) {
        return draft.values().stream().anyMatch(a -> a.duty() == CLOSE_FIRE || a.duty() == FLANK
                && a.destination().isPresent() && draft.values().stream().anyMatch(s -> s.activeFire()
                && s.sector().equals(a.sector())));
    }

    static boolean shared(double horizontalSquared, double height, boolean contact, boolean sharedObstacle) {
        return horizontalSquared >= 0 && horizontalSquared <= 4 && Math.abs(height) <= 1
                && (contact || sharedObstacle);
    }

    // Trace-only: losing a temporary peek assignment is not proof that either body moved.
    static String pairEnd(boolean observed, double horizontalSquared, double height) {
        if (!observed || !Double.isFinite(horizontalSquared) || horizontalSquared < 0 || !Double.isFinite(height))
            return "participant_lost";
        return shared(horizontalSquared, height, true, false) ? "evidence_lost" : "separated";
    }

    /** Pure adapter: no substitute commander, no offensive fallback when the planner rejects the team. */
    static Map<String, Assignment> decide(String issuer, String captain, TeamSnapshot s) {
        if (issuer == null || !issuer.equals(captain) || s.members().stream().noneMatch(Member::closeConflict)
                || s.members().stream().noneMatch(a -> a.id().equals(captain) && a.role() == Role.CAPTAIN))
            return Map.of();
        // The generic CQB planner checks global fire. Remove any flank lacking a gun on THAT contact.
        Set<String> covered = new HashSet<>();
        for (var m : s.members()) {
            var c = m.contact();
            if (m.health() > WithdrawalPolicy.CRITICAL_HEALTH && m.gun().live()
                    && (c.aimedLane() || !m.closeConflict() && c.suppressionLane() && m.gun().rounds() >= 6))
                covered.add(c.sector());
        }
        var members = new ArrayList<Member>();
        for (var m : s.members()) {
            if (m.routes().containsKey(Route.FLANK) && !covered.contains(m.contact().sector())) {
                var routes = new HashMap<>(m.routes());
                routes.remove(Route.FLANK);
                m = new Member(m.id(), m.role(), m.health(), m.gun(), m.contact(), m.hardCover(), m.lastMoveTick(), routes);
            }
            members.add(m);
        }
        var result = TeamPhasePlanner.plan(new TeamSnapshot(s.tick(), s.commanderAlive(), s.posture(), s.pinned(),
                members, s.window(), s.opposition(), s.feint()));
        if (result.plan().isPresent()) return result.plan().orElseThrow().assignments();
        if (result.status() != TeamPhasePlanner.Status.NO_ACTIVE_FIRE) return Map.of();
        // This is NOT a TeamPhasePlan: no promise of fire, no advance, just get people out.
        var recovery = new LinkedHashMap<String, Assignment>();
        var used = new HashSet<Foot>();
        for (var m : s.members()) {
            boolean close = m.closeConflict();
            var rear = Optional.ofNullable(m.routes().get(Route.REAR))
                    .filter(d -> close && d.etaTicks() <= 48 && used.add(d.feet()));
            recovery.put(m.id(), new Assignment(close ? EVACUATE : OVERWATCH, close ? SPRINT_BOUND : STATIONARY,
                    rear, m.contact().sector(), 0));
        }
        return Map.copyOf(recovery);
    }

    static Foot foot(Pillager p) { return new Foot(p.getBlockX(), p.getBlockY(), p.getBlockZ()); }

    enum Evidence { BODY_CONTACT, ASSIGNED_HIDE, COMMON_OBSTACLE, OPPOSITE_WALL }

    static Evidence evidence(double d2, double dy, boolean contact, boolean assignedHide, boolean hard) {
        if (!shared(d2, dy, contact, assignedHide || hard)) return null;
        return contact ? Evidence.BODY_CONTACT : assignedHide ? Evidence.ASSIGNED_HIDE : Evidence.COMMON_OBSTACLE;
    }

    @FunctionalInterface interface HardCell { boolean hard(int x, int y, int z); }

    static boolean commonObstacle(Foot a, Foot b, HardCell field) {
        int y = Math.max(a.y(), b.y());
        for (int x = Math.max(a.x(), b.x()) - 1; x <= Math.min(a.x(), b.x()) + 1; x++) {
            for (int z = Math.max(a.z(), b.z()) - 1; z <= Math.min(a.z(), b.z()) + 1; z++) {
                if (field.hard(x, y, z) || field.hard(x, y + 1, z)) return true;
            }
        }
        return false;
    }

    private static Evidence physical(CoverField field, Encounter.Member m, Pillager p, Pillager other,
                                     ProximityAudit.Scan scan, boolean linked) {
        double d2 = p.position().subtract(other.position()).horizontalDistanceSqr();
        double dy = p.getY() - other.getY();
        if (scan != null) scan.distance(d2, dy);
        if (!shared(d2, dy, true, false)) {
            return SameCover.opposite(p.position(), other.position(), field::hard) ? Evidence.OPPOSITE_WALL : null;
        }
        var a = foot(p);
        var b = foot(other);
        boolean contact = a.equals(b) || p.getBoundingBox().intersects(other.getBoundingBox());
        boolean assignedHide = m.peek != null && a.equals(m.peek.assignment.cover().hide());
        // Trace also checks the shared wall when the ordinary evidence priority is body/hide.
        boolean hard = (scan != null || !contact && !assignedHide) && commonObstacle(a, b, field::hard);
        if (scan != null && hard) scan.hard(m.id, other.getUUID(), d2, dy, linked);
        return evidence(d2, dy, contact, assignedHide, hard);
    }

    private static Gun gun(Encounter.Member m, Pillager p, long now) {
        var g = TaczGunAdapter.snapshot(p).orElse(null);
        if (g == null || g.capacity() <= 0 || g.loadedRounds() < 0 || g.loadedRounds() > (long) g.capacity() + 1)
            return new Gun(UNUSED, 0, 0, false, false, false, false);
        boolean ready = g.canFire() && !m.needsDraw && !g.bolting() && !g.needsBolt() && g.drawCooldownMs() <= 0
                && g.shootCooldownMs() <= 0 && now >= m.nextShot && !p.isSprinting();
        return new Gun(UNUSED, g.loadedRounds(), g.capacity(), ready, m.role.needsWarningShot() && !m.warned,
                g.reloading(), false);
    }

    /** Only this method can turn a contact ID into a firing point. Secondary eyes are never published. */
    private static Vec3 lane(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, Pillager enemy, long now) {
        if (enemy == null || e.target == null || !Perception.visible(level, e, p, enemy,
                FireControl.range(m.role, e.environment))) return null;
        if (enemy.getUUID().equals(e.target)) return FireControl.clearShot(level, e, m, p, now) ? m.sight : null;
        var from = p.getEyePosition();
        var end = enemy.getEyePosition();
        if (!Perception.loadedBetween(level, from, end) || level.clip(new ClipContext(from, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) return null;
        for (var id : e.members.keySet()) {
            var ally = SquadManager.loaded(level, e, id);
            if (ally != null && ally != p && FireControl.crossesAlly(from, end, ally.getBoundingBox())) return null;
        }
        return end;
    }

    /** One cardinal dry step only. A path that detours around a wall isn't this order. */
    static Path step(ServerLevel level, Encounter e, Pillager p, Foot dest, CoverField field, long now) {
        var pos = new BlockPos(dest.x(), dest.y(), dest.z());
        if (pos.getY() != p.getBlockY() || pos.distManhattan(p.blockPosition()) != 1
                || !field.walkable(dest) || !HazardSensor.cool(level, pos)
                || !SquadManager.get(level).occupancy.free(e.id, p.getUUID(), null, dest, now)) return null;
        Vec3 to = CoverField.center(dest);
        if (!level.noCollision(p, p.getBoundingBox().move(to.subtract(p.position())))) return null;
        for (var id : e.members.keySet()) {
            Pillager other = SquadManager.loaded(level, e, id);
            if (other != null && other != p && foot(other).equals(dest)) return null;
        }
        // Physical veto only. Never turn an unseen rival's position into a sight point.
        for (var enemy : CombatTarget.candidates(level, e)) {
            if (Math.abs(enemy.getY() - to.y) > 1) continue;
            double before = p.position().subtract(enemy.position()).horizontalDistanceSqr();
            double after = to.subtract(enemy.position()).horizontalDistanceSqr();
            if (after < 1 || before <= 4 && after <= before) return null;
        }
        Path path = p.getNavigation().createPath(pos, 0);
        if (path == null || !path.canReach() || path.isDone() || !path.getNodePos(path.getNodeCount() - 1).equals(pos))
            return null;
        for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
            var node = path.getNodePos(i);
            if (!node.equals(p.blockPosition()) && !node.equals(pos)) return null;
        }
        return path;
    }

    private static Map<Route, Destination> exits(ServerLevel level, Encounter e, Pillager p, Pillager enemy,
                                                   CoverField field, long now, boolean wall) {
        var result = new EnumMap<Route, Destination>(Route.class);
        var legal = new HashSet<Foot>();
        var away = p.position().subtract(enemy.position());
        double best = -1;
        for (var dir : Direction.Plane.HORIZONTAL) {
            var dest = new Foot(p.getBlockX() + dir.getStepX(), p.getBlockY(), p.getBlockZ() + dir.getStepZ());
            if (step(level, e, p, dest, field, now) == null) continue;
            legal.add(dest);
            double remaining = CoverField.center(dest).subtract(enemy.position()).horizontalDistance();
            var exit = new Destination(dest, remaining, LEG, false);
            // Retreating from a screened wall destroys the contact before support can aim.
            if (!wall && remaining > best) { result.put(Route.REAR, exit); best = remaining; }
            double dot = away.x * dir.getStepX() + away.z * dir.getStepZ();
            if (!wall && away.horizontalDistanceSqr() > .04 && Math.abs(dot) <= .5 * away.horizontalDistance())
                result.putIfAbsent(Route.FLANK, exit);
        }
        if (wall) {
            var flank = SameCover.exit(foot(p), enemy.position(), Set.of(), legal::contains, field::walkable, field::hard);
            if (flank != null) result.put(Route.FLANK, new Destination(flank,
                    CoverField.center(flank).subtract(enemy.position()).horizontalDistance(), LEG, false));
        }
        return result;
    }

    private boolean stop(ServerLevel level, Encounter e, String reason) {
        if (orders.isEmpty()) return false;
        for (var m : e.members.values()) {
            Assignment a = orders.get(m.id.toString());
            if (a == null) continue;
            CoverCoordinator.release(level, e, m, true, reason);
            var p = SquadManager.loaded(level, e, m.id);
            if (p != null && !interrupted.contains(m.id)) {
                GunnerBrain.stop(m, p);
                GunnerBrain.stance(m, p, false, false);
                m.aimSince = -1;
                m.burst = 0;
                m.nextMove = level.getGameTime();
            }
        }
        TacticalTrace.log(level, e, null, "CQB_END", "plan", issued, "reason", reason,
                "elapsed", level.getGameTime() - issued);
        orders = Map.of();
        conflicts = Map.of();
        wallPlan = false;
        liveShots.clear();
        interrupted.clear();
        return false;
    }

    void interrupt(ServerLevel level, Encounter e, Encounter.Member m, long now) {
        local.interrupt(level, e, m, now);
        if (!orders.containsKey(m.id.toString())) return;
        interrupted.add(m.id); // HazardSensor owns this navigation now; don't cancel it during cleanup.
        CoverCoordinator.release(level, e, m, true, "hazard");
        until = now;
    }

    boolean evacuating(UUID id) {
        var a = orders.get(id.toString());
        return a != null && a.duty() == EVACUATE;
    }

    /** True means no legacy advance, cover allocation, or second phase publisher this tick. */
    boolean update(ServerLevel level, Encounter e, TerrainMap map, long now) {
        var captain = e.captain == null ? null : SquadManager.loaded(level, e, e.captain);
        var rival = SquadManager.get(level).squads.get(e.rival);
        boolean tracing = e.arena && TacticalTrace.enabled();
        if (!e.arena || map == null || !e.hostile(rival)) {
            unsupported = Map.of();
            local.refresh(level, e, Map.of(), now);
            if (tracing) audit.publish(level, e, now, new ProximityAudit.Scan(), map == null ? "NO_MAP" : "NO_RIVAL");
            return stop(level, e, "command_lost_or_withdraw");
        }
        boolean commander = captain != null && captain.isAlive() && e.members.containsKey(e.captain)
                && e.members.get(e.captain).role == Role.CAPTAIN;
        boolean withdrawal = e.command != null && (e.command.type() == OrderType.WITHDRAW_REAR
                || e.command.type() == OrderType.WITHDRAW_TEAM);
        boolean independent = WallSortie.independent(commander, e.withdrawing() || withdrawal);
        boolean blocked = !commander || e.withdrawing() || withdrawal && e.command.canStart(now, true, true);
        if (withdrawal || e.withdrawing() || now >= unsupportedUntil) unsupported = Map.of();
        if (blocked && !independent) local.refresh(level, e, Map.of(), now);
        if (blocked && !independent && !tracing) return stop(level, e, "command_lost_or_withdraw");
        var scan = tracing ? new ProximityAudit.Scan() : null;
        var directive = blocked ? null : e.directiveFor(now, true);
        boolean defensive = directive != null && directive.tempo() == Tempo.DEFENSIVE;
        var field = new CoverField(level, map);
        var team = new LinkedHashMap<UUID, Pillager>();
        var enemies = new TreeMap<UUID, Pillager>();
        var close = new LinkedHashMap<UUID, UUID>();
        var personalPairs = new HashMap<UUID, UUID>();
        var causes = new HashMap<UUID, Evidence>();
        for (var id : rival.members.keySet()) {
            var other = SquadManager.loaded(level, rival, id);
            if (other != null) enemies.put(id, other);
        }
        for (var m : e.members.values()) {
            var p = SquadManager.loaded(level, e, m.id);
            if (p == null) continue;
            boolean fit = TeamPhaseDirector.fit(p) && !m.wounded.active();
            boolean linked = !blocked && fit
                    && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p));
            boolean personal = fit && WallSortie.personal(m.role, linked, e.withdrawing() || withdrawal, defensive,
                    unsupported.containsKey(m.id) || local.moving(m.id));
            if (!linked && !personal && !tracing) continue;
            double nearest = Double.POSITIVE_INFINITY;
            double personalDistance = Double.POSITIVE_INFINITY;
            for (var other : enemies.values()) {
                if (personal) {
                    // No focus or report required. A visible close threat belongs to normal self-defence.
                    if (p.distanceToSqr(other) <= 36 && Perception.visible(level, e, p, other, 6)) {
                        personalPairs.remove(m.id);
                        personalDistance = -1;
                    } else if (p.distanceToSqr(other) < personalDistance
                            && (!linked || local.moving(m.id) || other.getUUID().equals(unsupported.get(m.id)))
                            && local.contact(m.id, p, other, field)) {
                        personalPairs.put(m.id, other.getUUID());
                        personalDistance = p.distanceToSqr(other);
                    }
                    if (!linked && !tracing) continue;
                }
                var cause = physical(field, m, p, other, scan, linked);
                // Only a previously assigned mover can complete a still-screened corner.
                if (cause == null && linked && wallPlan && other.getUUID().equals(conflicts.get(m.id))
                        && orders.get(m.id.toString()).duty() == FLANK
                        && SameCover.turningCorner(p.position(), other.position(), field::hard))
                    cause = Evidence.OPPOSITE_WALL;
                if (!linked || cause == null) continue; // Audit-only pairs cannot become sights or orders.
                double score = p.distanceToSqr(other) + (Perception.visible(level, e, p, other, 4) ? 0 : 10);
                if (score < nearest) {
                    close.put(m.id, other.getUUID());
                    causes.put(m.id, cause);
                    nearest = score;
                }
            }
            if (personalPairs.containsKey(m.id)) {
                close.remove(m.id);
                causes.remove(m.id);
            } else if (linked) team.put(m.id, p);
        }
        local.refresh(level, e, personalPairs, now);
        if (scan != null) audit.publish(level, e, now, scan, !commander ? "NO_CAPTAIN" : blocked ? "WITHDRAW" : "OPEN");
        if (independent) {
            stop(level, e, "command_lost");
            return false; // No team freeze: only the affected member can take this step in execute().
        }
        if (blocked) return stop(level, e, "command_lost_or_withdraw");
        boolean wallOnly = !close.isEmpty() && causes.values().stream().allMatch(c -> c == Evidence.OPPOSITE_WALL);
        if (wallOnly && now < retryWallAt) return stop(level, e, "wall_retry");
        // HazardSensor caches its answer between scans, including the later per-member call this tick.
        // Never stop an escape path during publication or count an evading gun as support.
        if (!close.isEmpty()) team.entrySet().removeIf(entry -> {
            var m = e.members.get(entry.getKey());
            if (!m.hazards.avoid(level, e, m, entry.getValue(), now)) return false;
            interrupt(level, e, m, now);
            close.remove(m.id);
            return true;
        });
        if (close.isEmpty() || !team.containsKey(e.captain) || team.size() < WithdrawalPolicy.MIN_TEAM) {
            if (!causes.isEmpty()) {
                String reason = close.isEmpty() ? "hazard_filtered" : "team_unlinked";
                if (wallOnly) {
                    retryWallAt = now + LEG;
                    if (!defensive && !withdrawal) releaseWall(close, now);
                }
                TacticalTrace.log(level, e, null, "CQB_REJECT", "reason", reason,
                        "physical", causes.size(), "eligible", close.size(), "members", team.size());
                return stop(level, e, reason);
            }
            if (orders.isEmpty()) return false;
            if (!team.containsKey(e.captain) || team.size() < WithdrawalPolicy.MIN_TEAM || !e.captain.equals(issuer))
                return stop(level, e, "team_unlinked");
            boolean separated = !conflicts.isEmpty();
            for (var pair : conflicts.entrySet()) {
                var p = team.get(pair.getKey());
                var other = enemies.get(pair.getValue());
                var delta = p == null || other == null ? null : p.position().subtract(other.position());
                String reason = pairEnd(delta != null, delta == null ? 0 : delta.horizontalDistanceSqr(),
                        delta == null ? 0 : delta.y);
                separated &= reason.equals("separated");
                TacticalTrace.log(level, e, e.members.get(pair.getKey()), "CQB_PAIR_END", "plan", issued,
                        "opponent", pair.getValue(), "reason", reason, "horizontal", delta == null ? null : delta.horizontalDistance(),
                        "dy", delta == null ? null : delta.y);
            }
            return stop(level, e, separated ? "separated" : "contact_unconfirmed");
        }
        if (!orders.isEmpty() && now < until && wallOnly == wallPlan && Objects.equals(focus, e.target) && issuer.equals(e.captain)
                && team.size() == orders.size() && team.keySet().stream().allMatch(id -> orders.containsKey(id.toString()))
                && conflicts.equals(close) && !(defensive && orders.values().stream().anyMatch(a -> a.duty() == FLANK))) {
            boolean refresh = false;
            for (var id : close.keySet()) {
                var a = orders.get(id.toString());
                var m = e.members.get(id);
                var p = team.get(id);
                var g = gun(m, p, now);
                boolean healthy = SquadTactics.health(p) > WithdrawalPolicy.CRITICAL_HEALTH;
                if (a.duty() != EVACUATE && (!healthy || g.rounds() == 0 || g.reloading() || m.needsDraw || m.reloadStarted >= 0)
                        || a.duty() != CLOSE_FIRE && healthy && g.live() && lane(level, e, m, p, enemies.get(close.get(id)), now) != null
                        || a.destination().isPresent() && foot(p).equals(a.destination().get().feet())) { refresh = true; break; }
            }
            if (!refresh) return true;
        }
        stop(level, e, "reassess");
        var members = new ArrayList<Member>();
        UUID main = close.containsValue(e.target) ? e.target : close.values().iterator().next();
        for (var entry : team.entrySet()) {
            var m = e.members.get(entry.getKey());
            var p = entry.getValue();
            boolean shared = close.containsKey(m.id);
            var enemy = enemies.get(close.getOrDefault(m.id, main));
            if (shared && p.isSprinting()) GunnerBrain.stop(m, p);
            var g = gun(m, p, now);
            double health = Math.clamp(SquadTactics.health(p), .0001, 1);
            boolean usable = health > WithdrawalPolicy.CRITICAL_HEALTH && g.live() && m.reloadStarted < 0;
            boolean clear = usable && lane(level, e, m, p, enemy, now) != null;
            // A second wall contact can be in a long gun's lane when the squad focus is not.
            if (wallOnly && !shared && !clear && usable && g.rounds() >= 6) {
                for (var sector : close.values()) {
                    if (sector.equals(main) || lane(level, e, m, p, enemies.get(sector), now) == null) continue;
                    enemy = enemies.get(sector);
                    clear = true;
                    break;
                }
            }
            // Non-conflict guns are suppression only: require the planner's six-round floor.
            boolean wall = causes.get(m.id) == Evidence.OPPOSITE_WALL;
            var contact = new Contact(enemy.getUUID().toString(), shared ? p.position().subtract(enemy.position()).horizontalDistance() : 0,
                    shared && clear, !shared && clear, shared, now < m.hurtUntil, m.nearMissStress, wall);
            members.add(new Member(m.id.toString(), m.role, health, g, contact, false, m.lastAdvanceAt,
                    shared && !clear && (!wall || usable && !TeamPhaseDirector.pinned(m, now) && now >= m.hurtUntil)
                            ? exits(level, e, p, enemy, field, now, wall) : Map.of()));
        }
        var snapshot = new TeamSnapshot(now, true, defensive ? Posture.DEFENSIVE : Posture.FREE, false, members,
                new Window(false, -1, -1, -1, false), Optional.empty(), Feint.DISABLED);
        orders = decide(captain.getUUID().toString(), e.captain.toString(), snapshot);
        if (wallOnly && !coordinatedWall(orders)) {
            // Not a FLANK: leave ordinary recovery running, and release only these verified pairs.
            if (!defensive && !withdrawal) releaseWall(close, now);
            orders = Map.of();
            retryWallAt = now + LEG;
        }
        if (orders.isEmpty()) {
            TacticalTrace.log(level, e, e.members.get(e.captain), "CQB_REJECT", "reason", "planner_refused",
                    "eligible", close.size(), "members", team.size());
            return false;
        }
        focus = e.target;
        issuer = e.captain;
        conflicts = Map.copyOf(close);
        wallPlan = wallOnly;
        issued = now;
        until = now + LEG + (wallPlan ? WALL_AIM : 0);
        long active = orders.values().stream().filter(Assignment::activeFire).count();
        TacticalTrace.log(level, e, e.members.get(issuer), "CQB_PLAN", "plan", issued, "until", until,
                "status", active == 0 ? "NO_ACTIVE_FIRE" : "CQB_DISLODGE", "activeFire", active,
                "members", team.size(), "quota", AdvancePolicy.moverQuota(team.size()), "contacts", close.size());
        for (var id : team.keySet()) {
            var m = e.members.get(id);
            var p = team.get(id);
            var a = orders.get(id.toString());
            if (close.containsKey(id)) {
                var delta = p.position().subtract(enemies.get(close.get(id)).position());
                TacticalTrace.log(level, e, m, "CQB_CONTACT", "plan", issued, "opponent", close.get(id),
                        "reason", causes.get(id), "horizontal", delta.horizontalDistance(), "dy", delta.y);
            }
            if (m.peek != null) m.peek.cancel(level, e, m, p, now, "cqb_order", false);
            else GunnerBrain.stop(m, p);
            m.aimSince = -1;
            m.burst = 0;
            if (a.destination().isPresent() && !CoverCoordinator.reserve(level, e, m, null, a.destination().get().feet(), now))
                until = now + 1; // execute checks ownership and will not walk to an unclaimed cell.
            TacticalTrace.log(level, e, m, "CQB_" + a.duty(), "plan", issued, "stage", "assigned",
                    "exit", a.destination().map(Destination::feet).orElse(null), "noExit", a.duty() == EVACUATE && a.destination().isEmpty());
        }
        return true;
    }

    static boolean recentSupport(Assignment supporter, Assignment mover, Long shot, long now) {
        return supporter != null && supporter.activeFire() && supporter.sector().equals(mover.sector())
                && shot != null && shot <= now && now - shot <= 3;
    }

    private boolean supported(ServerLevel level, Encounter e, Assignment mover, Pillager enemy, long now) {
        for (var m : e.members.values()) {
            var a = orders.get(m.id.toString());
            if (!recentSupport(a, mover, liveShots.get(m.id), now) || interrupted.contains(m.id)) continue;
            var p = SquadManager.loaded(level, e, m.id);
            if (p == null || SquadTactics.health(p) <= WithdrawalPolicy.CRITICAL_HEALTH) continue;
            var g = gun(m, p, now);
            if (g.rounds() > 0 && !g.reloading() && m.reloadStarted < 0 && !m.needsDraw
                    && lane(level, e, m, p, enemy, now) != null) return true;
        }
        return false;
    }

    boolean execute(ServerLevel level, Encounter e, Encounter.Member m, Pillager p, long now) {
        var a = orders.get(m.id.toString());
        if (a == null) return local.execute(level, e, m, p, now);
        var rival = SquadManager.get(level).squads.get(e.rival);
        var enemy = e.hostile(rival) ? SquadManager.loaded(level, rival, UUID.fromString(a.sector())) : null;
        if (a.activeFire()) {
            GunnerBrain.stop(m, p);
            var g = gun(m, p, now);
            if (!g.live() || m.reloadStarted >= 0 || SquadTactics.health(p) <= WithdrawalPolicy.CRITICAL_HEALTH) return true;
            var eye = lane(level, e, m, p, enemy, now);
            if (eye == null) { until = now; return true; }
            GunnerBrain.stance(m, p, true, false);
            p.getLookControl().setLookAt(eye.x, eye.y, eye.z, 30, 25);
            if (m.aimSince < 0) {
                m.aimSince = now;
                TacticalTrace.log(level, e, m, "AIM_WAIT", "plan", issued, "order", a.duty(), "targetDist", p.position().distanceTo(eye));
            }
            var result = FireControl.fireSuppression(level, e, m, p, now, OrderType.SUPPRESS, eye, false);
            if (result == FireControl.Outcome.SHOT || result == FireControl.Outcome.LAST_SHOT) liveShots.put(m.id, now);
            TacticalTrace.log(level, e, m, "CQB_" + a.duty(), "plan", issued, "stage", "attempt", "result", result);
            return true;
        }
        GunnerBrain.stance(m, p, false, false);
        m.aimSince = -1;
        m.burst = 0;
        if (a.destination().isEmpty()) { GunnerBrain.stop(m, p); return true; }
        var dest = a.destination().get().feet();
        var manager = SquadManager.get(level);
        boolean allowed = enemy != null && manager.occupancy.owns(e.id, m.id, dest, true, now);
        // A wall plan can outlive a 20-tick occupancy lease. Never reclaim a lost reservation.
        if (allowed && wallPlan && (now - issued) % (CoverOccupancy.TTL / 2) == CoverOccupancy.TTL / 2 - 1)
            allowed = CoverCoordinator.reserve(level, e, m, null, dest, now);
        if (wallPlan && (TeamPhaseDirector.pinned(m, now) || now < m.hurtUntil)) allowed = false;
        if (allowed && a.duty() == FLANK && !supported(level, e, a, enemy, now)) {
            GunnerBrain.stop(m, p);
            // Earlier slots must also see a successful support shot, not just an assignment or WAIT.
            if (supportTimedOut(wallPlan, now - issued)) {
                until = now;
                if (wallPlan) releaseWall(conflicts, now);
                retryWallAt = now + LEG;
                TacticalTrace.log(level, e, m, "CQB_BLOCKED", "plan", issued, "reason", "support_lost");
            }
            return true;
        }
        Path path = allowed ? step(level, e, p, dest, new CoverField(level, manager.arena.terrain()), now) : null;
        if (path == null || p.getNavigation().getPath() != path && !p.getNavigation().moveTo(path, MovementState.RUN.speedMultiplier())) {
            GunnerBrain.stop(m, p);
            until = now;
            retryWallAt = now + LEG;
            TacticalTrace.log(level, e, m, "CQB_BLOCKED", "plan", issued, "duty", a.duty(), "exit", dest);
        } else {
            GunnerBrain.movement(m, p, MovementState.RUN);
        }
        return true;
    }
}
