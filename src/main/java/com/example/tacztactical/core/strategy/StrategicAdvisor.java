package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.doctrine.DoctrineProfile;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static com.example.tacztactical.core.OrderType.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo.*;

/** One decision at an order boundary. Own observations only; the caller owns delivery and expiry. */
public final class StrategicAdvisor {
    private StrategicAdvisor() {}

    public enum Tempo { CLOSE_BOUNDING, BROKEN_FIRE_MOVEMENT, OPEN_DOCTRINE, PRESSURE, DEFENSIVE, INDEPENDENT }

    public record Snapshot(int initialSize, List<Role> aliveRoles, boolean captainAlive,
                           double meanHealth, double minHealth, int critical,
                           OrderType currentOrder, int orderIndex, boolean searching,
                           long ticksSinceSeen, long ticksSinceHit, boolean underFire) {
        public Snapshot {
            aliveRoles = List.copyOf(aliveRoles);
            initialSize = Math.max(initialSize, aliveRoles.size());
            meanHealth = health(meanHealth);
            minHealth = health(minHealth);
            critical = Math.clamp(critical, 0, aliveRoles.size());
            ticksSinceSeen = Math.max(0, ticksSinceSeen);
            ticksSinceHit = Math.max(0, ticksSinceHit);
        }

        private static double health(double ratio) {
            return Double.isFinite(ratio) ? Math.clamp(ratio, 0, 1) : 0;
        }
    }

    public record Directive(OrderType order, Tempo tempo, Set<Role> maneuverRoles, Set<Role> baseOfFireRoles,
                            String reason, int cadenceTicks, boolean advance, boolean coordinated) {
        public Directive {
            maneuverRoles = immutableRoles(maneuverRoles);
            baseOfFireRoles = immutableRoles(baseOfFireRoles);
        }

        // Stable enum order in traces across JVM launches.
        private static Set<Role> immutableRoles(Set<Role> roles) {
            return roles.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(roles));
        }
    }

    public static Directive advise(BattleEnvironment env, DoctrineProfile profile, Snapshot s) {
        int alive = s.aliveRoles.size();
        if (!s.captainAlive || !s.aliveRoles.contains(Role.CAPTAIN) || alive < 2) {
            return new Directive(HOLD, INDEPENDENT, Set.of(), Set.of(),
                    alive < 2 ? "no_team" : "no_captain", 40, false, false);
        }
        var base = EnumSet.copyOf(s.aliveRoles);
        if (s.currentOrder == WITHDRAW_TEAM || s.currentOrder == WITHDRAW_REAR) {
            // Do not issue a new order or extend an existing retreat without checking its route.
            return new Directive(s.currentOrder, DEFENSIVE, Set.of(), base, "retreat_active", 40, false, false);
        }
        if (s.meanHealth <= .40 || s.critical >= 2 || (s.underFire && s.minHealth <= .20 && s.meanHealth <= .60)) {
            return new Directive(HOLD, DEFENSIVE, Set.of(), base, "fragile_team", 40, false, true);
        }
        if (2L * alive <= s.initialSize) {
            return new Directive(OVERWATCH, DEFENSIVE, Set.of(), base, "severe_losses", 50, false, true);
        }
        var mobile = EnumSet.noneOf(Role.class);
        for (Role role : base) if (role.defaultWeapon() == WeaponCategory.CLOSE) mobile.add(role);
        if (mobile.isEmpty()) {
            boolean support = !s.searching && s.ticksSinceSeen <= 80 && s.currentOrder != SUPPRESS;
            return new Directive(support ? SUPPRESS : OVERWATCH, DEFENSIVE, Set.of(), base,
                    "no_maneuver_element", 50, false, true);
        }
        base.removeAll(mobile);
        if (env.kind() == OPEN) {
            int cadence = profile.aggression() >= .75 ? 40 : profile.caution() >= .8 ? 70 : 60;
            OrderType order = s.underFire ? SUPPRESS : s.searching ? SCOUT : doctrineOrder(profile, s.orderIndex);
            String reason = s.underFire ? "incoming_hits" : s.searching ? "lost_sight" : "doctrine_rotation";
            return new Directive(order, OPEN_DOCTRINE, mobile, base, reason, cadence, order == FLANK || order == SCOUT, true);
        }

        boolean close = env.kind() == CLOSE;
        int cadence = close ? (profile.aggression() >= .75 ? 30 : 36) : (profile.aggression() >= .75 ? 36 : 48);
        boolean lost = s.searching || s.ticksSinceSeen > 80;
        if (lost || s.ticksSinceHit > 160) {
            // Only the mobile group advances, then takes a short consolidation beat. Never infer a target.
            boolean cover = s.currentOrder == FLANK || (s.underFire && s.currentOrder != SUPPRESS && !lost);
            OrderType order = cover ? (lost ? OVERWATCH : SUPPRESS) : FLANK;
            String reason = lost ? (cover ? "sweep_guard" : "sweep_contact") : (cover ? "stalled_cover" : "stalled_bound");
            return new Directive(order, PRESSURE, mobile, base, reason, cadence, !cover, true);
        }
        if (close) {
            boolean bound = s.currentOrder == SUPPRESS;
            return new Directive(bound ? FLANK : SUPPRESS, CLOSE_BOUNDING, mobile, base,
                    bound ? "close_bound" : s.underFire ? "incoming_hits" : "close_cover", cadence, bound, true);
        }
        // Broken terrain retains each doctrine's opening, with a fourth beat for movement or cover.
        int phase = Math.floorMod(s.orderIndex, 4);
        OrderType order = phase < 3 ? doctrineOrder(profile, phase) : profile.aggression() >= .75 ? SUPPRESS : FLANK;
        if (s.underFire) order = s.currentOrder == SUPPRESS ? FLANK : SUPPRESS;
        return new Directive(order, BROKEN_FIRE_MOVEMENT, mobile, base,
                s.underFire ? "broken_under_fire" : "broken_rotation", cadence, order == FLANK, true);
    }

    /**
     * Runtime squad fallback: with a living captain and at least one healthy support buddy,
     * losing every close-weapon soldier must not freeze the whole squad. Promote one surviving
     * rifleman (then machine gunner/captain if needed) to bound while the rest stay base of fire.
     * The original pure advisories above remain unchanged for independent single-role snapshots.
     */
    public static Directive ensureSupportManeuver(Directive chosen, BattleEnvironment env, Snapshot s) {
        if (!s.captainAlive() || s.aliveRoles().size() < 2 || env.kind() == OPEN) return chosen;
        if (chosen.advance() || !chosen.maneuverRoles().isEmpty()) return chosen;
        if (!chosen.reason().equals("no_maneuver_element") && !chosen.reason().equals("severe_losses")) return chosen;
        if (s.meanHealth() <= .40 || s.critical >= 2) return chosen;
        Role support = null;
        for (Role candidate : List.of(Role.RIFLEMAN, Role.MACHINE_GUNNER, Role.CAPTAIN)) {
            if (s.aliveRoles().contains(candidate)) { support = candidate; break; }
        }
        if (support == null) return chosen;
        var mobile = EnumSet.of(support);
        var base = EnumSet.copyOf(s.aliveRoles());
        base.removeAll(mobile);
        if (base.isEmpty()) return chosen;
        return new Directive(FLANK, env.kind() == CLOSE ? CLOSE_BOUNDING : BROKEN_FIRE_MOVEMENT,
                mobile, base, "support_bound", 48, true, true);
    }

    /** Mirrors the pre-environment SquadTactics rotation, including the two initial support beats. */
    private static OrderType doctrineOrder(DoctrineProfile profile, int index) {
        int phase = Math.floorMod(index, 3);
        if (profile.aggression() >= .75) return phase == 1 ? SUPPRESS : FLANK;
        if (profile.suppressionBias() >= .8) return phase == 2 ? OVERWATCH : SUPPRESS;
        if (profile.reconBias() >= .75) return phase == 1 ? SUPPRESS : OVERWATCH;
        return switch (phase) {
            case 0 -> SUPPRESS;
            case 1 -> FLANK;
            default -> OVERWATCH;
        };
    }
}
