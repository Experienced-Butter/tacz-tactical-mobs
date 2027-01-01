package com.example.tacztactical.core;

/** Capacity policy selected by a pure strategy caller. Legacy remains the default. */
public enum SquadCapacity {
    LEGACY(7),
    LARGE_BATTLE(12);

    private final int maximum;

    SquadCapacity(int maximum) {
        this.maximum = maximum;
    }

    public int maximum() {
        return maximum;
    }
}
