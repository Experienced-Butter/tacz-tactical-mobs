package com.example.tacztactical.core.team;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;

/** Local decisions only. An available gun is not a shot, nor authority to support a teammate. */
public final class ShortRangePolicy {
    private ShortRangePolicy() {}

    public enum Mode { TEAM, ADVANCE, ENGAGE }

    /** Today's owner is independent of ammunition and yesterday's navigation mode. */
    public enum Authority { DEFER, SUPPORTED, LOCAL }

    public static Authority authority(Role role, boolean fit, boolean captainPresent, boolean formalPlan,
                                      boolean supported) {
        if (!shortGun(role) || !fit || captainPresent && formalPlan) return Authority.DEFER;
        return captainPresent && supported ? Authority.SUPPORTED : Authority.LOCAL;
    }

    public static boolean shortGun(Role role) {
        return role != null && role.defaultWeapon() == WeaponCategory.CLOSE;
    }

    /** Deliberately independent of aim, warning, cycling, lane and shot cooldown this tick. */
    public static boolean supports(Role role, WeaponCategory actual, boolean fit, int capacity, int rounds) {
        if (!fit || role == null || shortGun(role) || role == Role.BOUNTY_HUNTER || actual == null
                || capacity < 1 || rounds <= 0 || rounds > (long) capacity + 1) return false;
        return actual != WeaponCategory.CLOSE;
    }

    /** Loaded long guns are support only while the current reported contact is inside their real role range. */
    public static boolean effectiveSupport(Role role, WeaponCategory actual, boolean fit, int capacity, int rounds,
                                           double distance, double range) {
        return supports(role, actual, fit, capacity, rounds) && Double.isFinite(distance) && Double.isFinite(range)
                && distance >= 0 && range > 0 && distance <= range;
    }

    public static boolean fresh(long now, long at, long lifetime) {
        return at >= 0 && at <= now && now - at <= lifetime;
    }

    public enum Approach { RUN, BRAKE, STALE }
    public static final int APPROACH_TICKS = 10;
    private static final double RUN_PER_TICK = .42; // observed sprint: 4.14 blocks / 10 ticks

    /** Steering is horizontal. This is not a firing solution or an extension to weapon range. */
    public static Approach approach(long now, long seenAt, boolean visual, double separation,
                                    EngagementBand band, double speed) {
        if (!visual || !fresh(now, seenAt, APPROACH_TICKS) || !Double.isFinite(separation)
                || separation < 0 || !Double.isFinite(speed) || speed < 0 || band == null) return Approach.STALE;
        // Travel since the report, plus two ticks of our own momentum. At rest a live fix has no dead zone.
        double margin = (now - seenAt) * RUN_PER_TICK + 2 * speed;
        return separation <= band.outer() + margin ? Approach.BRAKE : Approach.RUN;
    }

    /** Both vectors are relative to the gunner now, not to the origin of the old order. */
    public static boolean safeLeg(double enemyX, double enemyZ, double goalX, double goalZ, double speed) {
        return safeLeg(enemyX, enemyZ, goalX, goalZ, speed, 0);
    }

    public static boolean safeLeg(double enemyX, double enemyZ, double goalX, double goalZ, double speed, long age) {
        double remaining = Math.hypot(goalX, goalZ);
        if (!Double.isFinite(remaining) || remaining < .1) return false;
        double ahead = (enemyX * goalX + enemyZ * goalZ) / remaining;
        return Double.isFinite(ahead) && safeClearance(ahead - remaining, speed, age)
                && ahead >= .5 * Math.hypot(enemyX, enemyZ);
    }

    /** A detour may go sideways but may not cross the contact plane and return to a safe endpoint. */
    public static boolean safeClearance(double clearance, double speed, long age) {
        return age >= 0 && age <= APPROACH_TICKS && Double.isFinite(clearance) && Double.isFinite(speed)
                && speed >= 0 && clearance > age * RUN_PER_TICK + 2 * Math.max(RUN_PER_TICK, speed);
    }

    /** Brake on an actual firing opportunity, otherwise retain only collision/overrun clearance. */
    public static Approach approach(long now, long seenAt, boolean visual, double separation,
                                    EngagementBand band, double speed, boolean readyLane) {
        if (approach(now, seenAt, visual, separation, band, speed) == Approach.STALE) return Approach.STALE;
        return readyLane || !safeClearance(separation, speed, now - seenAt) ? Approach.BRAKE : Approach.RUN;
    }

    /** Callers with a real gun and a freshly traced primary lane. Authority and line are per actor. */
    public static Mode decide(Role role, boolean captainLost, boolean supported, boolean fresh,
                              boolean armed, double distance, int actualRange, boolean clear) {
        if (!shortGun(role) || !fresh || !armed || !Double.isFinite(distance) || distance <= 0 || actualRange <= 0)
            return Mode.TEAM;
        if (clear && distance <= actualRange) return Mode.ENGAGE;
        return !captainLost && supported ? Mode.TEAM : Mode.ADVANCE;
    }

    /** Estimate only when no actual gun envelope is available. */
    public static Mode decide(Role role, boolean captainLost, boolean supported, boolean fresh,
                              boolean armed, double distance, EngagementBand band, boolean clear) {
        if (!shortGun(role) || (!captainLost && supported) || !fresh || !armed || band == null
                || !Double.isFinite(distance) || distance <= .2) return Mode.TEAM;
        return distance <= band.outer() && clear ? Mode.ENGAGE : Mode.ADVANCE;
    }

    /** Conserve at least a third of the magazine for the approach's end, even with no reload grant. */
    public static boolean directional(boolean visualReport, boolean ready, int rounds, int capacity,
                                      double distance, double ceiling, boolean inBand) {
        if (!visualReport || !ready || capacity <= 0 || rounds <= 0 || rounds > (long) capacity + 1
                || !(distance > .2 && distance <= ceiling && Double.isFinite(distance))) return false;
        return inBand || rounds > (capacity + 2L) / 3;
    }

    /** Compatibility predicate for an already resolved mode, not a handoff or a reload grant. */
    public static boolean independentFieldReload(Mode mode, boolean validGun, boolean empty) {
        return mode != Mode.TEAM && validGun && empty;
    }

    /** Independent ADVANCE may use shoot-ready WALK only for an actual firing window; transit is RUN. */
    public static MovementState independentAdvanceGait(boolean readyToDeliverDirectionalFire) {
        return readyToDeliverDirectionalFire ? MovementState.WALK : MovementState.RUN;
    }
}
