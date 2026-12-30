package com.example.tacztactical.core.team;

import com.example.tacztactical.core.team.TeamSnapshot.Destination;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/** One exclusive duty per living member. HOLD_FIRE means fire from the line, not cease fire. */
public record TeamPhasePlan(Phase phase, long issuedAt, int leaseTicks, int minimumFire,
                            Map<String, Assignment> assignments) {
    public enum Phase { HOLD_FIRE, LIMITED_ADVANCE, BREACH, FEINT_WITHDRAW, CQB_DISLODGE }
    public enum Duty { MOVE, SUPPRESS, AIMED_FIRE, RELOAD, OVERWATCH, CLOSE_FIRE, FLANK, EVACUATE, DECOY }
    public enum Profile { STATIONARY, SPRINT_BOUND, ASSAULT_WALK }

    public record Assignment(Duty duty, Profile profile, Optional<Destination> destination,
                             String sector, int minimumRounds) {
        public Assignment {
            Objects.requireNonNull(duty);
            Objects.requireNonNull(profile);
            Objects.requireNonNull(destination);
            boolean mobile = switch (duty) {
                case MOVE, FLANK, EVACUATE, DECOY -> true;
                default -> false;
            };
            // EVACUATE without a pre-cleared exit requests emergency path selection, not a blind run.
            if (sector.isBlank() || minimumRounds < 0 || mobile != (profile != Profile.STATIONARY)
                    || duty != Duty.EVACUATE && mobile != destination.isPresent())
                throw new IllegalArgumentException("Inconsistent assignment");
        }

        public boolean activeFire() {
            return duty == Duty.SUPPRESS || duty == Duty.AIMED_FIRE || duty == Duty.CLOSE_FIRE;
        }
    }

    public TeamPhasePlan {
        Objects.requireNonNull(phase);
        assignments = Collections.unmodifiableMap(new TreeMap<>(assignments));
        if (issuedAt < 0 || leaseTicks <= 0 || minimumFire < 1
                || assignments.values().stream().filter(Assignment::activeFire).count() < minimumFire)
            throw new IllegalArgumentException("Uncovered plan");
    }
}
