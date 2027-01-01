package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;

/** Personal self-defence does not inherit a captain's sector or suppression order. */
final class IndependentSight {
    private IndependentSight() {}

    static boolean useBodyPoint(boolean arena, boolean player, boolean leaderless, boolean local,
                                boolean peeking, Role role, boolean warned) {
        // Sweep and warning shots have a different endpoint; do not reinterpret either as aimed fire.
        return arena && !player && leaderless && local && !peeking && role != Role.MACHINE_GUNNER
                && (!role.needsWarningShot() || warned);
    }

    static boolean canRetarget(boolean leaderless, boolean direct, boolean area) {
        // execute() calls shoot(false, false) without a plan. Its HOLD branch cannot consume
        // a report-only pressure lane, even if a captain could have assigned SUPPRESS here.
        return !direct && (leaderless || !area);
    }

    static boolean mayInspect(boolean visible, boolean leaderless, boolean recentTeamSight,
                              boolean immediate) {
        return !immediate && (visible || leaderless && recentTeamSight);
    }
}
