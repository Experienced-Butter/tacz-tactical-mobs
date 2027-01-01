package com.example.tacztactical.runtime;

import com.example.tacztactical.core.strategy.EnvironmentKind;

/** Does not grant permission to aim, fire, or leave a cover assignment. */
final class OpenPronePolicy {
    static final float HEIGHT = .60f, EYES = .45f;
    static final int SETTLE_TICKS = 3;
    enum Intent { AIM, STANDBY, OTHER }

    private OpenPronePolicy() {}

    static boolean candidate(EnvironmentKind kind, Intent intent, boolean cover, boolean grounded,
                             boolean running, boolean pathDone, double speedSquared) {
        // BROKEN describes the wider battlefield sample, not the gunner's footing. A naturally
        // open arena can sample as BROKEN due to a distant ledge. The per-tick geometric check
        // in OpenProne.clear is authoritative; only CLOSE is excluded here.
        return kind != EnvironmentKind.CLOSE && (intent == Intent.AIM || intent == Intent.STANDBY)
                && !cover && grounded && !running && pathDone && speedSquared >= 0 && speedSquared < .0009;
    }

    static boolean safe(boolean outdoors, boolean levelFloor, boolean clearance, boolean lowSight) {
        return outdoors && levelFloor && clearance && lowSight;
    }

    /** A gap, including an unloaded chunk, must not count as time at rest. */
    static int settled(int previous, long elapsed, boolean candidate) {
        if (!candidate) return 0;
        if (elapsed == 0) return previous;
        return elapsed == 1 ? Math.min(SETTLE_TICKS, previous + 1) : 1;
    }
}
