package com.example.tacztactical.core;

/**
 * Horizontal-pace calibration against a vanilla player on ordinary ground.
 *
 * <p>A player supplies input (about 0.98 forward) to acceleration driven by the base
 * MOVEMENT_SPEED attribute 0.1; sprinting adds 30% to that attribute. A MoveControl mob
 * supplies its navigation speed both as the movement scalar and as forward input, so a
 * raw attribute 0.35 scales roughly quadratically. These constants match the resulting
 * ground acceleration instead of copying the player's attribute number into the mob.</p>
 */
public final class PlayerPace {
    public static final double PLAYER_BASE_SPEED = 0.1;
    public static final double SPRINT_ATTRIBUTE_FACTOR = 1.3;
    public static final double FORWARD_INPUT = 0.98;
    /**
     * Tactical AI deliberately aims slightly below the human benchmark: it reacts without
     * mouse latency, so full sprint acceleration plus instant turns felt unfair in playtests.
     * Physical acceleration and terminal speed are therefore 90% of the matching player gait.
     */
    public static final double TACTICAL_PACE_FACTOR = 0.9;
    /** Vanilla's default ground friction cubed; only ratios at the same friction are compared. */
    private static final double FRICTION_NORMALIZER = 0.216;
    /** Attribute base for managed pillagers; MoveControl's squared dependence gives player-level acceleration. */
    public static final double MOB_BASE_SPEED = Math.sqrt(PLAYER_BASE_SPEED * TACTICAL_PACE_FACTOR);
    /** The mob already carries a sprint flag, so input speed is 1.0 for walking. */
    public static final double WALK_MULTIPLIER = 1.0;
    /** Replaces the speed effect of the removed vanilla sprint attribute modifier. */
    public static final double RUN_MULTIPLIER = Math.sqrt(SPRINT_ATTRIBUTE_FACTOR);

    private PlayerPace() {}

    /** Ground acceleration scale used by LivingEntity.moveRelative for a MoveControl mob. */
    public static double mobAcceleration(double baseAttribute, double modeMultiplier, double friction) {
        double scalar = baseAttribute * modeMultiplier;
        return FORWARD_INPUT * scalar * scalar * (FRICTION_NORMALIZER / (friction * friction * friction));
    }

    /** Ground acceleration scale of a vanilla player with the given effective speed attribute. */
    public static double playerAcceleration(double speedAttribute, double friction) {
        return FORWARD_INPUT * speedAttribute * (FRICTION_NORMALIZER / (friction * friction * friction));
    }

    /** Steady horizontal blocks/tick under constant input, before collision or slopes. */
    public static double terminalBlocksPerTick(double acceleration, double friction) {
        double retention = friction * 0.91;
        return acceleration * retention / (1 - retention);
    }
}
