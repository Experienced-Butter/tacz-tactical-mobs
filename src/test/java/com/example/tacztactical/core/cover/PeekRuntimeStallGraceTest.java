package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.cover.CoverTactics.Status;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.cover.PeekCycle.*;
import static org.junit.jupiter.api.Assertions.*;

class PeekRuntimeStallGraceTest {
    private static final Input HOME = new Input(true, false, true, true, false, false, false, Status.SAFE);
    private static final Input OUT = new Input(false, false, true, true, true, false, false, Status.SAFE);
    private static final Input CLEAR_COOLING = new Input(false, true, false, true, true, false, false, Status.SAFE);

    @Test void runtimeWaitsForAimSettleInsteadOfCancellingAtFiveTicks() {
        var start = tick(hidden(0, Budget.forRole(com.example.tacztactical.core.Role.ASSAULTER, false)), 8, HOME, RUNTIME_OUT_TICKS, RUNTIME_STALL_TICKS).state();
        assertTrue(RUNTIME_STALL_TICKS > STALL_TICKS);
        assertEquals(Action.MOVE_OUT, tick(start, 12, OUT, RUNTIME_OUT_TICKS, RUNTIME_STALL_TICKS).action());
        var exposed = tick(start, 30, CLEAR_COOLING, RUNTIME_OUT_TICKS, RUNTIME_STALL_TICKS).state();
        assertEquals(Phase.EXPOSED, exposed.phase());
        // Five or even ten ticks without readiness no longer kills the window.
        var waiting = tick(exposed, 40, CLEAR_COOLING, RUNTIME_OUT_TICKS, RUNTIME_STALL_TICKS);
        assertEquals(Phase.EXPOSED, waiting.state().phase());
        assertEquals(Action.HOLD, waiting.action());
        // Default pure tests keep the original five-tick stall budget.
        assertEquals(Reason.STALLED, tick(exposed, 35, CLEAR_COOLING, RUNTIME_OUT_TICKS, STALL_TICKS).reason());
        assertThrows(IllegalArgumentException.class, () -> tick(exposed, 40, CLEAR_COOLING, RUNTIME_OUT_TICKS, 0));
        assertThrows(IllegalArgumentException.class, () -> tick(exposed, 40, CLEAR_COOLING, RUNTIME_OUT_TICKS, 41));
    }
}
