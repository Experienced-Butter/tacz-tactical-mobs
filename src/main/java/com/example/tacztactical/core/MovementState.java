package com.example.tacztactical.core;

/** Relative navigation speeds, not blocks per tick. Standing is WALK with zero velocity. */
public enum MovementState {
    WALK(0.75, true), RUN(1.25, false);

    private final double speedMultiplier;
    private final boolean canShoot;

    MovementState(double speedMultiplier, boolean canShoot) {
        this.speedMultiplier = speedMultiplier;
        this.canShoot = canShoot;
    }

    public double speedMultiplier() { return speedMultiplier; }
    public boolean canShoot() { return canShoot; }
}
