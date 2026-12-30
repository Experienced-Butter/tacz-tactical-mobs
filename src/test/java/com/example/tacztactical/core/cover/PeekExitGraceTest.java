package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.cover.CoverTactics.Status;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.cover.PeekCycle.*;
import static org.junit.jupiter.api.Assertions.*;

class PeekExitGraceTest {
    private static final Input HOME = new Input(true, false, true, true, false, false, false, Status.SAFE);
    private static final Input OUT = new Input(false, false, true, true, true, false, false, Status.SAFE);

    @Test void liveMovementGetsBoundedExtraTimeToReachTheFiringCell() {
        var moving = tick(hidden(0), 8, HOME).state();
        assertTrue(RUNTIME_OUT_TICKS > OUT_TICKS);
        assertEquals(Action.MOVE_OUT, tick(moving, 28, OUT, RUNTIME_OUT_TICKS).action());
        assertEquals(Action.MOVE_OUT, tick(moving, 47, OUT, RUNTIME_OUT_TICKS).action());
        var late = tick(moving, 48, OUT, RUNTIME_OUT_TICKS);
        assertEquals(Action.MOVE_BACK, late.action());
        assertEquals(Reason.TIMEOUT, late.reason());
    }

    @Test void defaultPolicyStillTimesOutAtItsOriginalLimit() {
        var moving = tick(hidden(0), 8, HOME).state();
        assertEquals(Reason.TIMEOUT, tick(moving, 28, OUT).reason());
        assertThrows(IllegalArgumentException.class, () -> tick(moving, 9, OUT, 0));
        assertThrows(IllegalArgumentException.class, () -> tick(moving, 9, OUT, 81));
    }
}
