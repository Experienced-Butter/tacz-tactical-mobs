package com.example.tacztactical.runtime;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadCoordinationPolicy;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.situation.FlankSweep;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.strategy.EnvironmentTactics;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Directive;
import com.example.tacztactical.core.terrain.TerrainMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Transient squad reservations. Reports contain only last observed coordinates, never live entities. */
final class CoverCoordinator {
    // Keep the primary's established contact horizon. A moving flank shouldn't veto a
    // position for four seconds without another sighting from any squad member.
    private static final int MEMORY = 80, FLANK_MEMORY = 48;
    /** Twelve seconds without a confirmed hit is the bounded independent pressure fallback. */
    static final long STALE_HIT_TICKS = 240;
    private static final BattleEnvironment OPEN = BattleEnvironment.of(EnvironmentKind.OPEN);
    private record Report(Point eye, long tick, String source) {}
    private final Map<UUID, Report> reports = new HashMap<>();
    private UUID focus;
    private long nextPlan;
    private TerrainMap terrain;
    private int[] segments;
    private UUID observedPrimary;
    private UUID snapshotTarget;
    private boolean reportsChanged;
    private long snapshotAt = -1;
    List<Point> threats = List.of();

    void remember(UUID enemy, Point eye, long now) {
        remember(enemy, eye, now, "TEAM_VISUAL_EYE");
    }

    private void remember(UUID enemy, Point eye, long now, String source) {
        if (enemy == null || eye == null || now < 0 || !Double.isFinite(eye.x())
                || !Double.isFinite(eye.y()) || !Double.isFinite(eye.z())) return;
        var previous = reports.get(enemy);
        if (previous != null && previous.tick > now) return;
        boolean moved = previous == null || !previous.eye.equals(eye);
        if (!moved && previous.tick == now) return;
        reports.put(enemy, new Report(eye, now, source));
        // A stationary primary still refreshes its real timestamp, but cannot reorder the flank list.
        if (moved || !enemy.equals(observedPrimary)) reportsChanged = true;
    }

    /** A missing primary vetoes shooting, not the defensive use of newer flank reports. */
    void refreshReports(UUID target, Vec3 lastSeen, long seenAt, long now) {
        reportsChanged |= reports.entrySet().removeIf(entry -> {
            long tick = entry.getValue().tick;
            int ttl = entry.getKey().equals(target) ? MEMORY : FLANK_MEMORY;
            return tick < 0 || tick > now || now - tick > ttl;
        });
        var last = reports.get(target);
        // A feet sample is a fallback only. Keep exact eyes on a tie, and never promote a hit sector.
        if (target != null && lastSeen != null && seenAt >= 0 && seenAt <= now && now - seenAt <= MEMORY
                && (last == null || last.tick < seenAt)) {
            remember(target, point(lastSeen.add(0, Stance.STANDING.eyeHeight, 0)), seenAt, "LAST_SEEN_FEET");
        }
        snapshotAt = now;
        // Expiry and feet fallback run every tick. Only reuse the immutable geometry, never a firing grant.
        if (!reportsChanged && Objects.equals(target, snapshotTarget)) return;
        var primary = reports.get(target);
        observedPrimary = primary == null ? null : target;
        snapshotTarget = target;
        reportsChanged = false;
        var result = new ArrayList<Point>(reports.size());
        if (primary != null) result.add(primary.eye);
        reports.entrySet().stream().filter(r -> !r.getKey().equals(target))
                .sorted(Comparator.<Map.Entry<UUID, Report>>comparingLong(r -> r.getValue().tick).reversed()
                        .thenComparing(Map.Entry::getKey))
                .map(r -> r.getValue().eye).distinct().filter(p -> primary == null || !p.equals(primary.eye)).forEach(result::add);
        threats = List.copyOf(result);
    }

    boolean knows(UUID target, long now) {
        return snapshotAt == now && target != null && target.equals(observedPrimary);
    }

    // A fresh flank may guide a defensive return when the primary drops. Never a firing grant.
    Point defensiveEye(long now) {
        return snapshotAt == now && !threats.isEmpty() ? threats.getFirst() : null;
    }

    Point observed(UUID target, long now, int maxAge) {
        var report = reports.get(target);
        return report != null && report.tick <= now && now - report.tick <= maxAge ? report.eye : null;
    }

    /** Timestamp of the actual eye report only. A remembered feet fallback cannot mint a preparation. */
    long visualTick(UUID target) {
        var report = reports.get(target);
        return report != null && "TEAM_VISUAL_EYE".equals(report.source) ? report.tick : -1;
    }

    /** No refresh, point lookup by the caller, or implicit promotion of a clue to an observation. */
    P0Diagnostics.Report reportInfo(UUID target, long now) {
        var report = reports.get(target);
        return report == null ? new P0Diagnostics.Report("NONE", -1)
                : new P0Diagnostics.Report(report.source, P0Diagnostics.age(now, report.tick));
    }

    /** Bounded primary-first selection view; the defensive snapshot above is never truncated. */
    List<Point> ordered(UUID target, long now) {
        refreshReports(target, null, -1, now);
        return knows(target, now) ? threats.subList(0, Math.min(8, threats.size())) : List.of();
    }

    static Point point(Vec3 v) { return new Point(v.x, v.y, v.z); }

    /** Called from the existing staggered sensor task. A hit grants a direction to check, not a position. */
    void observe(ServerLevel level, Encounter e, Encounter.Member m, Pillager observer, long now) {
        if (!e.arena || e.target == null) return;
        var others = CombatTarget.candidates(level, e);
        int incoming = -1;
        if (m.incoming != null && !m.incoming.equals(e.target)) {
            for (int i = 0; i < others.size(); i++) {
                var other = others.get(i);
                if (!other.getUUID().equals(m.incoming)) continue;
                if (Perception.canTrace(level, e, observer, other, 56)) incoming = i;
                break;
            }
        }
        m.incoming = null;
        var look = observer.getViewVector(1);
        var eye = observer.getEyePosition();
        int range = m.role.needsWarningShot() ? 80 : 56;
        m.coverCursor = FlankSweep.scan(others.size(), m.coverCursor, m.slot, incoming, i -> {
            var other = others.get(i);
            return !other.getUUID().equals(e.target) && Perception.inView(look, other.getEyePosition().subtract(eye))
                    && Perception.canTrace(level, e, observer, other, range);
        }, i -> {
            var other = others.get(i);
            if (observer.hasLineOfSight(other)) remember(other.getUUID(), point(other.getEyePosition()), now);
        });
    }

    static Purpose purpose(Role role, OrderType order, double distance, boolean assault) {
        if (order == OrderType.WITHDRAW_TEAM || order == OrderType.WITHDRAW_REAR) return null;
        if (role == Role.ASSAULTER && order == OrderType.SCOUT) return null;
        if (role == Role.ASSAULTER && distance > 8 && (order == OrderType.FLANK || assault && order == OrderType.HOLD)) {
            return Purpose.RELAY;
        }
        if (role == Role.SHOTGUNNER && distance > 8 || role == Role.ASSAULTER && distance > 16
                || order == OrderType.FLANK && role == Role.RIFLEMAN && distance > 14) return Purpose.ADVANCE;
        return Purpose.STATION;
    }

    static boolean pushes(Encounter e, Role role, TacticAdvisor.Advice advice, boolean linked) {
        return pushes(e, role, advice, linked, -1);
    }

    /**
     * A linked commander still controls OPEN-ground aggression. An unlinked assault-profile
     * ASSAULTER may break a prolonged no-hit cover loop only in an arena and only toward
     * already observed contact; a fresh confirmed team hit withdraws the pressure fallback.
     */
    static boolean pushes(Encounter e, Role role, TacticAdvisor.Advice advice, boolean linked, long now) {
        if (e.environment.kind() == EnvironmentKind.OPEN) {
            if (linked && e.profile.aggression() >= .75 && !advice.keepDistance()) return true;
            long quietSince = Math.max(e.lastHitAt, e.engagedSince);
            if (now < 0 || linked || role != Role.ASSAULTER || !e.arena || e.profile.aggression() < .75
                    || advice.keepDistance() || quietSince < 0 || now < quietSince) return false;
            return now - quietSince >= STALE_HIT_TICKS;
        }
        return EnvironmentTactics.shouldPush(role, e.environment, e.profile)
                && (!advice.keepDistance() || EnvironmentTactics.acceptsCloseEnemy(role, e.environment));
    }

    static boolean maneuver(Role role, Directive directive) {
        return directive != null && directive.coordinated() && directive.advance()
                && directive.maneuverRoles().contains(role) && !directive.baseOfFireRoles().contains(role);
    }

    static boolean sweeping(Encounter e, Role role, Directive directive) {
        return e.environment.kind() != EnvironmentKind.OPEN && maneuver(role, directive)
                && (e.state == CombatState.SEARCH || e.lastSeen == null);
    }

    static Purpose purpose(Role role, OrderType order, double distance, boolean push,
                           BattleEnvironment env, Directive directive) {
        if (env.kind() == EnvironmentKind.OPEN) return purpose(role, order, distance, push);
        if (order == OrderType.WITHDRAW_TEAM || order == OrderType.WITHDRAW_REAR) return null;
        boolean directed = directive != null && directive.coordinated();
        boolean advancing = directed ? directive.order() == order && maneuver(role, directive) : push;
        if (!advancing) return Purpose.STATION;
        if (order == OrderType.SCOUT) return null; // Leave the actual sweep to GunnerBrain.
        boolean close = env.kind() == EnvironmentKind.CLOSE;
        if (role == Role.ASSAULTER && distance > (close ? 8 : 11)) return Purpose.RELAY;
        if (role == Role.SHOTGUNNER && distance > (close ? 6 : 8)) return Purpose.ADVANCE;
        if (role == Role.RIFLEMAN && directed && distance > (close ? 12 : 16)) return Purpose.ADVANCE;
        return Purpose.STATION;
    }

    static double range(Foot f, Point target) { return Math.hypot(f.x() + .5 - target.x(), f.z() + .5 - target.z()); }

    static double travel(Member member, Foot hide, Point target, double steps) {
        return travel(member, hide, target, steps, OPEN);
    }

    static double travel(Member member, Foot hide, Point target, double steps, BattleEnvironment env) {
        if (steps < 0 || steps > CoverField.MAX_TRAVEL || Math.abs(hide.y() - member.feet().y()) > 4) return -1;
        // A supporting station is local, not a disguised 16-block assault.
        if (member.purpose() == Purpose.STATION && env.kind() != EnvironmentKind.OPEN
                && steps > (env.kind() == EnvironmentKind.CLOSE ? 5 : 8)) return -1;
        double distance = range(hide, target);
        if (member.purpose() != Purpose.STATION && range(member.feet(), target) - distance < 1.5) return -1;
        if (member.purpose() != Purpose.RELAY && distance > FireControl.range(member.role(), env)) return -1;
        return steps;
    }

    /** Scoring only: keep distant dry paths eligible when nearer slots are occupied. */
    static double allocationCost(double steps) {
        double beyond = Math.max(0, steps - 6);
        return steps + .15 * beyond * beyond;
    }

    static boolean inRange(Role role, Vec3 feet, Point target) {
        return inRange(role, feet, target, OPEN);
    }

    static boolean inRange(Role role, Vec3 feet, Point target, BattleEnvironment env) {
        int limit = FireControl.range(role, env);
        return feet.distanceToSqr(target.x(), target.y() - Stance.STANDING.eyeHeight, target.z()) <= limit * limit;
    }

    static boolean usablePeek(Field field, Member member, Foot hide, List<Point> enemies) {
        return usablePeek(field, member, hide, enemies, OPEN);
    }

    static boolean usablePeek(Field field, Member member, Foot hide, List<Point> enemies, BattleEnvironment env) {
        if (member.purpose() == Purpose.RELAY) return true;
        if (enemies.isEmpty()) return false;
        var primary = enemies.getFirst();
        // The allocator already required a peek. Near the limit another side may be in range.
        if (CoverField.center(hide).distanceToSqr(primary.x(), primary.y() - Stance.STANDING.eyeHeight, primary.z())
                <= Math.pow(FireControl.range(member.role(), env) - 2, 2)) return true;
        var options = CoverTactics.peeks(field, hide, enemies, member.role(), member.acceptSpread());
        return options.stream().anyMatch(p -> inRange(member.role(), CoverField.center(p.feet()), primary, env));
    }

    void replan() { nextPlan = 0; }

    int[] segments(TerrainMap map) {
        if (terrain != map) {
            terrain = map;
            segments = CoverField.segments(map);
        }
        return segments;
    }

    static void release(ServerLevel level, Encounter e, Encounter.Member m, boolean exit, String reason) {
        if (!e.arena) return;
        var old = SquadManager.get(level).occupancy.release(m.id, exit);
        if (old != null) TacticalTrace.log(level, e, m, "COVER_RELEASE", "cover", old.cover(),
                "feet", old.feet(), "exit", exit, "reason", reason);
    }

    static boolean reserve(ServerLevel level, Encounter e, Encounter.Member m, String cover, Foot feet, long now) {
        var registry = SquadManager.get(level).occupancy;
        boolean renewal = registry.owns(e.id, m.id, feet, cover == null, now);
        if (!registry.claim(e.id, m.id, cover, feet, now)) return false;
        if (!renewal) TacticalTrace.log(level, e, m, "COVER_OCCUPY", "cover", cover,
                "feet", feet, "exit", cover == null, "until", now + CoverOccupancy.TTL);
        return true;
    }

    void update(ServerLevel level, Encounter e, TerrainMap map, long now) {
        if (!e.arena || map == null || e.target == null || e.withdrawing() || e.reactingToFirstContact(now)
                || !e.phase.localRecovery()) return;
        var rival = SquadManager.get(level).squads.get(e.rival);
        if (rival != null) reportsChanged |= reports.keySet().retainAll(rival.members.keySet());
        refreshReports(e.target, e.lastSeen, e.seenAt, now);
        if (e.command != null && now == e.command.deliveryTick() && e.environment.kind() != EnvironmentKind.OPEN) replan();
        if (now < e.holdUntil || !knows(e.target, now) || now < nextPlan && e.target.equals(focus)) return;
        nextPlan = now + 10;
        focus = e.target;
        var primary = threats.getFirst();
        var captain = SquadManager.loaded(level, e, e.captain);
        var reserved = new HashSet<String>();
        var occupied = new HashSet<Foot>();
        var free = new ArrayList<Member>();
        var costs = new HashMap<String, double[]>();
        var orders = new HashMap<String, OrderType>();
        var nearest = new double[map.cellCount()];
        Arrays.fill(nearest, -1);
        for (var m : e.members.values()) {
            if (m.peek != null) {
                reserved.add(m.peek.assignment.cover().id());
                occupied.add(m.peek.assignment.cover().hide()); // The primary can rotate to a different face.
                continue;
            }
            if (m.role == Role.SNIPER || now < m.coverAfter || now < m.relocateUntil || m.needsDraw) continue;
            Pillager p = SquadManager.loaded(level, e, m.id);
            if (p == null || SquadTactics.health(p) <= WithdrawalPolicy.CRITICAL_HEALTH) continue;
            var feet = new Foot(p.getBlockX(), p.getBlockY(), p.getBlockZ());
            if (!map.ground(feet.x() - map.originX(), feet.z() - map.originZ())) continue;
            boolean linked = captain != null && captain.isAlive()
                    && SquadCoordinationPolicy.inCommandRange(true, captain.distanceToSqr(p));
            if (e.awaitingDirective(now, linked)) continue;
            var order = e.command != null && e.command.canStart(now, captain != null, linked) ? e.command.type() : OrderType.HOLD;
            // Recovery can expose from the current station, never travel to a different hide.
            if (!PeekController.arrived(p.position(), feet) || !e.phase.canPeek(m.id)) continue;
            Purpose use = Purpose.STATION;
            String id = m.id.toString();
            free.add(new Member(id, m.role, feet, use, m.role == Role.MACHINE_GUNNER && !m.noProne));
            orders.put(id, order);
            double[] paths = CoverField.dryCosts(map, feet, true);
            costs.put(id, paths);
            for (int i = 0; i < paths.length; i++) {
                if (paths[i] >= 0 && (nearest[i] < 0 || paths[i] < nearest[i])) nearest[i] = paths[i];
            }
        }
        if (free.isEmpty()) return;
        var field = new CoverField(level, map);
        var candidates = field.candidates(threats, nearest, segments(map), reserved);
        var registry = SquadManager.get(level).occupancy;
        candidates.removeIf(c -> occupied.contains(c.hide()) || !registry.free(e.id, null, c.id(), c.hide(), now));
        // Never award a cover cell already occupied by the opposing squad: sharing a trunk
        // produced absurd face-to-face "coexistence". This is live position, not hidden intent.
        if (rival != null) {
            var enemyFeet = new ArrayList<Foot>();
            for (var id : rival.members.keySet()) {
                Pillager enemy = SquadManager.loaded(level, rival, id);
                if (enemy != null && enemy.isAlive()) enemyFeet.add(new Foot(enemy.getBlockX(), enemy.getBlockY(), enemy.getBlockZ()));
            }
            candidates.removeIf(c -> enemyFeet.stream().anyMatch(f -> f.equals(c.hide())
                    || CoverField.center(f).distanceToSqr(CoverField.center(c.hide())) < 16.0));
        }
        var plan = CoverTactics.plan(field, free, candidates, threats, (member, candidate) -> {
            if (!member.feet().equals(candidate.hide())) return -1;
            var actor = e.members.get(UUID.fromString(member.id()));
            if (now < actor.avoidUntil && candidate.id().equals(actor.avoidCover)) return -1;
            double cost = travel(member, candidate.hide(), primary, costs.get(member.id())[field.index(candidate.hide())], e.environment);
            return cost >= 0 && usablePeek(field, member, candidate.hide(), threats, e.environment) ? allocationCost(cost) : -1;
        });
        var awardedCover = new HashSet<String>(reserved);
        for (var member : free) {
            var m = e.members.get(UUID.fromString(member.id()));
            var assignment = plan.assigned().get(member.id());
            if (assignment != null && !awardedCover.add(assignment.cover().id())) {
                if (now >= m.unavailableAt) {
                    m.unavailableAt = now + 60;
                    TacticalTrace.log(level, e, m, "COVER_DUPLICATE_REJECTED", "cover", assignment.cover().id(),
                            "reason", "already_claimed");
                }
                continue;
            }
            if (assignment == null) {
                if (now >= m.unavailableAt) {
                    m.unavailableAt = now + 60;
                    TacticalTrace.log(level, e, m, "COVER_UNAVAILABLE", "order", orders.get(member.id()),
                            "purpose", member.purpose(), "reason", plan.unassigned().get(member.id()),
                            "candidates", candidates.size(), "threats", threats.size());
                }
                continue;
            }
            if (!reserve(level, e, m, assignment.cover().id(), assignment.cover().hide(), now)) {
                TacticalTrace.log(level, e, m, "COVER_DUPLICATE_REJECTED", "cover", assignment.cover().id(),
                        "reason", "foot_or_rival_reserved");
                continue;
            }
            m.peek = new PeekController(assignment, e.target, primary, now, orders.get(member.id()), e.environment);
            m.aimSince = -1;
            m.burst = 0;
            m.nextMove = now;
            m.peek.trace(level, e, m, assignment.event().name(), "assigned");
        }
    }
}
