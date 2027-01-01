package com.example.tacztactical.core;

/** The casualty override is personal. None of these decisions authorizes a team duty. */
public final class WoundedPolicy {
    public enum Mode { NORMAL, RETREAT, REAR_SUPPRESS, STRANDED, LAST_STAND }
    public static final int REPORT_TICKS = 20;
    private WoundedPolicy() {}

    public static boolean critical(boolean alive, double health) {
        return alive && health > 0 && health <= WithdrawalPolicy.CRITICAL_HEALTH;
    }

    public static Mode decide(boolean alive, double health, boolean linked, boolean arrived, boolean route) {
        if (!critical(alive, health)) return Mode.NORMAL;
        if (!linked) return Mode.LAST_STAND; // supersedes even a previously accepted retreat
        if (arrived) return Mode.REAR_SUPPRESS;
        return route ? Mode.RETREAT : Mode.STRANDED;
    }

    public static boolean report(long now, long seen) {
        return seen >= 0 && now >= seen && now - seen <= REPORT_TICKS;
    }

    public static double envelope(WeaponCategory actual, double roleRange) {
        return actual == WeaponCategory.CLOSE ? Math.min(roleRange, 21) : roleRange;
    }

    public static boolean fire(Mode mode, boolean low, boolean visible, boolean freshReport,
                               double distance, double range, boolean stationary, boolean ready) {
        if (!stationary || !ready || !(distance > .2 && distance <= 96)) return false;
        return switch (mode) {
            case REAR_SUPPRESS, STRANDED -> low && (visible || freshReport);
            case LAST_STAND -> low ? visible || freshReport : visible && distance <= range;
            default -> false;
        };
    }
}
