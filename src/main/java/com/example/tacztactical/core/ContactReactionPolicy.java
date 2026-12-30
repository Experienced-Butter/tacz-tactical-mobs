package com.example.tacztactical.core;

/**
 * First real contact triggers one short retrograde bound, away from the enemy, before probing.
 * It is deliberately a single opening action, not a panic loop on every target switch.
 */
public final class ContactReactionPolicy {
    /** Three seconds at nominal 20 TPS: enough to move roughly six blocks and regroup behind cover. */
    public static final int RETREAT_TICKS = 60;
    public static final double RETREAT_BLOCKS = 6.5;

    private ContactReactionPolicy() {}

    public static long retreatUntil(long now) { return now + RETREAT_TICKS; }
    public static boolean active(long now, long until) { return until >= 0 && now >= 0 && now < until; }
}
