package com.example.tacztactical.core;

import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** AI-only angular error. The adapter applies the returned offsets once; no extra hit roll. */
public final class AccuracyModel {
    public static final double MAX_ERROR_DEGREES = 10;
    public static final double WARNING_OFFSET_DEGREES = 8;
    public static final double FULL_MOTION_BLOCKS_PER_TICK = 0.3;
    public static final int FULL_AIM_TICKS = 30;
    public static final int RECOIL_CAP_SHOTS = 8;
    public static final Map<Role, Double> BASE_DEGREES = Map.of(
            Role.SNIPER, 0.18, Role.BOUNTY_HUNTER, 0.18, Role.CAPTAIN, 0.55, Role.RIFLEMAN, 0.6,
            Role.ASSAULTER, 0.9, Role.SHOTGUNNER, 1.2, Role.MACHINE_GUNNER, 1.7);
    public static final Map<WeaponCategory, Double> RANGE_BLOCKS = Map.of(
            WeaponCategory.CLOSE, 16.0, WeaponCategory.MID, 40.0, WeaponCategory.UNKNOWN, 40.0,
            WeaponCategory.SNIPER, 80.0, WeaponCategory.MACHINE_GUN, 32.0);
    public static final double RANGE_PENALTY = 1.6, MOTION_PENALTY = 1.8, AIM_PENALTY = 2.0,
            VISIBILITY_PENALTY = 2.0, SUPPRESSION_PENALTY = 1.4, INJURY_PENALTY = 1.2,
            WALK_PENALTY = 1.0, RECOIL_PENALTY = 2.0;

    /** Visibility 1 = clear, suppression/injury 1 = worst. Reset previousShots after recoil recovery.
     * Walking means actually moving. Reject RUN before calling. firstShot is owned by the encounter. */
    public record Input(Role role, WeaponCategory weapon, double distanceBlocks, double targetBlocksPerTick,
                        int aimTicks, double visibility, double suppression, double injury,
                        boolean walking, int previousShots, boolean firstShot) {
        public Input {
            Objects.requireNonNull(role);
            weapon = Objects.requireNonNullElse(weapon, WeaponCategory.UNKNOWN);
        }
    }

    public record Aim(double yawDegrees, double pitchDegrees, boolean forcedMiss) {
        /** For a forced miss play only a harmless warning effect, never a live projectile. */
        public boolean allowLiveRound() { return !forcedMiss; }
    }

    private AccuracyModel() {}

    private static double fraction(double value) {
        return Double.isNaN(value) ? 1 : Math.clamp(value, 0.0, 1.0);
    }

    public static double errorDegrees(Input in) {
        double error = BASE_DEGREES.get(in.role())
                + RANGE_PENALTY * fraction(in.distanceBlocks() / RANGE_BLOCKS.get(in.weapon()))
                + MOTION_PENALTY * fraction(Math.abs(in.targetBlocksPerTick()) / FULL_MOTION_BLOCKS_PER_TICK)
                + AIM_PENALTY * (1 - fraction((double) in.aimTicks() / FULL_AIM_TICKS))
                + VISIBILITY_PENALTY * fraction(1 - in.visibility())
                + SUPPRESSION_PENALTY * fraction(in.suppression())
                + INJURY_PENALTY * fraction(in.injury())
                + (in.walking() ? WALK_PENALTY : 0)
                + RECOIL_PENALTY * fraction((double) in.previousShots() / RECOIL_CAP_SHOTS);
        return Math.min(error, MAX_ERROR_DEGREES);
    }

    /** Sample a uniform disk in yaw/pitch space, in degrees. Inject e.g. new Random(seed). */
    public static Aim sample(Input in, RandomGenerator random) {
        if (in.firstShot() && in.role().needsWarningShot()) {
            return new Aim(random.nextBoolean() ? WARNING_OFFSET_DEGREES : -WARNING_OFFSET_DEGREES, 0, true);
        }
        double radius = errorDegrees(in) * Math.sqrt(random.nextDouble());
        double angle = 2 * Math.PI * random.nextDouble();
        return new Aim(radius * Math.cos(angle), radius * Math.sin(angle), false);
    }
}
