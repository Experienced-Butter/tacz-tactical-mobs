package com.example.tacztactical.core.arena;

import static com.example.tacztactical.core.arena.ArenaOutcome.*;

/** Stateless adjudication from both teams' totals sampled at the same server tick. */
public final class ArenaRules {
    private static final double HEALTH_EPSILON = 1e-6;
    /** Ten minutes at Minecraft's nominal 20 ticks/second. */
    public static final int DEFAULT_MONSTER_LIMIT_TICKS = 20 * 60 * 10;
    /** Keep the resolved teams visible and frozen for three seconds before arena cleanup. */
    public static final int RESULT_LINGER_TICKS = 20 * 3;

    private ArenaRules() {}

    /**
     * {@code playerParticipating} is a match-lifetime latch set only by positive combat
     * damage between a player and a roster. It removes the clock, not elimination or retreat.
     */
    public record Snapshot(int redAlive, double redHealth, int blueAlive, double blueHealth,
                           boolean redWithdrawn, boolean blueWithdrawn, long elapsedTicks, long limitTicks,
                           boolean playerParticipating) {
        /** Compatibility constructor for monster-only checks and callers with no player evidence. */
        public Snapshot(int redAlive, double redHealth, int blueAlive, double blueHealth,
                        boolean redWithdrawn, boolean blueWithdrawn, long elapsedTicks, long limitTicks) {
            this(redAlive, redHealth, blueAlive, blueHealth, redWithdrawn, blueWithdrawn,
                    elapsedTicks, limitTicks, false);
        }

        public Snapshot {
            if (redAlive < 0 || blueAlive < 0) throw new IllegalArgumentException("negative survivor count");
            if (!Double.isFinite(redHealth) || redHealth < 0 || !Double.isFinite(blueHealth) || blueHealth < 0) {
                throw new IllegalArgumentException("health totals must be finite and non-negative");
            }
            if (elapsedTicks < 0 || limitTicks <= 0) throw new IllegalArgumentException("invalid arena timer");
        }
    }

    public static ArenaOutcome evaluate(Snapshot s) {
        boolean redOut = s.redAlive() == 0 || s.redWithdrawn();
        boolean blueOut = s.blueAlive() == 0 || s.blueWithdrawn();
        if (redOut && blueOut) return DRAW;
        if (redOut) return BLUE_WIN;
        if (blueOut) return RED_WIN;
        // A human has entered the fight. There is no clock to run out; elimination and
        // withdrawal still end the match. The latch is sticky for this match only.
        if (s.playerParticipating()) return ONGOING;
        if (s.elapsedTicks() < s.limitTicks()) return ONGOING;

        // Ignore tiny differences from floating-point accumulation, not survivor counts.
        double difference = s.redHealth() - s.blueHealth();
        if (Math.abs(difference) <= HEALTH_EPSILON) return DRAW;
        return difference > 0 ? RED_WIN : BLUE_WIN;
    }

    public static boolean finished(ArenaOutcome outcome) {
        return outcome != null && outcome != ONGOING;
    }
}
