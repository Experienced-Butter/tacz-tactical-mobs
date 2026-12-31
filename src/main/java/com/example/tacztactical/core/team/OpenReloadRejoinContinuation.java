package com.example.tacztactical.core.team;

import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadRejoinPolicy.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;

/** One adjacent HOLD only. Carries identity, never movement, receipts, fire rights or a new budget. */
public record OpenReloadRejoinContinuation(long oldPlan, long expired, UUID captain, Set<UUID> roster) {
    private static final int WAIT_TICKS = 8;

    public OpenReloadRejoinContinuation {
        roster = Set.copyOf(roster);
    }

    public static boolean canPause(boolean enabled, TeamPhaseValidity validity, long issued, int lease,
                                   long now, boolean wasMoving, boolean pinned) {
        return enabled && wasMoving && !pinned && validity == TeamPhaseValidity.PLAN_EXPIRED
                && issued >= 0 && lease > 0 && now >= issued && now - issued == lease;
    }

    public boolean accepts(long issued, UUID commander, Set<UUID> linked, TeamPhasePlan.Phase phase,
                           TeamPhasePlan.Duty duty, boolean pinned) {
        return expired > oldPlan && issued > expired && issued - expired == 1 && !pinned
                && captain != null && captain.equals(commander) && roster.equals(linked)
                && phase == TeamPhasePlan.Phase.HOLD_FIRE && duty == TeamPhasePlan.Duty.OVERWATCH;
    }

    /** The new table can justify waiting, never movement. Count only other linked guns on our focus. */
    public boolean acceptsPlan(TeamPhasePlan plan, UUID commander, Set<UUID> linked, UUID mover,
                               UUID focus, boolean pinned) {
        if (plan == null || mover == null || focus == null || !roster.contains(mover)
                || plan.assignments().size() != roster.size()) return false;
        var own = plan.assignments().get(mover.toString());
        if (own == null || !accepts(plan.issuedAt(), commander, linked, plan.phase(), own.duty(), pinned))
            return false;
        int support = 0;
        for (UUID id : roster) {
            var a = plan.assignments().get(id.toString());
            if (a == null || a.duty() == RELOAD) return false;
            if (!id.equals(mover) && a.activeFire() && (a.duty() == AIMED_FIRE || a.duty() == SUPPRESS)
                    && a.sector().equals(focus.toString())) support++;
        }
        return support >= plan.minimumFire();
    }

    /** A shot on the eighth stationary tick can be observed in the next update, never later. */
    public boolean acceptsReceipt(boolean resumed, long issued, long shot, long now) {
        return issued > expired && issued - expired == 1 && shot >= issued && shot <= now
                && (resumed || shot - expired <= WAIT_TICKS && now - expired <= WAIT_TICKS + 1);
    }

    /** NO_COVER precedes route/budget checks in evaluate(). Waiting is NOT a movement decision. */
    public boolean mayWait(boolean resumed, long started, long now, double travelled, Gate gate, Route route) {
        return !resumed && now > expired && now - expired <= WAIT_TICKS && started >= 0 && started < expired
                && now - started < MAX_TICKS && Double.isFinite(travelled) && travelled >= 0 && travelled < MAX_TRAVEL
                && evaluate(started, now, travelled, gate, route) == Decision.NO_COVER
                && gate.safePath() && route != null && route.valid() && route.remaining() > ARRIVED
                && !route.inOwnRange() && travelled + route.remaining() <= MAX_TRAVEL;
    }
}
