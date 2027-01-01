package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.OpenReloadRejoinContinuation;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.runtime.TeamPhaseDirector.RejoinCover;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadRejoinPolicy.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.HOLD_FIRE;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.STATIONARY;
import static com.example.tacztactical.runtime.FireControl.Outcome.SHOT;
import static org.junit.jupiter.api.Assertions.*;

class RejoinDelayedHoldTest {
    private final UUID captain = new UUID(1, 1), mg = new UUID(1, 2), focus = new UUID(1, 3);
    private final Set<UUID> team = Set.of(captain, mg);
    private final OpenReloadRejoinContinuation start = new OpenReloadRejoinContinuation(377197, 377245, captain, team);
    private final Assignment gun = new Assignment(AIMED_FIRE, STATIONARY, Optional.empty(), focus.toString(), 1);
    private final Route route = new Route(new XZ(40, 0), new XZ(45.32, 0), new XZ(0, 0), 42);
    private final Gate stopped = new Gate(true, true, true, true, true, true, true, false, true, false);

    private boolean accepts(OpenReloadRejoinContinuation state, long issued) {
        var watch = new Assignment(OVERWATCH, STATIONARY, Optional.empty(), focus.toString(), 0);
        var hold = new TeamPhasePlan(HOLD_FIRE, issued, 48, 1, Map.of(captain.toString(), watch, mg.toString(), gun));
        return state.acceptsPlan(hold, captain, team, captain, focus, false);
    }

    @Test void firstHoldMayArriveAtAnyOfEightConsecutiveOpportunitiesNotTheNinth() {
        var state = start;
        for (long now = 377246; now <= 377253; now++) {
            assertTrue(state.canInspect(now, captain, team, false));
            assertTrue(accepts(state, now));
            assertFalse(accepts(state, now + 1)); // no skipping a possible first HOLD
            assertFalse(accepts(state, now - 1));
            assertTrue(state.mayWait(false, 377238, now, .85, stopped, route));
            state = state.afterEmpty(now);
        }
        assertFalse(state.canInspect(377254, captain, team, false));
        assertFalse(accepts(state, 377254));
        assertFalse(state.mayWait(false, 377238, 377254, .85, stopped, route));
    }

    private OpenReloadRejoinContinuation bind(OpenReloadRejoinContinuation state, long issued, int lease) {
        var watch = new Assignment(OVERWATCH, STATIONARY, Optional.empty(), focus.toString(), 0);
        var plan = new TeamPhasePlan(HOLD_FIRE, issued, lease, 1, Map.of(captain.toString(), watch, mg.toString(), gun));
        return state.bind(plan, issued, captain, team, captain, focus, false);
    }

    @Test void r6AimedMgCanArmTheBoundHoldOnlyAfterTheRealShot() {
        var second = start.afterEmpty(377246);
        assertTrue(accepts(second, 377247));
        assertFalse(accepts(second, 377248));
        var bound = bind(second, 377247, 48);
        for (long tick = 377247; tick <= 377260; tick++) {
            assertTrue(bound.mayWait(false, 377238, tick, .85, stopped, route));
            assertEquals(Decision.NO_COVER, bound.decision(377238, tick, .85, stopped, route));
        }
        var shot = RejoinCover.observe(true, 377247, 377260, AIMED_FIRE, "AIMED_FIRE", SHOT);
        boolean armed = shot.covers(bound, false, captain, mg, gun, focus, 377247, 377261);
        assertTrue(armed);
        var ready = new Gate(true, true, true, true, true, true, true, false, true, armed);
        assertFalse(bound.mayWait(false, 377238, 377261, .85, ready, route));
        assertEquals(Decision.MOVING, bound.decision(377238, 377261, .85, ready, route));
        assertEquals(Decision.DISTANCE_LIMIT, bound.decision(377238, 377261, 8, ready, route));
        assertFalse(bound.mayWait(true, 377238, 377270, .85, stopped, route));
        assertTrue(shot.covers(bound, true, captain, mg, gun, focus, 377247, 377268));
        assertFalse(shot.covers(bound, true, captain, mg, gun, focus, 377247, 377269));
        assertFalse(shot.covers(bound, false, captain, captain, gun, focus, 377247, 377261));
        assertFalse(shot.covers(bound, false, captain, focus, gun, focus, 377247, 377261));
        assertFalse(bound.acceptsReceipt(false, 377197, 377244, 377247));
        assertFalse(second.acceptsReceipt(false, 377248, 377249, 377250));
        assertFalse(second.acceptsReceipt(false, 377247, 377246, 377248));
        assertEquals(Decision.NO_COVER, evaluate(377238, 377254, .85, stopped, route));
        var receipt = RejoinCover.observe(true, 377247, 377248, AIMED_FIRE, "AIMED_FIRE", SHOT);
        assertTrue(receipt.covers(second, false, captain, mg, gun, focus, 377247, 377249));
        assertFalse(receipt.covers(second, false, captain, captain, gun, focus, 377247, 377249));
        assertFalse(receipt.covers(second, false, captain, mg, gun, focus, 377248, 377249));
    }

    @Test void latePublicationStillRequiresBindingAndNeverChangesTheReturnBudget() {
        for (int delay : new int[]{1, 2, 8}) {
            var state = start;
            long issued = start.expired() + delay;
            for (long t = 377246; t < issued; t++) state = state.afterEmpty(t);
            int left = 0;
            for (long t = issued; t <= 377254; t++) if (state.mayWait(false, 377238, t, .85, stopped, route)) left++;
            assertEquals(9 - delay, left);
            var bound = bind(state, issued, 48);
            assertTrue(bound.mayWait(false, 377238, 377260, .85, stopped, route));
            assertTrue(bound.acceptsReceipt(false, issued, 377260, 377261));
            assertFalse(bound.mayWait(false, 377238, 377260, 3, stopped, route));
            assertTrue(state.acceptsReceipt(false, issued, 377253, 377254));
            assertFalse(state.acceptsReceipt(false, issued, 377254, 377254));
            assertFalse(state.acceptsReceipt(false, issued, 377253, 377255));
            assertFalse(state.mayWait(false, issued - 60, issued, .85, stopped, route));
            assertFalse(state.mayWait(false, 377238, issued, 3, stopped, route));
        }
    }

    @Test void missingChecksOrLostAuthorityCannotBridgeAnEmptyTick() {
        assertThrows(IllegalArgumentException.class, () -> start.afterEmpty(377247));
        var second = start.afterEmpty(377246);
        assertThrows(IllegalArgumentException.class, () -> second.afterEmpty(377246));
        assertFalse(second.canInspect(377247, mg, team, false));
        assertFalse(second.canInspect(377247, captain, Set.of(captain), false));
        assertFalse(second.canInspect(377247, captain, team, true));
        assertFalse(second.canInspect(377248, captain, team, false));
    }

    @Test void earlierOfOriginalDeadlineAndFirstHoldExpiryIsExclusive() {
        var bound = bind(start.afterEmpty(377246), 377247, 48);
        assertTrue(bound.mayWait(false, 377238, 377294, .85, stopped, route));
        assertFalse(bound.mayWait(false, 377238, 377295, .85, stopped, route));
        assertFalse(bound.acceptsReceipt(false, 377247, 377294, 377295));
        assertFalse(bound.canInspect(377248, captain, team, false));
        assertThrows(IllegalArgumentException.class, () -> bound.afterEmpty(377247));
        assertThrows(IllegalArgumentException.class, () -> bind(bound, 377247, 49));
        assertFalse(accepts(bound, 377248));
        assertFalse(bound.acceptsPlan(null, captain, team, captain, focus, false));
        assertTrue(bound.mayWait(false, 377220, 377279, .85, stopped, route));
        for (long now : new long[]{377280, 377281}) {
            assertFalse(bound.mayWait(false, 377220, now, .85, stopped, route));
            assertEquals(Decision.TIMED_OUT, bound.decision(377220, now, .85, stopped, route));
        }
    }

    @Test void injuryCommandLossPinGunChangeOrUnsafePathStillEndsLateWait() {
        var bound = bind(start.afterEmpty(377246), 377247, 48);
        for (var lost : new Gate[]{new Gate(true, false, true, true, true, true, true, false, true, false),
                new Gate(true, true, true, false, true, true, true, false, true, false),
                new Gate(true, true, true, true, true, true, true, true, true, false),
                new Gate(true, true, true, true, true, false, true, false, true, false),
                new Gate(true, true, true, true, true, true, true, false, false, false)}) {
            assertFalse(bound.mayWait(false, 377238, 377260, .85, lost, route));
            assertNotEquals(Decision.MOVING, bound.decision(377238, 377260, .85, lost, route));
        }
    }
}
