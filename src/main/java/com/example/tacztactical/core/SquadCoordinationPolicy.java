package com.example.tacztactical.core;

/**
 * A living captain commands the whole squad within its widest perception envelope.
 * Fire focus/cover/fire control remain per-member real observations and weapon envelopes.
 */
public final class SquadCoordinationPolicy {
    /** Matches the farthest squad observation envelope (sniper/overwatch: 80 blocks). */
    public static final double PERCEPTION_RANGE_BLOCKS = 80.0;

    private SquadCoordinationPolicy() {}

    public static boolean inCommandRange(boolean captainAlive, double distanceSquared) {
        return captainAlive && Double.isFinite(distanceSquared) && distanceSquared >= 0
                && distanceSquared <= PERCEPTION_RANGE_BLOCKS * PERCEPTION_RANGE_BLOCKS;
    }
}
