package com.example.tacztactical.core.team;

import com.example.tacztactical.core.AccuracyModel;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.strategy.WeaponHandling;

import java.util.Objects;

/** Stationary AI positioning distances in blocks, not gun ballistics or a fire permit. */
public record EngagementBand(double ideal, double outer) {
    public EngagementBand {
        if (!(ideal > 0 && ideal <= outer && Double.isFinite(outer)))
            throw new IllegalArgumentException("Invalid engagement band");
    }

    /** Compare guns in the same clear, stationary, rested firing window. Never let injury drive a push. */
    public static EngagementBand estimate(Role role, WeaponCategory category, WeaponHandling handling,
                                          int capacity, double fireCeiling) {
        Objects.requireNonNull(role);
        Objects.requireNonNull(category);
        if (capacity <= 0 || !Double.isFinite(fireCeiling) || fireCeiling <= 0)
            throw new IllegalArgumentException("Missing gun capacity or fire ceiling");
        if (category == WeaponCategory.UNKNOWN) category = role.defaultWeapon();
        double reference = AccuracyModel.RANGE_BLOCKS.get(category);
        int aim = AccuracyModel.FULL_AIM_TICKS - handling.settleBonusTicks();
        // AI scatter tolerances scale with the category's reference lane. A sustained magazine
        // permits a wider suppression area, never a more accurate aimed shot.
        double scale = reference / AccuracyModel.RANGE_BLOCKS.get(WeaponCategory.MID);
        double ideal = reach(role, category, aim, reference, .62 * scale);
        double area = 1.05 + Math.clamp((capacity - 20) / 200.0, 0, .30);
        double outer = Math.min(fireCeiling, reach(role, category, aim, reference, area * scale));
        return new EngagementBand(Math.min(ideal, outer * .85), outer);
    }

    private static double reach(Role role, WeaponCategory category, int aim, double high, double radius) {
        double low = 0;
        for (int i = 0; i < 16; i++) {
            double d = (low + high) * .5;
            double degrees = AccuracyModel.legacyErrorDegrees(new AccuracyModel.Input(role, category, d,
                    0, aim, 1, 0, 0, false, 0, false));
            if (d * Math.tan(Math.toRadians(degrees)) <= radius) low = d;
            else high = d;
        }
        return low;
    }
}
