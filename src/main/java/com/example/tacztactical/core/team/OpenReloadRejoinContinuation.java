package com.example.tacztactical.core.team;

import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadRejoinPolicy.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;

/** One first HOLD only. Each intervening tick must actually have been observed without a plan. */
public record OpenReloadRejoinContinuation(long oldPlan, long expired, UUID captain, Set<UUID> roster,
                                            long emptyThrough, TeamPhasePlan bound) {
    private static final int WAIT_TICKS = 8;

    public OpenReloadRejoinContinuation(long oldPlan, long expired, UUID captain, Set<UUID> roster) {
        this(oldPlan, expired, captain, roster, expired, null);
    }

    public OpenReloadRejoinContinuation {
        roster = Set.copyOf(roster);
        if (emptyThrough < expired || emptyThrough - expired > WAIT_TICKS)
            throw new IllegalArgumentException("Invalid no-plan interval");
    }

    public static boolean canPause(boolean enabled, TeamPhaseValidity validity, long issued, int lease,
                                   long now, boolean wasMoving, boolean pinned) {
        return enabled && wasMoving && !pinned && validity == TeamPhaseValidity.PLAN_EXPIRED
                && issued >= 0 && lease > 0 && now >= issued && now - issued == lease;
    }

    public boolean waitExpired(long now) {
        return now > expired && now - expired > WAIT_TICKS;
    }

    private boolean firstPossible(long tick) {
        return oldPlan >= 0 && expired > oldPlan && tick > emptyThrough && tick - emptyThrough == 1
                && !waitExpired(tick);
    }

    public boolean canInspect(long now, UUID commander, Set<UUID> linked, boolean pinned) {
        return bound == null && firstPossible(now) && !pinned && captain != null && captain.equals(commander)
                && roster.equals(linked);
    }

    /** Only the stationary, validated no-plan branch advances this cursor. A HOLD freezes it forever. */
    public OpenReloadRejoinContinuation afterEmpty(long now) {
        if (bound != null || !firstPossible(now)) throw new IllegalArgumentException("Missing or late no-plan tick");
        return new OpenReloadRejoinContinuation(oldPlan, expired, captain, roster, now, null);
    }

    public boolean accepts(long issued, UUID commander, Set<UUID> linked, TeamPhasePlan.Phase phase,
                           TeamPhasePlan.Duty duty, boolean pinned) {
        return firstPossible(issued) && !pinned && captain != null && captain.equals(commander) && roster.equals(linked)
                && phase == TeamPhasePlan.Phase.HOLD_FIRE && duty == TeamPhasePlan.Duty.OVERWATCH;
    }

    /** The new table can justify waiting, never movement. Count only other linked guns on our focus. */
    public boolean acceptsPlan(TeamPhasePlan plan, UUID commander, Set<UUID> linked, UUID mover,
                               UUID focus, boolean pinned) {
        if (plan == null || bound != null && !bound.equals(plan) || mover == null || focus == null || !roster.contains(mover)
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

    /** Freeze the first eligible publication. The caller also checks live guns, command and plan validity. */
    public OpenReloadRejoinContinuation bind(TeamPhasePlan plan, long now, UUID commander, Set<UUID> linked,
                                             UUID mover, UUID focus, boolean pinned) {
        if (bound != null || plan == null || plan.issuedAt() != now
                || !acceptsPlan(plan, commander, linked, mover, focus, pinned))
            throw new IllegalArgumentException("Not a fresh first HOLD");
        return new OpenReloadRejoinContinuation(oldPlan, expired, captain, roster, emptyThrough, plan);
    }

    private boolean liveHold(long now) {
        return bound != null && now >= bound.issuedAt() && now - bound.issuedAt() < bound.leaseTicks();
    }

    /** Only a validated HOLD can extend the initial observation window; never extend a shot's age. */
    public boolean acceptsReceipt(boolean resumed, long issued, long shot, long now) {
        if (!firstPossible(issued) || shot < issued || shot > now || now - shot > 8) return false;
        if (bound != null) return issued == bound.issuedAt() && liveHold(now);
        return resumed || shot - expired <= WAIT_TICKS && now - expired <= WAIT_TICKS + 1;
    }

    /** Ordinary evaluate reports NO_COVER first. Do not let that mask the original return deadline. */
    public Decision decision(long started, long now, double travelled, Gate gate, Route route) {
        var result = evaluate(started, now, travelled, gate, route);
        if (result == Decision.NO_COVER && started >= 0 && now >= started && now - started >= MAX_TICKS)
            return Decision.TIMED_OUT;
        if (result == Decision.MOVING && bound != null && !liveHold(now)) return Decision.NO_COVER;
        return result;
    }

    /** NO_COVER precedes route/budget checks in evaluate(). Waiting is NOT a movement decision. */
    public boolean mayWait(boolean resumed, long started, long now, double travelled, Gate gate, Route route) {
        return !resumed && now > expired && (bound == null ? !waitExpired(now) : liveHold(now))
                && started >= 0 && started < expired
                && now - started < MAX_TICKS && Double.isFinite(travelled) && travelled >= 0 && travelled < MAX_TRAVEL
                && evaluate(started, now, travelled, gate, route) == Decision.NO_COVER
                && gate.safePath() && route != null && route.valid() && route.remaining() > ARRIVED
                && !route.inOwnRange() && travelled + route.remaining() <= MAX_TRAVEL;
    }
}
