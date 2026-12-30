package com.example.tacztactical.core.doctrine;

import com.example.tacztactical.core.Role;

/**
 * Unit-scale biases for advancing, using cover, suppressing and scouting, respectively.
 * Range is a positioning preference in blocks, not permission to see or fire through cover.
 */
public record DoctrineProfile(TacticalDoctrine doctrine, double defaultWeight, double aggression,
                              double caution, double suppressionBias, double reconBias,
                              double preferredRangeBlocks, Role specialPreference) {
    public DoctrineProfile {
        if (doctrine == null) throw new IllegalArgumentException("doctrine is required");
        if (!Double.isFinite(defaultWeight) || defaultWeight < 0) {
            throw new IllegalArgumentException("defaultWeight must be finite and non-negative");
        }
        checkBias("aggression", aggression);
        checkBias("caution", caution);
        checkBias("suppressionBias", suppressionBias);
        checkBias("reconBias", reconBias);
        if (!(preferredRangeBlocks > 0 && preferredRangeBlocks <= 128)) {
            throw new IllegalArgumentException("preferredRangeBlocks must be in (0, 128]");
        }
        if (specialPreference == Role.BOUNTY_HUNTER) {
            throw new IllegalArgumentException("Bounty hunters cannot join a squad");
        }
    }

    private static void checkBias(String name, double value) {
        if (!(value >= 0 && value <= 1)) throw new IllegalArgumentException(name + " must be in [0, 1]");
    }
}
