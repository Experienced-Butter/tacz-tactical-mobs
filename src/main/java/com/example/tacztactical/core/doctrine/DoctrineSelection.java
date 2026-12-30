package com.example.tacztactical.core.doctrine;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

public final class DoctrineSelection {
    private DoctrineSelection() {}

    /**
     * Null/empty enabled means unrestricted. Only absent weights inherit the catalog;
     * an explicitly invalid weight disables that entry. Never re-enable an empty pool.
     */
    public static Optional<TacticalDoctrine> choose(Collection<TacticalDoctrine> enabled,
                                                   Map<TacticalDoctrine, Double> weights,
                                                   RandomGenerator random) {
        boolean all = enabled == null || enabled.isEmpty();
        var defaults = DoctrineCatalog.defaultWeights();
        var doctrines = TacticalDoctrine.values();
        double[] chances = new double[doctrines.length];
        double largest = 0;
        // Enum order makes the draw independent of collection order and duplicate entries.
        for (TacticalDoctrine doctrine : doctrines) {
            if (!all && !enabled.contains(doctrine)) continue;
            Double fallback = defaults.get(doctrine);
            Double weight = weights == null ? fallback : weights.getOrDefault(doctrine, fallback);
            if (weight == null || !Double.isFinite(weight) || weight <= 0) continue;
            chances[doctrine.ordinal()] = weight;
            largest = Math.max(largest, weight);
        }
        if (largest == 0) return Optional.empty();

        // Normalize before summing so even multiple Double.MAX_VALUE weights are usable.
        double total = 0;
        for (int i = 0; i < chances.length; i++) {
            chances[i] /= largest;
            total += chances[i];
        }
        double draw = (random == null ? RandomGenerator.getDefault() : random).nextDouble() * total;
        double cumulative = 0;
        TacticalDoctrine last = null;
        for (TacticalDoctrine doctrine : doctrines) {
            double chance = chances[doctrine.ordinal()];
            if (chance == 0) continue;
            last = doctrine;
            cumulative += chance;
            if (draw < cumulative) return Optional.of(doctrine);
        }
        return Optional.of(last); // Rounding at the upper edge must not pick a disabled entry.
    }
}
