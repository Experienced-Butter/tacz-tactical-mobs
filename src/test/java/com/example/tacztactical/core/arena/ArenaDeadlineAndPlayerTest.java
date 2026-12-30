package com.example.tacztactical.core.arena;

import com.example.tacztactical.core.arena.ArenaRules.Snapshot;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.arena.ArenaOutcome.*;
import static com.example.tacztactical.core.arena.ArenaRules.evaluate;
import static org.junit.jupiter.api.Assertions.*;

class ArenaDeadlineAndPlayerTest {
    private static final int LIMIT = ArenaRules.DEFAULT_MONSTER_LIMIT_TICKS;

    @Test void monsterOnlyDeadlineIsTenMinutesAtTwentyTicksPerSecond() {
        assertEquals(12_000, LIMIT);
        assertEquals(600, LIMIT / 20);
        assertEquals(ONGOING, evaluate(new Snapshot(4, 70, 3, 65, false, false, LIMIT - 1, LIMIT, false)));
        assertEquals(BLUE_WIN, evaluate(new Snapshot(3, 65, 4, 79.59, false, false, LIMIT, LIMIT, false)));
    }

    @Test void playerInvolvementRemovesOnlyTheDeadlineIncludingAfterTheLimitWouldHavePassed() {
        assertEquals(ONGOING, evaluate(new Snapshot(4, 60, 3, 50, false, false, LIMIT - 1, LIMIT, true)));
        assertEquals(ONGOING, evaluate(new Snapshot(3, 65, 4, 79.59, false, false, LIMIT, LIMIT, true)));
        assertEquals(ONGOING, evaluate(new Snapshot(2, 20, 2, 20, false, false, Long.MAX_VALUE - 1, 1, true)));
        // The player latch never overrides an actual battlefield result.
        assertEquals(BLUE_WIN, evaluate(new Snapshot(0, 0, 2, 24, false, false, 50, LIMIT, true)));
        assertEquals(RED_WIN, evaluate(new Snapshot(2, 24, 3, 72, false, true, 50, LIMIT, true)));
        assertEquals(DRAW, evaluate(new Snapshot(0, 0, 0, 0, false, false, 50, LIMIT, true)));
    }

    @Test void legacySnapshotRemainsMonsterOnlyAndReportsLatchOnlyWhenPresent() {
        assertFalse(new Snapshot(1, 20, 1, 20, false, false, 0, LIMIT).playerParticipating());
        assertTrue(new Snapshot(1, 20, 1, 20, false, false, 0, LIMIT, true).playerParticipating());
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(1, 20, 1, 20, false, false, 0, 0, true));
    }
}
