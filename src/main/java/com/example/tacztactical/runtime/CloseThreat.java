package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamPhasePlan.Duty;
import com.example.tacztactical.core.team.TeamPhasePlan.Profile;
import java.util.UUID;

/** A stationary, private sight. Neither a squad contact nor a receipt towards the fire floor. */
final class CloseThreat {
    private CloseThreat() {}

    enum Response { PRIVATE, NORMAL, BLOCKED }

    static Response response(boolean verified, long now, long threatUntil, boolean pinned) {
        if (verified) return Response.PRIVATE;
        return now < threatUntil || pinned ? Response.BLOCKED : Response.NORMAL;
    }

    static boolean idle(boolean planned, boolean current, Assignment order) {
        if (!planned) return order == null;
        return current && order != null && order.duty() == Duty.OVERWATCH
                && order.profile() == Profile.STATIONARY && order.destination().isEmpty();
    }

    /** Only a safe, current personal sight can win. A report may protect the existing focus,
     * never nominate an enemy. The margin is smaller at point blank, as in ThreatPriority. */
    static boolean outranks(long now, double range, ThreatPriority.Sample focus, ThreatPriority.Contact candidate) {
        if (candidate == null || !candidate.eligible(now, range) || candidate.sight().peripheral()) return false;
        double distance = candidate.sight().distance();
        return focus == null || !focus.fresh(now) || distance + (distance <= 3 ? 2 : 5) <= focus.distance();
    }

    /** Revalidate the same member every tick; never carry authority through a missed frame. */
    record Lock(UUID enemy, UUID focus, long tick) {
        boolean matches(UUID target, UUID primary, long now) {
            return tick >= 0 && tick == now && enemy.equals(target) && focus.equals(primary) && !enemy.equals(primary);
        }
    }
}
