package com.example.tacztactical.core.team;

/** Scheduling and evidence for a new side sortie, never permission to move or shoot. */
public final class ExposureOfferPolicy {
    private ExposureOfferPolicy() {}

    public static final int SHOT_TTL = 8, REQUIRED_TICKS = 30;

    /** A new command has no receipts. Also check the final legal tick when it falls between
     * reviews: a shot fired after review at age 16 can still support a 48-tick HOLD at age 18. */
    public static boolean due(TeamPhasePlan plan, long now) {
        if (plan == null || plan.phase() != TeamPhasePlan.Phase.HOLD_FIRE || now <= plan.issuedAt()) return false;
        long age = now - plan.issuedAt();
        int last = plan.leaseTicks() - REQUIRED_TICKS;
        return age <= last && (age % 4 == 0 || age == last);
    }

    /** Each counted shooter must independently pass the existing live floor AND have fired
     * under this command on a completed tick. Don't launch on the last tick of a receipt.
     * The next tick still needs a new live check, not a grace period. */
    public static boolean supports(boolean liveFloor, long issuedAt, Long receipt, long now) {
        return liveFloor && issuedAt >= 0 && receipt != null && receipt >= issuedAt && receipt < now
                && now - receipt < SHOT_TTL;
    }
}
