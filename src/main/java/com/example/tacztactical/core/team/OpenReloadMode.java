package com.example.tacztactical.core.team;

/** Server startup choice only. Neither an opt-in nor a walk request enables non-arena encounters. */
public enum OpenReloadMode {
    OFF, STATIC_CONTROL, WALK_INTENT;

    public static OpenReloadMode parse(String enabled, String walk) {
        if (!"true".equalsIgnoreCase(enabled)) return OFF;
        if (walk == null || "false".equalsIgnoreCase(walk)) return STATIC_CONTROL;
        return "true".equalsIgnoreCase(walk) ? WALK_INTENT : OFF;
    }

    public OpenReloadMode forEncounter(boolean arena) { return arena ? this : OFF; }
}
