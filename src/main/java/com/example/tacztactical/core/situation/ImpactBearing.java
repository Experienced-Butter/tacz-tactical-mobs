package com.example.tacztactical.core.situation;

/** Direction-only search hint. The live input is one of eight sectors, never a range or position. */
public final class ImpactBearing {
    private static final double STEP = Math.PI / 4;
    private static final double MAX_CORRECTION = Math.PI / 24;
    // Heuristic lateral travel in blocks/tick; not an assertion about actual enemy velocity.
    private static final double DRIFT = .32;

    private ImpactBearing() {}

    public static int sector(double angle) {
        return Math.floorMod(Math.round(angle / STEP), 8);
    }

    /** Return a heading in radians. Historical offsets are relative to the victim's current feet.
     * The first ten ticks keep the actual sight sample; beyond forty only the impact remains. */
    public static double heading(int sector, double oldX, double oldZ, long age) {
        int index = Math.floorMod(sector, 8);
        double center = index * STEP;
        if (age <= 10 || age >= 40 || !Double.isFinite(oldX) || !Double.isFinite(oldZ)
                || oldX * oldX + oldZ * oldZ < 64) return center;
        double prior = Math.atan2(oldZ, oldX);
        if (sector(prior) != index) return center;
        // Once the possible angular drift spans half a sector, the old bearing no longer
        // adds useful resolution. Short-range contacts lose that resolution first.
        double drift = Math.asin(Math.min(1, DRIFT * age / Math.hypot(oldX, oldZ)));
        double limit = Math.min(MAX_CORRECTION, STEP / 2 - drift);
        if (limit <= 0) return center;
        double offset = Math.IEEEremainder(prior - center, 2 * Math.PI);
        double weight = (40 - age) / 60.0;
        return center + Math.clamp(offset * weight, -limit, limit);
    }
}
