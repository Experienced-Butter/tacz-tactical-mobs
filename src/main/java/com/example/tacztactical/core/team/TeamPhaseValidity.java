package com.example.tacztactical.core.team;

import java.util.Set;
import java.util.UUID;

/** First failed check of an existing plan, not an authorization to move or fire. */
public enum TeamPhaseValidity {
    CURRENT, PLAN_MISSING, PLAN_NOT_STARTED, PLAN_EXPIRED, ISSUER_MISSING,
    CAPTAIN_LOST, CAPTAIN_CHANGED, FOCUS_LOST, FOCUS_CHANGED, ISSUER_UNLINKED, ROSTER_CHANGED;

    public static TeamPhaseValidity check(TeamPhasePlan plan, long now, UUID issuer, UUID captain,
                                          UUID focus, UUID target, Set<UUID> linked) {
        // Preserve the director's short-circuit order: expiry wins even on a simultaneous target change.
        if (plan == null) return PLAN_MISSING;
        if (now < plan.issuedAt()) return PLAN_NOT_STARTED;
        if (now - plan.issuedAt() >= plan.leaseTicks()) return PLAN_EXPIRED;
        if (issuer == null) return ISSUER_MISSING;
        if (captain == null) return CAPTAIN_LOST;
        if (!issuer.equals(captain)) return CAPTAIN_CHANGED;
        if (focus == null || target == null) return FOCUS_LOST;
        if (!focus.equals(target)) return FOCUS_CHANGED;
        if (!linked.contains(issuer)) return ISSUER_UNLINKED;
        if (linked.size() != plan.assignments().size()) return ROSTER_CHANGED;
        for (UUID id : linked) {
            if (!plan.assignments().containsKey(id.toString())) return ROSTER_CHANGED;
        }
        return CURRENT;
    }
}
