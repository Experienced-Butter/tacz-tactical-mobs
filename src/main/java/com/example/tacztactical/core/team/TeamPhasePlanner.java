package com.example.tacztactical.core.team;

import com.example.tacztactical.core.AdvancePolicy;
import com.example.tacztactical.core.FocusPolicy;
import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.conflict.ForceBalancePolicy;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.TeamPhasePlan.*;
import com.example.tacztactical.core.team.TeamSnapshot.*;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.*;

/** Pure command-boundary decision. Neither the legacy advance flag nor mutual silence grants a move. */
public final class TeamPhasePlanner {
    private static final int LEASE = 48, SHORT_LEG = 24, SUPPRESSION_ROUNDS = 6;
    private static final Comparator<Member> ROTATION = Comparator.comparingLong(Member::lastMoveTick)
            .thenComparing(Member::id);

    private TeamPhasePlanner() {}

    public enum Status { PLANNED, NO_COMMANDER, NO_TEAM, WITHDRAWING, NO_ACTIVE_FIRE }
    public record Result(Status status, Optional<TeamPhasePlan> plan) {
        public Result {
            if (status == null || (status == Status.PLANNED) != plan.isPresent())
                throw new IllegalArgumentException("Inconsistent plan status");
        }
        private static Result refused(Status status) { return new Result(status, Optional.empty()); }
    }

    public static Result plan(TeamSnapshot s) {
        return plan(s, false);
    }

    /** Only ordinary stationary fire changes preference. Do not displace a locked suppressor. */
    public static Result planDirectHold(TeamSnapshot s) {
        return plan(s, true);
    }

    private static Result plan(TeamSnapshot s, boolean directHold) {
        if (!s.commanderAlive() || s.posture() == Posture.INDEPENDENT
                || s.members().stream().noneMatch(m -> m.role() == Role.CAPTAIN))
            return Result.refused(Status.NO_COMMANDER);
        if (s.members().size() < WithdrawalPolicy.MIN_TEAM) return Result.refused(Status.NO_TEAM);
        if (s.posture() == Posture.WITHDRAWING) return Result.refused(Status.WITHDRAWING);

        Map<String, Assignment> orders = new HashMap<>();
        int quota = AdvancePolicy.moverQuota(s.members().size());
        Phase phase = HOLD_FIRE;
        int floor = 1;
        if (s.members().stream().anyMatch(Member::closeConflict)) {
            dislodge(s, orders, quota);
            phase = CQB_DISLODGE;
        } else if (s.posture() == Posture.FREE && !s.pinned() && s.window().observed()
                && s.feint() != Feint.WAITING && s.feint() != Feint.FAILED && s.feint() != Feint.PURSUED) {
            if (maneuver(s, orders, Route.FORWARD, quota, 1, directHold)) {
                phase = LIMITED_ADVANCE;
            } else if (s.window().stalled()) {
                if (superior(s) && maneuver(s, orders, Route.BREACH, Math.min(2, quota),
                        s.opposition().orElseThrow().activeGuns() + 1, false)) {
                    phase = BREACH;
                    floor = s.opposition().orElseThrow().activeGuns() + 1;
                } else if (s.feint() == Feint.AVAILABLE && maneuver(s, orders, Route.REAR, 1, 1, false)) {
                    phase = FEINT_WITHDRAW;
                }
            }
        }

        // Locked assignments include each moving sector's designated suppressor. Never reload them.
        var locked = java.util.Set.copyOf(orders.keySet());
        for (Member m : s.members()) orders.putIfAbsent(m.id(), directHold && phase == HOLD_FIRE
                && m.gun().live() && m.contact().aimedLane() ? still(m, AIMED_FIRE, 1) : station(m));
        long active = orders.values().stream().filter(Assignment::activeFire).count();
        if (active < floor) return Result.refused(Status.NO_ACTIVE_FIRE);
        boolean spareFire = active > floor;
        if (s.members().stream().noneMatch(m -> m.gun().reloading())) {
            s.members().stream().filter(m -> !locked.contains(m.id()) && m.hardCover() && m.gun().canReload())
                    .filter(m -> 3L * m.gun().rounds() < m.gun().capacity())
                    .filter(m -> !orders.get(m.id()).activeFire() || spareFire)
                    .min(Comparator.comparingInt((Member m) -> m.gun().rounds()).thenComparing(Member::id))
                    .ifPresent(m -> orders.put(m.id(), still(m, RELOAD, 0)));
        }
        var plan = new TeamPhasePlan(phase, s.tick(), LEASE, floor, orders);
        return new Result(Status.PLANNED, Optional.of(plan));
    }

    private static Assignment still(Member m, Duty duty, int rounds) {
        return new Assignment(duty, STATIONARY, Optional.empty(), m.contact().sector(), rounds);
    }

    private static boolean suppressor(Member m) {
        return m.gun().live() && m.gun().rounds() >= SUPPRESSION_ROUNDS && m.contact().suppressionLane();
    }

    private static Assignment station(Member m) {
        if (m.gun().live() && m.contact().aimedLane() && !(m.role() == Role.MACHINE_GUNNER && suppressor(m)))
            return still(m, AIMED_FIRE, 1);
        if (suppressor(m)) return still(m, SUPPRESS, SUPPRESSION_ROUNDS);
        return still(m, OVERWATCH, 0);
    }

    private static boolean superior(TeamSnapshot s) {
        if (s.opposition().isEmpty()) return false;
        var enemy = s.opposition().orElseThrow();
        var members = s.members();
        var own = ForceBalancePolicy.measure(members.size(), members.stream().map(Member::role).toList(),
                true, members.stream().mapToDouble(Member::health).toArray());
        long supplied = members.stream().filter(m -> m.gun().live() && 2L * m.gun().rounds() >= m.gun().capacity()).count();
        return own.meanHealth() >= .70 && own.power() > enemy.power() && 2 * supplied > members.size()
                && enemy.activeGuns() < members.size();
    }

    /** Fastest suppression cadence is one round every two ticks. Retain a fresh burst after arrival. */
    public static int supportBudget(int capacity, int etaTicks) {
        return Math.max(SUPPRESSION_ROUNDS, capacity / 6) + (etaTicks + 1) / 2;
    }

    /** Reserve one stationary gun covering each moving sector. A failed attempt never mutates orders. */
    private static boolean maneuver(TeamSnapshot s, Map<String, Assignment> orders, Route route, int quota,
                                    int floor, boolean budgeted) {
        var occupied = new HashSet<Foot>();
        var supports = new HashMap<String, Member>();
        long active = s.members().stream().filter(m -> station(m).activeFire()).count();
        Comparator<Member> priority = route == Route.BREACH
                ? Comparator.comparing((Member m) -> m.role().defaultWeapon() != WeaponCategory.CLOSE).thenComparing(ROTATION)
                : ROTATION;
        if (budgeted) priority = Comparator.comparing((Member m) -> !m.routes().containsKey(route)
                || !m.routes().get(route).reliefWindow()).thenComparing(ROTATION);
        // Keep the commander available for real sector support before considering a follow-up leg.
        if (route == Route.FORWARD) priority = Comparator.comparing((Member m) -> m.role() == Role.CAPTAIN)
                .thenComparing(priority);
        for (Member m : s.members().stream().sorted(priority).toList()) {
            if (occupied.size() >= quota) break;
            Destination d = m.routes().get(route);
            if (orders.containsKey(m.id()) || !eligible(m, route, d) || occupied.contains(d.feet())) continue;
            if (route == Route.FORWARD && m.role() == Role.CAPTAIN) {
                var front = s.members().stream().filter(a -> a != m && a.gun().live()
                        && a.health() > MovementThreatPolicy.LOW_HEALTH && a.contact().sector().equals(m.contact().sector()))
                        .mapToDouble(a -> a.contact().distance()).min();
                // A supported last resort is preferable to locking an entire distant sector in place.
                if (front.isPresent() && d.remainingDistance() < front.getAsDouble() + 1
                        && (!occupied.isEmpty() || front.getAsDouble() <= m.gun().band().outer())) continue;
            }
            boolean firing = station(m).activeFire();
            if (active - (firing ? 1 : 0) < floor) continue;
            String sector = m.contact().sector();
            Member support = supports.get(sector);
            if (budgeted && support != null && support.gun().rounds() < supportBudget(support.gun().capacity(), d.etaTicks()))
                continue;
            if (support == null) {
                support = s.members().stream().filter(a -> a != m && !orders.containsKey(a.id()))
                        .filter(a -> a.contact().sector().equals(sector) && suppressor(a))
                        .filter(a -> !budgeted || a.gun().rounds() >= supportBudget(a.gun().capacity(), d.etaTicks()))
                        .filter(a -> route != Route.REAR || a.hardCover())
                        .max(Comparator.comparingInt((Member a) -> a.gun().rounds()).thenComparing(Member::id))
                        .orElse(null);
                if (support == null) continue;
                supports.put(sector, support);
                orders.put(support.id(), still(support, SUPPRESS, SUPPRESSION_ROUNDS));
            }
            boolean walking = route == Route.FORWARD && d.etaTicks() <= SHORT_LEG && s.window().effectiveSuppression()
                    && MovementThreatPolicy.choose(suppressor(m), m.contact().suppressionLane(), m.health(),
                    m.contact().recentlyHit(), m.contact().nearMissStress(), m.contact().distance())
                    == MovementThreatPolicy.Mode.SUPPRESSIVE_WALK;
            int rounds = walking || budgeted && d.reliefWindow() ? SUPPRESSION_ROUNDS : minimumToMove(m, route);
            orders.put(m.id(), new Assignment(route == Route.REAR ? DECOY : MOVE,
                    walking ? ASSAULT_WALK : SPRINT_BOUND, Optional.of(d), sector, rounds));
            occupied.add(d.feet());
            if (firing) active--;
        }
        return !occupied.isEmpty();
    }

    private static int minimumToMove(Member m, Route route) {
        return route == Route.BREACH ? Math.min(3, m.gun().capacity()) : 1;
    }

    // Compare holding an aimed lane with moving to unverified cover. A blind overshoot
    // costs more than the same distance at the far end; a large gain can still pay for it.
    private static double blindMoveGain(Member m, Destination d) {
        var band = m.gun().band();
        double excess = m.contact().distance() - band.outer();
        double overshoot = Math.max(0, band.ideal() - d.remainingDistance());
        return excess - 4 * overshoot;
    }

    private static boolean eligible(Member m, Route route, Destination d) {
        var c = m.contact();
        if (d == null || d.etaTicks() > LEASE || !m.gun().live() || m.health() <= MovementThreatPolicy.LOW_HEALTH
                || c.recentlyHit() || c.nearMissStress() >= MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD) return false;
        return switch (route) {
            case FORWARD -> m.role().defaultWeapon() != WeaponCategory.CLOSE && d.hardCover()
                    && (!d.reliefWindow() || m.gun().rounds() >= SUPPRESSION_ROUNDS)
                    && (!c.aimedLane() || d.reliefWindow() || blindMoveGain(m, d) > 0)
                    && d.remainingDistance() < c.distance() && !FocusPolicy.immediateThreat(d.remainingDistance());
            case BREACH -> FocusPolicy.immediateThreat(c.distance()) && d.etaTicks() <= SHORT_LEG
                    && d.remainingDistance() < c.distance() && m.gun().rounds() >= minimumToMove(m, route);
            case REAR -> m.hardCover() && d.hardCover() && d.remainingDistance() > c.distance();
            case FLANK -> false; // A CQB exit is never an ordinary maneuver.
        };
    }

    private static void dislodge(TeamSnapshot s, Map<String, Assignment> orders, int quota) {
        var occupied = new HashSet<Foot>();
        for (Member m : s.members().stream().filter(Member::closeConflict).sorted(ROTATION).toList()) {
            var c = m.contact();
            boolean fit = m.gun().live() && m.health() > WithdrawalPolicy.CRITICAL_HEALTH;
            if (fit && c.aimedLane()) {
                orders.put(m.id(), still(m, CLOSE_FIRE, 1));
                continue;
            }
            var flank = m.routes().get(Route.FLANK);
            if (fit && s.posture() == Posture.FREE && quota > 0 && flank != null
                    && flank.etaTicks() <= SHORT_LEG && occupied.add(flank.feet())) {
                orders.put(m.id(), new Assignment(FLANK, SPRINT_BOUND, Optional.of(flank), c.sector(), 1));
                quota--;
            } else {
                var rear = Optional.ofNullable(m.routes().get(Route.REAR))
                        .filter(d -> d.etaTicks() <= LEASE && occupied.add(d.feet()));
                orders.put(m.id(), new Assignment(EVACUATE, SPRINT_BOUND, rear, c.sector(), 0));
            }
        }
    }
}
