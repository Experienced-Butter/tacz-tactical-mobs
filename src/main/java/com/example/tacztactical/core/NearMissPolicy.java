package com.example.tacztactical.core;

/** Accumulated incoming near-miss pressure reduces willingness to expose again. */
public final class NearMissPolicy {
    public static final double PRESSURE_RADIUS_BLOCKS = 2.5;
    public static final double DECAY_PER_TICK = .94;
    public static final double MAX_STRESS = 8.0;

    private NearMissPolicy() {}

    public static double record(double stress, double weight, long now, long priorHoldUntil, double penaltyTicksPerStress) {
        double next = Math.min(MAX_STRESS, Math.max(0, stress) + Math.max(0, weight));
        if (penaltyTicksPerStress <= 0) return next;
        long delay = Math.round(next * penaltyTicksPerStress);
        return next;
    }

    public static long holdUntil(double stress, double weight, long now, long priorHoldUntil, double penaltyTicksPerStress) {
        double next = Math.min(MAX_STRESS, Math.max(0, stress) + Math.max(0, weight));
        if (penaltyTicksPerStress <= 0 || next <= 0) return priorHoldUntil;
        return Math.max(priorHoldUntil, now + Math.round(next * penaltyTicksPerStress));
    }

    public static double decay(double stress) {
        double next = Math.max(0, stress) * DECAY_PER_TICK;
        return next < .01 ? 0 : next;
    }
}
