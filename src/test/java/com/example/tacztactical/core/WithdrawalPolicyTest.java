package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.WithdrawalPolicy.*;
import static com.example.tacztactical.core.WithdrawalPolicy.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

class WithdrawalPolicyTest {
    @Test void thresholdsRequireRealPressureAndAValidRoute() {
        assertEquals(HOLD, decide(new Situation(.8, 3, 1, 0, true, false, true, true, false)));
        assertEquals(HOLD, decide(new Situation(.8, 5, 2, 0, true, false, true, true, false)));
        assertEquals(WITHDRAW, decide(new Situation(.8, 4, 2, 0, true, false, true, true, false)));
        assertEquals(WITHDRAW, decide(new Situation(.8, 5, 0, 2, true, false, false, true, false)));
        assertEquals(WITHDRAW, decide(new Situation(.8, 5, 0, 0, true, true, false, true, false)));
        assertEquals(LAST_STAND, decide(new Situation(.8, 5, 0, 0, true, true, false, false, false)));
        assertThrows(IllegalArgumentException.class, () -> new Situation(1, 2, 1, 2, true, true, true, true, false));
    }

    @Test void localSurvivalDoesNotNeedCommand() {
        assertEquals(HOLD, decide(new Situation(.31, 4, 2, 0, false, true, true, true, false)));
        assertEquals(REGROUP_REAR, decide(new Situation(.30, 4, 2, 1, false, true, true, true, false)));
        assertEquals(LAST_STAND, decide(new Situation(.29, 4, 2, 1, false, true, false, true, false)));
        assertEquals(WITHDRAW, decide(new Situation(.5, 4, 2, 0, false, false, true, true, true)));
        assertEquals(LAST_STAND, decide(new Situation(.5, 4, 2, 0, false, false, true, false, true)));
    }

    @Test void alternateFireAndMovementAndSettleOnlyOnce() {
        for (int leg = 0; leg < 4; leg++) {
            assertNotEquals(movementForLeg(0, leg).canShoot(), movementForLeg(1, leg).canShoot());
            assertNotEquals(movementForLeg(0, leg), movementForLeg(0, leg + 1));
        }
        for (EndReason reason : EndReason.values()) {
            assertEquals(reason == EndReason.TACTICAL_DISENGAGEMENT, canLeaveSupplies(reason, true, false));
            assertFalse(canLeaveSupplies(reason, false, false));
            assertFalse(canLeaveSupplies(reason, true, true));
        }
    }

    @Test void deliveryRequiresLiveCommandAndContact() {
        var order = new CommandState(OrderType.WITHDRAW_TEAM, 10, 15, 25);
        assertFalse(order.canStart(14, true, true));
        assertTrue(order.canStart(15, true, true));
        assertFalse(order.canStart(16, false, true));
        assertFalse(order.canStart(16, true, false));
        assertFalse(order.canStart(25, true, true));
    }
}
