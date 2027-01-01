package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.team.TeamPhasePlan;
import java.util.List;
import java.util.UUID;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;

/** A private, single-rifle opportunity. Never grants a team assignment or a support receipt. */
final class OverwatchOpportunity {
    private long until = -1;
    private UUID owner;
    private int rounds;

    boolean available(TeamPhasePlan plan, UUID member, Role role, long now) {
        if (role != Role.RIFLEMAN || plan == null || plan.phase() != TeamPhasePlan.Phase.HOLD_FIRE
                || now - plan.issuedAt() < 6 || now - plan.issuedAt() >= plan.leaseTicks()) return false;
        var assignment = plan.assignments().get(member.toString());
        if (assignment == null || assignment.duty() != OVERWATCH || assignment.minimumRounds() != 0) return false;
        for (var a : plan.assignments().values()) {
            if (a.duty() != AIMED_FIRE && a.duty() != SUPPRESS && a.duty() != OVERWATCH) return false;
        }
        // A hold reissue preserves its deadline: do not renew the owner or its burst budget.
        return until != plan.issuedAt() + plan.leaseTicks() || member.equals(owner) && rounds < 3;
    }

    boolean claim(TeamPhasePlan plan, UUID member) {
        long deadline = plan.issuedAt() + plan.leaseTicks();
        if (deadline == until) return false;
        until = deadline;
        owner = member;
        rounds = 0;
        return true;
    }

    void fired(boolean last) { rounds = last ? 3 : rounds + 1; }

    static boolean spare(int loaded, int capacity) {
        return capacity > 0 && loaded > 6 && 3L * (loaded - 1) >= capacity;
    }

    /** Unlike close self-defence, the primary is already outside the weapon envelope. Require two
     * personal sightings even at point blank, then keep that contact while the current lane is real. */
    static UUID choose(long now, double range, UUID held, List<ThreatPriority.Contact> contacts) {
        UUID best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (var c : contacts) {
            if (c.id() == null || !c.clear() || c.sight() == null || !c.sight().fresh(now)
                    || c.sight().tick() != now || !(c.sight().distance() <= range)) continue;
            if (c.id().equals(held)) return held;
            if (!c.confirmed(now) || c.earlier().distance() > range) continue;
            double d = c.sight().distance();
            if (d < nearest || d == nearest && c.id().compareTo(best) < 0) {
                best = c.id();
                nearest = d;
            }
        }
        return best;
    }
}
