package com.example.tacztactical.core;

import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** AI-only angular error. The adapter applies the returned offsets once; no extra hit roll. */
public final class AccuracyModel {
    // This is the AI's aim disk, not TaCZ's native projectile spread (which still applies).
    public static final double MAX_ERROR_DEGREES = 2.25;
    public static final double WARNING_OFFSET_DEGREES = 8;
    public static final double FULL_MOTION_BLOCKS_PER_TICK = 0.3;
    public static final int FULL_AIM_TICKS = 30;
    public static final int RECOIL_CAP_SHOTS = 8;
    public static final Map<Role, Double> BASE_DEGREES = Map.of(
            Role.SNIPER, .08, Role.BOUNTY_HUNTER, .08, Role.CAPTAIN, .15, Role.RIFLEMAN, .18,
            Role.ASSAULTER, .28, Role.SHOTGUNNER, .38, Role.MACHINE_GUNNER, .32);
    private static final Map<Role, Double> LEGACY_BASE_DEGREES = Map.of(
            Role.SNIPER, 0.18, Role.BOUNTY_HUNTER, 0.18, Role.CAPTAIN, 0.55, Role.RIFLEMAN, 0.6,
            Role.ASSAULTER, 0.9, Role.SHOTGUNNER, 1.2, Role.MACHINE_GUNNER, 1.7);
    public static final Map<WeaponCategory, Double> RANGE_BLOCKS = Map.of(
            WeaponCategory.CLOSE, 16.0, WeaponCategory.MID, 40.0, WeaponCategory.UNKNOWN, 40.0,
            WeaponCategory.SNIPER, 80.0, WeaponCategory.MACHINE_GUN, 32.0);
    public static final double RANGE_PENALTY = .22, MOTION_PENALTY = .42, AIM_PENALTY = .30,
            VISIBILITY_PENALTY = .52, SUPPRESSION_PENALTY = .43, INJURY_PENALTY = .28,
            WALK_PENALTY = .38, RECOIL_PENALTY = .56;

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

    /** spreadDegrees is the disk radius for precision, horizontal half-width for area fire. */
    public record Aim(double yawDegrees, double pitchDegrees, boolean forcedMiss, double spreadDegrees) {
        /** A fixed offset (including a warning) has no random spread. */
        public Aim(double yawDegrees, double pitchDegrees, boolean forcedMiss) {
            this(yawDegrees, pitchDegrees, forcedMiss, 0);
        }
        public double magnitudeDegrees() { return Math.hypot(yawDegrees, pitchDegrees); }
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

    /**
     * Historical scatter scale retained only for stationary positioning bands. Those bands
     * describe a broad suppression footprint; tightening the aimed cone must not silently
     * move every existing station band to the weapon's fire ceiling.
     */
    public static double legacyErrorDegrees(Input in) {
        double error = LEGACY_BASE_DEGREES.get(in.role())
                + 1.6 * fraction(in.distanceBlocks() / RANGE_BLOCKS.get(in.weapon()))
                + 1.8 * fraction(Math.abs(in.targetBlocksPerTick()) / FULL_MOTION_BLOCKS_PER_TICK)
                + 2.0 * (1 - fraction((double) in.aimTicks() / FULL_AIM_TICKS))
                + 2.0 * fraction(1 - in.visibility())
                + 1.4 * fraction(in.suppression())
                + 1.2 * fraction(in.injury())
                + (in.walking() ? 1.0 : 0)
                + 2.0 * fraction((double) in.previousShots() / RECOIL_CAP_SHOTS);
        return Math.min(error, 10.0);
    }

    /** Sample a uniform disk in yaw/pitch space, in degrees. Inject e.g. new Random(seed). */
    public static Aim sample(Input in, RandomGenerator random) {
        return sample(in, random, false);
    }

    public static Aim sample(Input in, RandomGenerator random, boolean suppress) {
        if (in.firstShot() && in.role().needsWarningShot()) {
            return new Aim(random.nextBoolean() ? WARNING_OFFSET_DEGREES : -WARNING_OFFSET_DEGREES, 0, true);
        }
        if (suppress) return sampleArea(in.previousShots(), random);
        double spread = errorDegrees(in);
        double radius = spread * Math.sqrt(random.nextDouble());
        double angle = 2 * Math.PI * random.nextDouble();
        return new Aim(radius * Math.cos(angle), radius * Math.sin(angle), false, spread);
    }

    /** Deliberate horizontal area coverage; even a long MG burst must not grow without bound. */
    public static Aim sampleArea(int previousShots, RandomGenerator random) {
        double spread = 2.6 + 1.4 * fraction((double) previousShots / RECOIL_CAP_SHOTS);
        return new Aim((random.nextDouble() * 2 - 1) * spread,
                (random.nextDouble() * 2 - 1) * spread * .45, false, spread);
    }
}
