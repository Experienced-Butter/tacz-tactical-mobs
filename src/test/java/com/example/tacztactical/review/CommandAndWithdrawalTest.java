package com.example.tacztactical.review;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.tacztactical.core.WithdrawalPolicy.*;
import static com.example.tacztactical.core.WithdrawalPolicy.Decision.*;
import static org.junit.jupiter.api.Assertions.*;

class CommandAndWithdrawalTest {
    @Test void lastSurvivorCannotIssueANewTeamWithdrawalButCanFinishOne() {
        var alone = new Situation(.85, 5, 4, 0, true, true, true, true, false);
        assertEquals(HOLD, decide(alone));
        var wounded = new Situation(CRITICAL_HEALTH, 5, 4, 1, true, true, true, true, false);
        assertEquals(REGROUP_REAR, decide(wounded));
        var executing = new Situation(CRITICAL_HEALTH, 5, 4, 1, false, false, false, true, true);
        assertEquals(WITHDRAW, decide(executing));
    }

    @Test void orderInProgressOutranksLocalCoverButNeverCreatesAnEscapeRoute() {
        for (boolean captain : List.of(false, true)) for (boolean breached : List.of(false, true)) {
            for (boolean rear : List.of(false, true)) for (boolean route : List.of(false, true)) {
                var executing = new Situation(.1, 6, 1, 1, captain, breached, rear, route, true);
                assertEquals(route ? WITHDRAW : LAST_STAND, decide(executing), executing::toString);
                var local = new Situation(.1, 6, 1, 1, captain, breached, rear, route, false);
                if (!captain || !breached) assertEquals(rear ? REGROUP_REAR : LAST_STAND, decide(local));
                else assertEquals(route ? WITHDRAW : LAST_STAND, decide(local));
            }
        }
    }

    @Test void invalidLivingSnapshotsAreRejectedAtConstruction() {
        for (double health : new double[]{Double.NaN, Double.NEGATIVE_INFINITY, -.001, Math.nextUp(1.0)}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Situation(health, 3, 0, 0, false, false, false, false, false));
        }
        for (int[] counts : new int[][]{{0, 0, 0}, {3, -1, 0}, {3, 3, 0}, {3, 1, -1}, {3, 2, 2}}) {
            assertThrows(IllegalArgumentException.class, () -> new Situation(.5, counts[0], counts[1],
                    counts[2], false, false, false, false, false));
        }
    }

    @Test void oddSizedTeamHasCoverOnBothLegsEvenForLargeIndices() {
        for (int leg : new int[]{0, 1, Integer.MAX_VALUE - 1, Integer.MAX_VALUE}) {
            int covering = 0;
            for (int member = 0; member < 7; member++) {
                if (movementForLeg(member, leg).canShoot()) covering++;
            }
            assertEquals(leg % 2 == 0 ? 3 : 4, covering);
        }
        assertEquals(MovementState.RUN, movementForLeg(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> movementForLeg(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> movementForLeg(0, -1));
    }

    @Test void oneTickOrderDoesNotReviveAfterExpirationOrCommandLoss() {
        long delivery = Long.MAX_VALUE - 1;
        for (OrderType type : OrderType.values()) {
            var instant = new CommandState(type, delivery, delivery, Long.MAX_VALUE);
            assertFalse(instant.canStart(delivery - 1, true, true));
            assertFalse(instant.canStart(delivery, true, false));
            assertFalse(instant.canStart(delivery, false, true));
            assertTrue(instant.canStart(delivery, true, true));
            assertFalse(instant.canStart(Long.MAX_VALUE, true, true));
        }
        assertThrows(IllegalArgumentException.class, () -> new CommandState(OrderType.FLANK, -1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new CommandState(OrderType.SCOUT, 5, 4, 6));
        assertThrows(IllegalArgumentException.class, () -> new CommandState(OrderType.SUPPRESS, 0, 5, 5));
    }

    @Test void onlySuccessfulActiveDisengagementConsumesSettlementAcrossRetries() {
        boolean settled = false;
        int drops = 0;
        for (EndReason reason : List.of(EndReason.PATH_FAILED, EndReason.TIMEOUT,
                EndReason.TACTICAL_DISENGAGEMENT, EndReason.TACTICAL_DISENGAGEMENT, EndReason.UNLOAD)) {
            if (canLeaveSupplies(reason, true, settled)) {
                assertEquals(EndReason.TACTICAL_DISENGAGEMENT, reason);
                drops++;
                settled = true; // The encounter, not a member, owns this flag.
            }
        }
        assertEquals(1, drops);
        for (EndReason reason : EndReason.values()) assertFalse(canLeaveSupplies(reason, false, settled));
    }
}
