package com.example.tacztactical.core;

/** Chooses the two useful exposed-movement modes; plain silent walking is never selected. */
public final class MovementThreatPolicy {
    public enum Mode { RUN_TO_COVER, SUPPRESSIVE_WALK }
    public static final double NEAR_MISS_RUN_THRESHOLD = 1.5;
    public static final double LOW_HEALTH = .55;
    public static final double CLOSE_PRESSURE_BLOCKS = 12.0;

    private MovementThreatPolicy() {}

    /**
     * Own state, ability to keep real suppressive fire, incoming near misses, recent wounds
     * and enemy distance jointly decide. Unsafe movement runs; safe movement keeps firing.
     */
    public static Mode choose(boolean armedWhileWalking, boolean recentEnemyPoint, double health,
                              boolean recentlyHit, double nearMissStress, double enemyDistance) {
        boolean safe = armedWhileWalking && recentEnemyPoint
                && Double.isFinite(health) && health > LOW_HEALTH
                && !recentlyHit && nearMissStress < NEAR_MISS_RUN_THRESHOLD
                && Double.isFinite(enemyDistance) && enemyDistance > CLOSE_PRESSURE_BLOCKS;
        return safe ? Mode.SUPPRESSIVE_WALK : Mode.RUN_TO_COVER;
    }
}
