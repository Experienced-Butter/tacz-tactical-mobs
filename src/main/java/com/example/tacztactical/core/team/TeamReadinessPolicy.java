package com.example.tacztactical.core.team;

import com.example.tacztactical.core.WithdrawalPolicy;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.TeamSnapshot.Member;

import java.util.*;

/** No command here is a phase, an assignment or a shot receipt. One instance per encounter. */
public final class TeamReadinessPolicy {
    public static final int TICKS = 8, BACKOFF = 5;
    private final Map<UUID, Integer> tries = new HashMap<>();
    private UUID lastFocus;
    private long nextGrant;
    private Order order;

    public record Order(UUID issuer, UUID focus, Set<UUID> linked, Map<UUID, String> guns,
                        Point area, long observedAt, long start) {
        public Order {
            linked = Set.copyOf(linked);
            guns = Map.copyOf(guns);
            if (focus == null || area == null || !linked.contains(issuer) || linked.size() < WithdrawalPolicy.MIN_TEAM
                    || guns.isEmpty() || guns.size() > 2 || !linked.containsAll(guns.keySet())
                    || !fresh(observedAt, start)) throw new IllegalArgumentException("Invalid preparation");
        }
        public boolean valid(UUID captain, UUID target, long now) {
            return issuer.equals(captain) && focus.equals(target) && now >= start && now - start < TICKS
                    && fresh(observedAt, now);
        }
    }

    private static boolean fresh(long tick, long now) { return tick >= 0 && tick <= now && now - tick <= 12; }

    /** A physical lane is necessary, never sufficient. Unknown or long waits are not a short recovery. */
    public static boolean candidate(Member m, boolean operational, boolean needsPose, long cooldownMs,
                                    long nextShot, long relocate) {
        var g = m.gun();
        // g.ready() describes a usable gun, not a raised/settled firing pose. Requiring !ready()
        // here rejected every physically ready gunner who merely needed the authorized prep.
        return operational && !g.reloading() && !g.warningOnly() && g.rounds() > 0
                && !m.closeConflict() && !m.contact().recentlyHit() && m.health() > WithdrawalPolicy.CRITICAL_HEALTH
                && (m.contact().aimedLane() || m.contact().suppressionLane() && g.rounds() >= 6)
                && cooldownMs <= 50L * TICKS && nextShot <= TICKS && relocate <= TICKS
                && (needsPose || cooldownMs > 0 || nextShot > 0 || relocate > 0);
    }

    public Order order() { return order; }

    public boolean grant(TeamPhasePlanner.Status status, UUID captain, UUID focus, Set<UUID> linked,
                         Map<UUID, String> candidates, Point area, long observedAt, long now) {
        return status == TeamPhasePlanner.Status.NO_ACTIVE_FIRE
                && issue(captain, focus, linked, candidates, area, observedAt, now, 2);
    }

    /** Separate instance for a cold reserve. Never suspend or replace the sole fixed shooter. */
    public boolean grantUnderstudy(TeamPhasePlan plan, UUID captain, UUID focus, Set<UUID> linked,
                                   Map<UUID, String> candidates, Point area, long observedAt, long now) {
        if (plan == null || plan.phase() != TeamPhasePlan.Phase.HOLD_FIRE || plan.issuedAt() != now
                || plan.leaseTicks() < TICKS || !fresh(observedAt, now) || now - observedAt > 6
                || plan.assignments().size() != linked.size()
                || !linked.stream().allMatch(id -> plan.assignments().containsKey(id.toString()))
                || plan.assignments().values().stream().anyMatch(a -> a.duty() == TeamPhasePlan.Duty.RELOAD)
                || plan.assignments().values().stream().filter(TeamPhasePlan.Assignment::activeFire).count() != 1)
            return false;
        var reserves = new HashMap<UUID, String>();
        for (var id : linked) if (candidates.containsKey(id)
                && plan.assignments().get(id.toString()).duty() == TeamPhasePlan.Duty.OVERWATCH)
            reserves.put(id, candidates.get(id));
        return issue(captain, focus, linked, reserves, area, observedAt, now, 1);
    }

    private boolean issue(UUID captain, UUID focus, Set<UUID> linked, Map<UUID, String> candidates,
                          Point area, long observedAt, long now, int limit) {
        if (order != null || captain == null || focus == null
                || !linked.contains(captain) || linked.size() < WithdrawalPolicy.MIN_TEAM || area == null
                || !fresh(observedAt, now) || now < nextGrant) return false;
        if (!focus.equals(lastFocus)) tries.clear();
        lastFocus = focus;
        var selected = new LinkedHashMap<UUID, String>();
        candidates.keySet().stream().filter(linked::contains).filter(id -> tries.getOrDefault(id, 0) < 2)
                .sorted(Comparator.comparingInt((UUID id) -> tries.getOrDefault(id, 0)).thenComparing(UUID::compareTo))
                .limit(limit).forEach(id -> selected.put(id, candidates.get(id)));
        if (selected.isEmpty()) return false;
        order = new Order(captain, focus, linked, selected, area, observedAt, now);
        selected.keySet().forEach(id -> tries.merge(id, 1, Integer::sum));
        return true;
    }

    public void finish(long now, boolean planned) {
        if (planned) tries.clear();
        else if (order != null) nextGrant = now + BACKOFF;
        order = null;
    }
}
