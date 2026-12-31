package com.example.tacztactical.runtime;

/** Per-director diagnostic only. No resource observation implies a valid lane or a fire grant. */
final class CommandGapTrace {
    private static final long INTERVAL = 100;
    private long lastSample;
    private boolean gap;

    // Called only for emitted decision frames. A different frame starts a new sampling window.
    boolean sample(boolean arena, boolean gate, String reason, long now) {
        if (!arena || !gate || !"NO_COMMANDER".equals(reason)) {
            gap = false;
            return false;
        }
        if (gap && now >= lastSample && now - lastSample < INTERVAL) return false;
        gap = true;
        lastSample = now;
        return true;
    }

    enum Resource { UNAVAILABLE, UNFIT, GUN_UNKNOWN, RELOADING, EMPTY_MAGAZINE, LOADED_MAGAZINE }

    static Resource resource(Boolean fit, Integer rounds, boolean reloading) {
        if (fit == null) return Resource.UNAVAILABLE;
        if (!fit) return Resource.UNFIT;
        if (rounds == null || rounds < 0) return Resource.GUN_UNKNOWN;
        if (reloading) return Resource.RELOADING;
        return rounds == 0 ? Resource.EMPTY_MAGAZINE : Resource.LOADED_MAGAZINE;
    }
}
