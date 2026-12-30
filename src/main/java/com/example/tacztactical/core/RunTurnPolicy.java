package com.example.tacztactical.core;

/** Sprint-entry and sharp reroute preparation: 4 ticks at nominal 20 TPS, about 0.2 seconds. */
public final class RunTurnPolicy {
    public static final int WINDUP_TICKS = 4;
    public static final float SHARP_TURN_DEGREES = 60f;
    public static final float HEADING_CHANGE_TOLERANCE = 12f;

    private RunTurnPolicy() {}

    /** Shortest signed angular change from one Minecraft yaw to another, in degrees [-180,180). */
    public static float delta(float from, float to) {
        float value = (to - from) % 360f;
        if (value >= 180f) value -= 360f;
        if (value < -180f) value += 360f;
        return value;
    }

    public static boolean sharp(float committed, float desired) {
        return Math.abs(delta(committed, desired)) >= SHARP_TURN_DEGREES;
    }

    /** Heading actually turns while walking: MoveControl rotates only 90 deg/tick, so wait visibly. */
    public static float turnToward(float current, float desired, float maxStepDegrees) {
        float difference = delta(current, desired);
        float step = Math.clamp(difference, -maxStepDegrees, maxStepDegrees);
        float result = (current + step) % 360f;
        return result < 0 ? result + 360f : result;
    }
}
