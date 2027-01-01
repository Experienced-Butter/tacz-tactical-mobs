package com.example.tacztactical.core.spawn;

import java.util.function.DoubleSupplier;
import java.util.stream.DoubleStream;

/** One decision per spawn attempt, not per nearby squad, gunner or player. */
public final class MonsterSpawnSuppression {
    private MonsterSpawnSuppression() {}

    public static boolean eligible(boolean enabled, boolean natural, boolean vanillaHostile, boolean tactical) {
        return enabled && natural && vanillaHostile && !tactical;
    }

    /** Distances are squared, from the spawn point to live members in its dimension only. */
    public static boolean reject(int radius, double chance, DoubleStream memberDistancesSqr, DoubleSupplier roll) {
        if (radius <= 0 || !(chance > 0.0 && chance <= 1.0)) return false;
        double radiusSqr = (double) radius * radius;
        return memberDistancesSqr.anyMatch(d -> d >= 0 && d <= radiusSqr)
                && (chance == 1.0 || roll.getAsDouble() < chance);
    }
}
