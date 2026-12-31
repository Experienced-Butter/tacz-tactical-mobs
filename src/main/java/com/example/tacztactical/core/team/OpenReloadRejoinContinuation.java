package com.example.tacztactical.core.team;

import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadRejoinPolicy.*;

/** One adjacent HOLD only. Carries identity, never movement, receipts, fire rights or a new budget. */
public record OpenReloadRejoinContinuation(long oldPlan, long expired, UUID captain, Set<UUID> roster) {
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

    /** NO_COVER precedes route/budget checks in evaluate(). Waiting is NOT a movement decision. */
    public boolean mayWait(boolean resumed, long started, long now, double travelled, Gate gate, Route route) {
        return !resumed && now > expired && now - expired <= 8 && started >= 0 && started < expired
                && now - started < MAX_TICKS && Double.isFinite(travelled) && travelled >= 0 && travelled < MAX_TRAVEL
                && evaluate(started, now, travelled, gate, route) == Decision.NO_COVER
                && gate.safePath() && route != null && route.valid() && route.remaining() > ARRIVED
                && !route.inOwnRange() && travelled + route.remaining() <= MAX_TRAVEL;
    }
}
