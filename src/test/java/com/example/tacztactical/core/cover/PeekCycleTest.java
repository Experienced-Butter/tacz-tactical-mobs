package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Event;
import com.example.tacztactical.core.cover.CoverTactics.Status;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.tacztactical.core.cover.PeekCycle.*;
import static org.junit.jupiter.api.Assertions.*;

class PeekCycleTest {
    private static final Input HOME = new Input(true, false, true, true, false, false, false, Status.SAFE);
    private static final Input OUT = new Input(false, false, true, true, true, false, false, Status.SAFE);
    private static final Input CLEAR = new Input(false, true, true, true, true, false, false, Status.SAFE);
    private static final Input COOLING = new Input(false, true, false, true, true, false, false, Status.SAFE);

    private static State moving(Budget budget) { return tick(hidden(0, budget), 8, HOME).state(); }
    private static State exposed(Budget budget) { return tick(moving(budget), 12, CLEAR).state(); }

    @Test void singleShotCompletesCycleWithoutWaitingForTheNextTickToWithdraw() {
        assertEquals(Action.HOLD, tick(hidden(0), 7, HOME).action());
        var start = event(hidden(0), 8, HOME, Signal.START);
        assertEquals(Phase.PEEK_OUT, start.state().phase());
        assertEquals(List.of(Event.PEEK_START), start.events());
        assertEquals(Action.MOVE_OUT, tick(start.state(), 11, OUT).action());
        var arrived = event(start.state(), 12, CLEAR, Signal.EXPOSED);
        assertEquals(List.of(Event.PEEK_EXPOSE), arrived.events());
        assertEquals(Action.HOLD, event(arrived.state(), 12, CLEAR, Signal.CLEAR_SHOT).action());
        var permitted = event(arrived.state(), 13, CLEAR, Signal.CLEAR_SHOT);
        assertEquals(Action.FIRE, permitted.action());
        assertTrue(permitted.events().isEmpty());
        var back = shot(permitted.state(), 13);
        assertEquals(List.of(Event.PEEK_FIRE, Event.PEEK_RETREAT), back.events());
        assertEquals(Action.MOVE_BACK, back.action());
        assertEquals(13, back.state().sinceTick());
        assertTrue(tick(back.state(), 14, OUT).events().isEmpty());
        var done = tick(back.state(), 17, HOME);
        assertEquals(List.of(Event.PEEK_CYCLE_DONE), done.events());
        assertEquals(hidden(17), done.state());
    }

    @Test void eachRoleFitsItsCappedPeekBurstAtTwoTickIntervals() {
        for (Role role : Role.values()) for (boolean suppressing : new boolean[]{false, true}) {
            Budget budget = Budget.forRole(role, suppressing);
            int expected = switch (role) {
                case SNIPER, BOUNTY_HUNTER, SHOTGUNNER -> 1;
                case ASSAULTER -> 5;
                case MACHINE_GUNNER -> 10;
                case RIFLEMAN, CAPTAIN -> suppressing ? 9 : 3;
            };
            assertEquals(expected, budget.maxShots());
            State s = exposed(budget);
            for (int i = 0; i < expected; i++) {
                int now = 13 + i * 2;
                var permit = tick(s, now, CLEAR);
                assertEquals(Action.FIRE, permit.action(), role + " #" + i);
                var fired = event(permit.state(), now, CLEAR, Signal.BURST_SHOT);
                assertEquals(i + 1, fired.state().shots());
                assertEquals(8, fired.state().startTick());
                s = fired.state();
                if (i + 1 < expected) {
                    assertEquals(Phase.EXPOSED, s.phase());
                    assertEquals(12, s.sinceTick());
                    assertEquals(List.of(Event.PEEK_FIRE), fired.events());
                    assertEquals(Action.HOLD, tick(s, now + 1, COOLING).action());
                } else {
                    assertEquals(Phase.WITHDRAW, s.phase());
                    assertEquals(now, s.sinceTick());
                    assertEquals(Action.MOVE_BACK, fired.action());
                }
            }
            assertEquals(hidden(40, budget), tick(s, 40, HOME).state());
        }
    }

    @Test void explicitBurstEndAndEarlyLastShotBothShortenALongMachineGunBurst() {
        State permit = tick(exposed(Budget.forRole(Role.MACHINE_GUNNER, true)), 13, CLEAR).state();
        State afterOne = shot(permit, 13, false).state();
        var ended = event(afterOne, 13, CLEAR, Signal.BURST_END);
        assertEquals(Action.MOVE_BACK, ended.action());
        assertEquals(List.of(Event.PEEK_RETREAT), ended.events());
        assertEquals(Reason.BURST_END, ended.reason());
        var finalShot = shot(tick(afterOne, 15, CLEAR).state(), 15, true);
        assertEquals(Phase.WITHDRAW, finalShot.state().phase());
        assertEquals(2, finalShot.state().shots());
    }

    @Test void everyInterruptOverridesAReadyShotWhileLeavingOrExposed() {
        for (Signal signal : List.of(Signal.CANCEL, Signal.TARGET_LOST, Signal.SUPPRESSED, Signal.INJURED)) {
            for (State s : List.of(moving(DEFAULT), exposed(DEFAULT))) {
                var interrupted = event(s, 13, CLEAR, signal);
                assertEquals(Phase.WITHDRAW, interrupted.state().phase(), signal.name());
                assertEquals(Action.MOVE_BACK, interrupted.action());
                assertEquals(List.of(Event.PEEK_RETREAT), interrupted.events());
            }
        }
        var lost = new Input(false, true, true, false, true, false, false, Status.SAFE);
        assertEquals(Reason.TARGET_LOST, tick(exposed(DEFAULT), 13, lost).reason());
        var cancelled = new Input(false, true, true, true, true, true, false, Status.SAFE);
        assertEquals(Reason.CANCELLED, tick(exposed(DEFAULT), 13, cancelled).reason());
    }

    @Test void neverReturnToAnOverrunOrHazardousHide() {
        for (Status status : List.of(Status.COMPROMISED, Status.INVALID)) {
            var unsafe = new Input(false, true, true, true, true, false, false, status);
            var step = tick(exposed(DEFAULT), 13, unsafe);
            assertEquals(Action.REPLAN, step.action());
            assertEquals(Phase.WITHDRAW, step.state().phase());
            assertEquals(List.of(Event.COVER_COMPROMISED, Event.PEEK_RETREAT), step.events());
        }
        assertEquals(Action.REPLAN, event(hidden(0), 8, HOME, Signal.COMPROMISED).action());
        var danger = new Input(false, true, true, true, true, false, true, Status.SAFE);
        assertEquals(Action.REPLAN, tick(exposed(DEFAULT), 13, danger).action());
    }

    @Test void hardExposureLimitWinsEvenWhenSlowShotsKeepMakingProgress() {
        State s = exposed(Budget.forRole(Role.ASSAULTER, false));
        for (int now : new int[]{13, 17, 21}) s = shot(tick(s, now, CLEAR).state(), now, false).state();
        var timeout = tick(s, 24, CLEAR);
        assertEquals(Reason.TIMEOUT, timeout.reason());
        assertEquals(Action.MOVE_BACK, timeout.action());
        assertEquals(3, timeout.state().shots());
        assertThrows(IllegalArgumentException.class, () -> new Budget(25, 10));
        assertThrows(IllegalArgumentException.class, () -> new Budget(24, 30));
    }

    @Test void failedFirstShotAndLongCooldownWithdrawBeforeHardLimit() {
        State s = exposed(Budget.forRole(Role.MACHINE_GUNNER, true));
        var permit = tick(s, 13, CLEAR);
        assertEquals(Reason.STALLED, tick(permit.state(), 17, COOLING).reason());
        State afterOne = shot(permit.state(), 13, false).state();
        assertEquals(Action.HOLD, tick(afterOne, 17, COOLING).action());
        var stalled = tick(afterOne, 18, COOLING);
        assertEquals(Reason.STALLED, stalled.reason());
        assertEquals(Action.MOVE_BACK, stalled.action());
    }

    @Test void blockedShotAndStaleOrDuplicateAcknowledgementsAreRejected() {
        State s = exposed(DEFAULT);
        var obstructed = new Input(false, true, true, true, false, false, false, Status.SAFE);
        assertEquals(Action.HOLD, tick(s, 13, obstructed).action());
        assertThrows(IllegalStateException.class, () -> shot(s, 13));
        State permit = tick(s, 13, CLEAR).state();
        assertThrows(IllegalStateException.class, () -> shot(permit, 14));
        State consumed = shot(permit, 13, false).state();
        assertThrows(IllegalStateException.class, () -> shot(consumed, 13));
        assertEquals(Action.HOLD, tick(consumed, 13, CLEAR).action());
        assertThrows(IllegalArgumentException.class, () -> tick(consumed, 12, CLEAR));
    }

    @Test void movementTimeoutEarlyExposureAndBlockedRetreatCannotLoop() {
        var moving = moving(DEFAULT);
        assertEquals(Reason.EARLY_EXPOSURE, event(moving, 10, OUT, Signal.EXPOSED).reason());
        assertEquals(Reason.LEFT_PEEK, tick(exposed(DEFAULT), 13, OUT).reason());
        var back = tick(moving, 28, OUT);
        assertEquals(Reason.TIMEOUT, back.reason());
        assertEquals(Action.MOVE_BACK, back.action());
        State interrupted = event(back.state(), 55, OUT, Signal.CANCEL).state();
        assertEquals(28, interrupted.sinceTick());
        assertEquals(Action.REPLAN, tick(interrupted, 58, OUT).action());
    }
}
