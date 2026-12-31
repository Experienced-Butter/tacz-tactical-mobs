package com.example.tacztactical.core.team;

import java.util.function.Function;

/** Server startup choice only. Neither an opt-in nor a walk request enables non-arena encounters. */
public enum OpenReloadMode {
    OFF, STATIC_CONTROL, WALK_INTENT;

    /** Safe to log by name: never retains either raw system property. */
    public enum Startup {
        DEFAULT_OFF(OFF), EXPLICIT_OFF(OFF), INVALID_ENABLED(OFF), INVALID_WALK(OFF),
        WALK_WITHOUT_OPT_IN(OFF), STATIC_OPT_IN(STATIC_CONTROL), WALK_OPT_IN(WALK_INTENT);

        private final OpenReloadMode mode;

        Startup(OpenReloadMode mode) { this.mode = mode; }

        public OpenReloadMode forEncounter(boolean arena) { return mode.forEncounter(arena); }
    }

    public static OpenReloadMode parse(String enabled, String walk) {
        return resolve(enabled, walk).mode;
    }

    /** Snapshot only the two experiment flags. Never propagate a property's value or exception text. */
    public static Startup readStartup(Function<String, String> property) {
        return resolve(readFlag(property, "tacztactical.openReload"),
                readFlag(property, "tacztactical.openReload.walk"));
    }

    private static String readFlag(Function<String, String> property, String key) {
        try {
            return property.apply(key);
        } catch (RuntimeException unreadable) {
            // Includes SecurityException. Absence (null) would incorrectly enable static control for a failed walk read.
            return "";
        }
    }

    /** Null denotes absence. Reject malformed flags before evaluating dependencies. */
    public static Startup resolve(String enabled, String walk) {
        boolean optedIn = matches(enabled, "true");
        if (enabled != null && !optedIn && !matches(enabled, "false")) return Startup.INVALID_ENABLED;
        boolean wantsWalk = matches(walk, "true");
        if (walk != null && !wantsWalk && !matches(walk, "false")) return Startup.INVALID_WALK;
        if (optedIn) return wantsWalk ? Startup.WALK_OPT_IN : Startup.STATIC_OPT_IN;
        if (wantsWalk) return Startup.WALK_WITHOUT_OPT_IN;
        return enabled == null ? Startup.DEFAULT_OFF : Startup.EXPLICIT_OFF;
    }

    private static boolean matches(String value, String token) {
        // Unicode case folding alone would accept e.g. a long s (U+017F) in "false".
        return token.equalsIgnoreCase(value) && value.chars().allMatch(c -> c < 128);
    }

    public OpenReloadMode forEncounter(boolean arena) { return arena ? this : OFF; }
}
