package com.example.tacztactical.core;

/** Navigation speed modes calibrated by {@link PlayerPace}; standing is WALK with zero velocity. */
public enum MovementState {
    WALK(PlayerPace.WALK_MULTIPLIER, true), RUN(PlayerPace.RUN_MULTIPLIER, false);

    private final double speedMultiplier;
    private final boolean canShoot;

    MovementState(double speedMultiplier, boolean canShoot) {
        this.speedMultiplier = speedMultiplier;
        this.canShoot = canShoot;
    }

    public double speedMultiplier() { return speedMultiplier; }
    public boolean canShoot() { return canShoot; }
}
