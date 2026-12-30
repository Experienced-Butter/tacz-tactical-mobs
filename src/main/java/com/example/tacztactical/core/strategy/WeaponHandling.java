package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.Role;

/** Tactical hints from a weapon snapshot, not a replacement for the gun's ADS or movement logic. */
public record WeaponHandling(double weightKg, double aimSeconds, double drawSeconds, double sprintSeconds) {
    public enum Band { LIGHT, STANDARD, HEAVY }

    public WeaponHandling {
        requireNonNegative(weightKg, "weightKg");
        requireNonNegative(aimSeconds, "aimSeconds");
        requireNonNegative(drawSeconds, "drawSeconds");
        requireNonNegative(sprintSeconds, "sprintSeconds");
    }

    private static void requireNonNegative(double value, String field) {
        if (!Double.isFinite(value) || value < 0) {
            throw new IllegalArgumentException(field + " must be finite and non-negative");
        }
    }

    public static WeaponHandling of(double weightKg, double aimSeconds) {
        return new WeaponHandling(weightKg, aimSeconds, 0, 0);
    }

    public Band band() {
        if (weightKg <= 3) return Band.LIGHT;
        return weightKg <= 5 ? Band.STANDARD : Band.HEAVY;
    }

    /** Extra pre-fire delay only. Clamp the rounded long before narrowing even for extreme inputs. */
    public int settleBonusTicks() {
        return Math.clamp(Math.round(weightKg * .55 + aimSeconds * 8 - 3), 0, 5);
    }

    public boolean deliberateSupport(Role role) {
        return role == Role.MACHINE_GUNNER && weightKg >= 6;
    }
}
