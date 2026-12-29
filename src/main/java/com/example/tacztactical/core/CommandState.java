package com.example.tacztactical.core;

import java.util.Objects;

/** A delivered intent, not a direct control of the member's movement. End tick is exclusive. */
public record CommandState(OrderType type, long issuedTick, long deliveryTick, long expiresTick) {
    public CommandState {
        Objects.requireNonNull(type);
        if (issuedTick < 0 || deliveryTick < issuedTick || expiresTick <= deliveryTick) {
            throw new IllegalArgumentException("Invalid order time range");
        }
    }

    /** Decides whether a member may start this order. Already-started actions finish locally. */
    public boolean canStart(long tick, boolean captainAlive, boolean inContact) {
        return captainAlive && inContact && tick >= deliveryTick && tick < expiresTick;
    }
}
