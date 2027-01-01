package com.example.tacztactical.runtime;

import java.util.function.BooleanSupplier;

/** Per member, never refilled by a reload, a new target, a posture change or an interrupted burst. */
final class WoundedReserve {
    private int spent;
    private long next;
    private boolean uncertain;

    boolean permits(long now, boolean visible, boolean freshTeamEye, long hurtUntil, double distance, double range,
                    int loaded, int capacity, BooleanSupplier clear, BooleanSupplier backed) {
        boolean threatened = now < hurtUntil || visible && distance <= Math.min(range, 32);
        return (visible || freshTeamEye) && distance > .2 && distance <= Math.min(range + 18, 70)
                && available(now, threatened, loaded, capacity) && clear.getAsBoolean() && !backed.getAsBoolean();
    }

    boolean available(long now, boolean threatened, int loaded, int capacity) {
        return !uncertain && now >= next && spent < 6 && threatened
                && capacity > 0 && loaded <= (long) capacity + 1 && loaded > Math.max(3, capacity / 5);
    }

    void receipt(long now, boolean success, boolean confirmed) {
        if (!success) return;
        // A missing physical receipt grants no shot credit and must not cause an unbounded retry.
        if (!confirmed) { uncertain = true; return; }
        next = now + (++spent % 2 == 0 ? 80 : 8);
    }
}
