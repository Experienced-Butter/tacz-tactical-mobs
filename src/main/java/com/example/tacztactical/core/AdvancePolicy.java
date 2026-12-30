package com.example.tacztactical.core;

/**
 * A bounded advance permit, not a general mobility grant. Only a small rotating element
 * moves to a nearer forward cover while the rest of the squad keeps firing.
 */
public final class AdvancePolicy {
    /** No new forward bound from a stationary line until both sides have been silent this long. */
    public static final long MUTUAL_QUIET_TICKS = 160;
    /** One mover per four living members: 7 -> 1, 8 -> 2, 12 -> 3, 16 -> 4. */
    public static int moverQuota(int alive) {
        if (alive <= 1) return alive;
        return Math.max(1, alive / 4);
    }

    /** Real weapon envelope, not a doctrine-aggression shortcut. Invalid observations fail closed. */
    public static boolean mayBoundForward(double enemyDistance, double ownWeaponRange, long mutualQuietTicks) {
        if (!Double.isFinite(enemyDistance) || !Double.isFinite(ownWeaponRange)
                || enemyDistance < 0 || ownWeaponRange <= 0 || mutualQuietTicks < 0) return false;
        return enemyDistance > ownWeaponRange || mutualQuietTicks >= MUTUAL_QUIET_TICKS;
    }
}
