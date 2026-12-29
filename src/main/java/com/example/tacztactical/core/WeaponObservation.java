package com.example.tacztactical.core;

import java.util.Objects;
import java.util.UUID;

/** A single visible/audible report. The timestamp is the observation, not the delivery time. */
public record WeaponObservation(UUID player, WeaponCategory weapon, long tick, double confidence) {
    public WeaponObservation {
        Objects.requireNonNull(player);
        weapon = Objects.requireNonNullElse(weapon, WeaponCategory.UNKNOWN);
        if (tick < 0 || !(confidence >= 0 && confidence <= 1)) throw new IllegalArgumentException("Invalid report");
    }

    public boolean validAt(long now, long ttlTicks) {
        return now >= tick && now - tick < ttlTicks;
    }
}
