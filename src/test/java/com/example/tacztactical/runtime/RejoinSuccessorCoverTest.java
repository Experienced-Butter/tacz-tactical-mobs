package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.OpenReloadRejoinContinuation;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamPhasePlan.Duty;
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
import static com.example.tacztactical.runtime.FireControl.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

class RejoinSuccessorCoverTest {
    private final UUID captain = new UUID(0, 1), mover = new UUID(0, 2), mg = new UUID(0, 3), focus = new UUID(0, 4);
    private final Set<UUID> team = Set.of(captain, mover, mg);
    private final OpenReloadRejoinContinuation next = new OpenReloadRejoinContinuation(118804, 118852, captain, team);
    private final Route route = new Route(new XZ(40, 0), new XZ(44.25, 0), new XZ(0, 0), 42);

    private Assignment order(Duty duty) {
        return new Assignment(duty, STATIONARY, Optional.empty(), focus.toString(), duty == SUPPRESS ? 6 : 1);
    }

    private TeamPhasePlan hold(int floor, Duty owner, Duty leader, Duty other) {
        return new TeamPhasePlan(HOLD_FIRE, 118853, 48, floor, Map.of(mover.toString(), order(owner),
                captain.toString(), order(leader), mg.toString(), order(other)));
    }

    private boolean accepts(TeamPhasePlan plan) {
        return next.acceptsPlan(plan, captain, team, mover, focus, false);
    }

    @Test void aimedCaptainAloneMeetsOneGunFloorWithoutTurningAnyoneIntoASuppressor() {
        var plan = hold(1, OVERWATCH, AIMED_FIRE, OVERWATCH);
        assertTrue(accepts(plan));
        assertEquals(AIMED_FIRE, plan.assignments().get(captain.toString()).duty());
        assertTrue(accepts(hold(2, OVERWATCH, AIMED_FIRE, SUPPRESS)));
        assertTrue(accepts(hold(2, OVERWATCH, AIMED_FIRE, AIMED_FIRE)));
    }

    @Test void onlyOtherFormalOnTargetFireFillsTheFloor() {
        assertFalse(accepts(hold(1, AIMED_FIRE, OVERWATCH, OVERWATCH)));
        assertFalse(accepts(hold(1, AIMED_FIRE, AIMED_FIRE, OVERWATCH)));
        assertFalse(accepts(hold(1, OVERWATCH, CLOSE_FIRE, OVERWATCH)));
        assertFalse(accepts(hold(2, OVERWATCH, AIMED_FIRE, CLOSE_FIRE)));
        assertFalse(accepts(hold(1, OVERWATCH, AIMED_FIRE, RELOAD)));
        assertThrows(IllegalArgumentException.class, () -> hold(2, OVERWATCH, AIMED_FIRE, OVERWATCH));
        assertThrows(IllegalArgumentException.class, () -> hold(1, OVERWATCH, OVERWATCH, OVERWATCH));
    }

    @Test void aGoodTableDoesNotOverrideCaptainRosterFocusPressureOrAdjacency() {
        var plan = hold(1, OVERWATCH, AIMED_FIRE, OVERWATCH);
        assertFalse(next.acceptsPlan(plan, mg, team, mover, focus, false));
        assertFalse(next.acceptsPlan(plan, captain, Set.of(captain, mover), mover, focus, false));
        assertFalse(next.acceptsPlan(plan, captain, team, mover, mg, false));
        assertFalse(next.acceptsPlan(plan, captain, team, mover, focus, true));
        assertFalse(accepts(new TeamPhasePlan(HOLD_FIRE, 118859, 42, 1, plan.assignments())));
    }

    @Test void directIsAnOptInReceiptNotSuppressionAndNeverAnOrdinaryReturnReceipt() {
        for (var result : FireControl.Outcome.values()) {
            var receipt = RejoinCover.observe(true, 118853, 118854, AIMED_FIRE, "AIMED_FIRE", result);
            assertEquals(result == SHOT || result == LAST_SHOT, receipt != null);
            assertNull(RejoinCover.observe(false, 118853, 118854, AIMED_FIRE, "AIMED_FIRE", result));
        }
        for (var duty : Duty.values()) if (duty != AIMED_FIRE)
            assertNull(RejoinCover.observe(true, 118853, 118854, duty, "AIMED_FIRE", SHOT));
        for (var intent : new String[]{"SUPPRESSIVE_CONTINUE", "SUPPRESSIVE_BURST", "SUPPRESSIVE_ENTRY", null})
            assertNull(RejoinCover.observe(true, 118853, 118854, AIMED_FIRE, intent, SHOT));
        var direct = RejoinCover.observe(true, 118853, 118854, AIMED_FIRE, "AIMED_FIRE", SHOT);
        assertEquals("DIRECT_FIRE", direct.support());
        assertFalse(direct.covers(null, false, mover, captain, order(AIMED_FIRE), focus, 118853, 118855));
        var burst = RejoinCover.observe(false, 118853, 118854, SUPPRESS, "SUPPRESSIVE_BURST", LAST_SHOT);
        assertEquals("SUPPRESSIVE_FIRE", burst.support());
        assertTrue(burst.covers(null, false, mover, captain, order(SUPPRESS), focus, 118853, 118855));
        assertTrue(burst.covers(next, false, mover, captain, order(SUPPRESS), focus, 118853, 118855));
    }

    @Test void staleForeignWrongDutyOrSelfFireCannotResume() {
        var direct = RejoinCover.observe(true, 118853, 118854, AIMED_FIRE, "AIMED_FIRE", SHOT);
        assertFalse(direct.covers(next, false, mover, focus, order(AIMED_FIRE), focus, 118853, 118855));
        assertFalse(direct.covers(next, false, mover, mover, order(AIMED_FIRE), focus, 118853, 118855));
        assertFalse(direct.covers(next, false, mover, captain, order(SUPPRESS), focus, 118853, 118855));
        assertFalse(direct.covers(next, false, mover, captain, order(AIMED_FIRE), mg, 118853, 118855));
        assertFalse(direct.covers(next, false, mover, captain, order(AIMED_FIRE), focus, 118853, 118853));
        assertFalse(direct.covers(next, true, mover, captain, order(AIMED_FIRE), focus, 118853, 118863));
        var old = RejoinCover.observe(false, 118804, 118851, SUPPRESS, "SUPPRESSIVE_BURST", SHOT);
        assertFalse(old.covers(next, false, mover, captain, order(SUPPRESS), focus, 118853, 118854));
    }

    @Test void eightStationaryTicksThenOnlyAnInWindowShotCanResumeOnTheFollowingUpdate() {
        var waiting = new Gate(true, true, true, true, true, true, true, false, true, false);
        for (long t = 118853; t <= 118860; t++) {
            assertTrue(next.mayWait(false, 118844, t, .91, waiting, route));
            assertEquals(Decision.NO_COVER, evaluate(118844, t, .91, waiting, route));
        }
        assertFalse(next.mayWait(false, 118844, 118861, .91, waiting, route));
        assertFalse(next.acceptsReceipt(false, 118853, 118861, 118861));
        assertFalse(next.acceptsReceipt(false, 118859, 118863, 118864));
        var direct = RejoinCover.observe(true, 118853, 118860, AIMED_FIRE, "AIMED_FIRE", SHOT);
        boolean armed = direct.covers(next, false, mover, captain, order(AIMED_FIRE), focus, 118853, 118861);
        var gate = new Gate(true, true, true, true, true, true, true, false, true, armed);
        assertEquals(Decision.MOVING, evaluate(118844, 118861, .91, gate, route));
        assertFalse(next.mayWait(true, 118844, 118861, .91, waiting, route));
        assertTrue(next.acceptsReceipt(true, 118853, 118863, 118864));
        assertEquals(Decision.TIMED_OUT, evaluate(118801, 118861, .91, gate, route));
        assertEquals(Decision.DISTANCE_LIMIT, evaluate(118844, 118861, 8, gate, route));
        for (var lost : new Gate[]{new Gate(true, false, true, true, true, true, true, false, true, armed),
                new Gate(true, true, true, false, true, true, true, false, true, armed),
                new Gate(true, true, true, true, true, true, true, false, false, armed)})
            assertNotEquals(Decision.MOVING, evaluate(118844, 118861, .91, lost, route));
    }
}
