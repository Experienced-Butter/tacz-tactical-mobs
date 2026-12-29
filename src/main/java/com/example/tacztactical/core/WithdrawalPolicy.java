package com.example.tacztactical.core;

/** Evaluated for a living member. A team order in progress may finish after losing command. */
public final class WithdrawalPolicy {
    public static final double CRITICAL_HEALTH = 0.30;
    public static final double LOSS_FRACTION = 0.50;
    public static final int MIN_LOSSES = 2;
    public static final int MIN_CRITICAL = 2;
    public static final int MIN_TEAM = 2;

    public enum Decision { HOLD, REGROUP_REAR, WITHDRAW, LAST_STAND }
    public enum EndReason { TACTICAL_DISENGAGEMENT, TIMEOUT, LOGOUT, UNLOAD, PATH_FAILED, ELIMINATED, DIMENSION_CHANGE }

    /** initialSize includes losses. Critical counts living members only. rearAvailable means a reachable
     * local fallback position, escapeRoute means a safe route out of the entire position. */
    public record Situation(double healthFraction, int initialSize, int losses, int critical,
                            boolean captainAlive, boolean breached, boolean rearAvailable,
                            boolean escapeRoute, boolean teamOrderActive) {
        public Situation {
            if (!(healthFraction >= 0 && healthFraction <= 1) || initialSize < 1 || losses < 0
                    || losses >= initialSize || critical < 0 || critical > initialSize - losses) {
                throw new IllegalArgumentException("Invalid living squad snapshot");
            }
        }
    }

    private WithdrawalPolicy() {}

    public static Decision decide(Situation s) {
        boolean severeLoss = s.losses() >= MIN_LOSSES && (double) s.losses() / s.initialSize() >= LOSS_FRACTION;
        boolean untenable = s.breached() || severeLoss || s.critical() >= MIN_CRITICAL;
        boolean newOrder = s.captainAlive() && s.initialSize() - s.losses() >= MIN_TEAM && untenable;
        if (s.teamOrderActive() || newOrder) {
            return s.escapeRoute() ? Decision.WITHDRAW : Decision.LAST_STAND;
        }
        if (s.healthFraction() <= CRITICAL_HEALTH) {
            return s.rearAvailable() ? Decision.REGROUP_REAR : Decision.LAST_STAND;
        }
        return untenable && !s.escapeRoute() ? Decision.LAST_STAND : Decision.HOLD;
    }

    /** Assign dense living member indices. Increment leg only after movers reach cover. */
    public static MovementState movementForLeg(int livingIndex, int leg) {
        if (livingIndex < 0 || leg < 0) throw new IllegalArgumentException("Negative index or leg");
        return ((livingIndex ^ leg) & 1) == 0 ? MovementState.RUN : MovementState.WALK;
    }

    /** Caller persists the one-time settlement flag with the squad, not individual members. */
    public static boolean canLeaveSupplies(EndReason reason, boolean activeTeamWithdrawal, boolean alreadySettled) {
        return reason == EndReason.TACTICAL_DISENGAGEMENT && activeTeamWithdrawal && !alreadySettled;
    }
}
