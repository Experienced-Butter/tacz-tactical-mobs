package com.example.tacztactical.core;

/**
 * Arena fire focus is sticky long enough for a cover bound to finish. Secondary sightings
 * still feed cover/flank awareness; only the team's resolved target changes.
 */
public final class FocusPolicy {
    public static final int ARENA_SWITCH_HOLD_TICKS = 60;
    /** Never walk past a plainly visible enemy at knife/room distance just to keep an old focus. */
    public static final double IMMEDIATE_THREAT_RANGE_BLOCKS = 12.0;

    private FocusPolicy() {}

    /** A dead/removed primary is replaced by roster refresh before this check. */
    public static boolean maySwitchArenaTarget(long now, long lastSeenAt) {
        if (lastSeenAt < 0 || lastSeenAt > now) return true;
        return now - lastSeenAt >= ARENA_SWITCH_HOLD_TICKS;
    }

    public static boolean immediateThreat(double distanceBlocks) {
        return Double.isFinite(distanceBlocks) && distanceBlocks >= 0
                && distanceBlocks <= IMMEDIATE_THREAT_RANGE_BLOCKS;
    }
}
