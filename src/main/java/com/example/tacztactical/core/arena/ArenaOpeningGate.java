package com.example.tacztactical.core.arena;

/** One per match. Entry to combat requires both complete rosters on the same tick. */
public final class ArenaOpeningGate {
    // Bound retention of a broken deployment, not a minimum wait or an extension of combat time.
    public static final int MAX_WAIT_TICKS = 20 * 10;
    public enum Stage { COUNTDOWN, WAITING, OPEN, INVALID_ROSTER, TIMED_OUT }

    /** Missing, invalid and not ticking are mutually exclusive subsets of enrolled members. */
    public record Roster(int expected, int enrolled, int missing, int invalid, int notTicking, boolean active) {
        public Roster {
            if (expected < 0 || enrolled < 0 || missing < 0 || invalid < 0 || notTicking < 0
                    || (long) missing + invalid + notTicking > enrolled)
                throw new IllegalArgumentException("inconsistent opening roster");
        }

        private boolean broken() {
            return !active || expected == 0 || expected != enrolled || invalid != 0;
        }

        private boolean pending() {
            return missing != 0 || notTicking != 0;
        }
    }

    private final long scheduledAt;
    private long openedAt;
    private Stage stage = Stage.COUNTDOWN;

    public ArenaOpeningGate(long scheduledAt) {
        this.scheduledAt = scheduledAt;
    }

    public long scheduledAt() { return scheduledAt; }
    public Stage stage() { return stage; }
    public long elapsed(long now) { return stage == Stage.OPEN ? Math.max(0, now - openedAt) : 0; }

    public Stage sample(long now, Roster red, Roster blue) {
        if (now < scheduledAt || (stage != Stage.COUNTDOWN && stage != Stage.WAITING)) return stage;
        if (red.broken() || blue.broken() || red.expected() != blue.expected()) {
            stage = Stage.INVALID_ROSTER;
        } else if (now - scheduledAt > MAX_WAIT_TICKS) {
            stage = Stage.TIMED_OUT;
        } else if (red.pending() || blue.pending()) {
            stage = now - scheduledAt == MAX_WAIT_TICKS ? Stage.TIMED_OUT : Stage.WAITING;
        } else {
            openedAt = now;
            stage = Stage.OPEN;
        }
        return stage;
    }
}
