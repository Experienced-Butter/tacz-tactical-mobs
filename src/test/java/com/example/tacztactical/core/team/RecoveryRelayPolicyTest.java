package com.example.tacztactical.core.team;

import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose.*;
import static com.example.tacztactical.core.team.TeamPhasePlanner.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryRelayPolicyTest {
    private static final UUID CAP = new UUID(1, 1), ID = new UUID(1, 2), FOCUS = new UUID(2, 1);
    private static final EngagementBand BAND = new EngagementBand(30, 34);
    private static final Gate OPEN = gate(0);
    private final RecoveryManeuverPolicy policy = new RecoveryManeuverPolicy();

    private static Gate gate(int block) {
        return new Gate(block == 7 ? PLANNED : NO_ACTIVE_FIRE, CAP, FOCUS, Set.of(CAP, ID),
                block == 1, block == 2, block == 3, block == 4, block == 5, block == 6);
    }

    private static Member sample(UUID id, int distance, int block) {
        var contact = new Contact(FOCUS.toString(), distance, block == 1, block == 2, false, block == 3,
                block == 4 ? MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD : 0);
        var gun = new Gun(BAND, block == 6 ? 0 : 20, 30, block != 7, block == 8, block == 9, false);
        return new Member(id.toString(), id.equals(CAP) ? Role.CAPTAIN : Role.RIFLEMAN,
                block == 5 ? MovementThreatPolicy.LOW_HEALTH : 1, gun, contact, block != 10, 0, Map.of());
    }

    private static Foot at(int distance) { return new Foot(distance, 64, 0); }
    private static Destination to(int distance) { return new Destination(at(distance), distance, 34, true, true); }
    private static TeamPhasePlanner.Result plan(int distance, boolean sight) {
        return TeamPhasePlanner.planDirectHold(new TeamSnapshot(200, true, Posture.DEFENSIVE, false,
                List.of(sample(CAP, 42, 0), sample(ID, distance, sight ? 1 : 0)),
                new Window(true, -1, -1, -1, false), Optional.empty(), Feint.DISABLED));
    }

    @Test void fourMeasuredHopsReachIdealButOnlyNewSightCanGiveAnOrder() {
        for (int i = 0; i < 4; i++) {
            int here = 42 - i * 3, next = here - 3, tick = 30 * i;
            assertEquals(NO_ACTIVE_FIRE, plan(here, false).status());
            assertEquals(i == 0 ? FORWARD : RELAY, stepPurpose(SAFE, BAND, here, next, i));
            assertTrue(policy.grantStep(OPEN, sample(ID, here, 0), SAFE, at(here), false, to(next), 0, tick));
            var leg = policy.active();
            assertNull(policy.chain(FOCUS, ID).landed());
            assertEquals(Outcome.RUN, leg.check(tick + 1, true, false, true));
            assertFalse(policy.grantStep(OPEN, sample(CAP, 42, 0), SAFE, at(42), false, to(39), 0, tick + 1));
            assertEquals(Outcome.RESAMPLE, leg.check(tick + 15, true, true, true));
            policy.finish(tick + 15, at(next), true);
            assertFalse(policy.available(tick + 29));
            assertEquals(at(next), policy.chain(FOCUS, ID).landed());
            assertNull(policy.active());
        }
        assertEquals(4, policy.chain(FOCUS, ID).issued());
        assertFalse(policy.grantStep(OPEN, sample(ID, 30, 0), SAFE, at(30), false, to(29), 0, 9999));
        assertEquals(NO_ACTIVE_FIRE, plan(30, false).status());
        assertEquals(TeamPhasePlan.Duty.AIMED_FIRE, plan(30, true).plan().orElseThrow().assignments().get(ID.toString()).duty());
    }

    @Test void noNewLegOnStopWrongCellUnprotectedLateOrSameTickArrival() {
        for (int i = 0; i < 5; i++) {
            var book = new RecoveryManeuverPolicy();
            assertTrue(book.grantStep(OPEN, sample(ID, 42, 0), SAFE, at(42), false, to(39), 0, 10));
            if (i == 0) book.finish(20);
            else book.finish(i == 3 ? 44 : i == 4 ? 10 : 20, i == 1 ? at(42) : at(39), i != 2);
            assertNull(book.chain(FOCUS, ID).landed());
            assertFalse(book.grantStep(OPEN, sample(ID, 39, 0), SAFE, at(39), false, to(36), 0, 500));
            assertEquals(1, book.chain(FOCUS, ID).issued());
        }
    }

    @Test void receiptCannotOverrideFreshGatePressureHealthOrService() {
        assertTrue(policy.grantStep(OPEN, sample(ID, 42, 10), EXPOSED, at(42), false,
                new Destination(at(40), 40, 26, true), 1, 10));
        policy.finish(20, at(40), true);
        for (int i = 1; i <= 7; i++)
            assertFalse(policy.grantStep(gate(i), sample(ID, 40, 0), SAFE, at(40), false, to(37), 0, 35));
        for (int i = 1; i <= 10; i++)
            assertFalse(policy.grantStep(OPEN, sample(ID, 40, i), SAFE, at(40), false, to(37), 0, 35));
        for (var origin : List.of(SCREENED, EXPOSED))
            assertFalse(policy.grantStep(OPEN, sample(ID, 40, 10), origin, at(40), false, to(37), 0, 35));
        assertFalse(policy.grantStep(OPEN, sample(ID, 40, 0), SAFE, at(39), false, to(37), 0, 35));
        assertFalse(policy.grantStep(OPEN, sample(ID, 40, 0), SAFE, at(40), true, to(37), 0, 35));
        assertFalse(policy.grantStep(OPEN, sample(ID, 40, 0), SAFE, at(40), false, to(40), 0, 35));
        assertFalse(policy.grantStep(OPEN, sample(ID, 40, 0), SAFE, at(40), false, to(37), 1.501, 35));
        assertEquals(1, policy.chain(FOCUS, ID).issued());
        assertTrue(policy.grantStep(OPEN, sample(ID, 40, 0), SAFE, at(40), false, to(37), 1.5, 35));
        policy.finish(45);
        assertFalse(policy.grantStep(OPEN, sample(ID, 40, 0), SAFE, at(40), false, to(37), 0, 100));
    }

    @Test void crossingIdealDoesNotLiftTheImmediateThreatOrOvershootFloor() {
        assertNull(purpose(SAFE, BAND, 32, 29));
        assertEquals(RELAY, stepPurpose(SCREENED, BAND, 32, 29, 0));
        assertEquals(RELAY, stepPurpose(SAFE, BAND, 30, 28, 2));
        assertNull(stepPurpose(SAFE, BAND, 30, 27.99, 2));
        assertNull(stepPurpose(SAFE, BAND, 32, 31.5, 2));
        assertNull(stepPurpose(SAFE, BAND, 32, 33, 2));
        assertNull(stepPurpose(EXPOSED, BAND, 32, 29, 0));
        assertNull(stepPurpose(SAFE, new EngagementBand(13, 14), 15, 12, 1));
        assertNull(stepPurpose(SAFE, BAND, Double.POSITIVE_INFINITY, 30, 1));
        assertFalse(stepCost(EXPOSED, RELAY, new Destination(at(29), 29, 30, true), 0));
        assertFalse(stepCost(SAFE, RELAY, new Destination(at(29), 29, 30, false), 0));
    }

    @Test void onlyCompletelyScreenedAdvancesMayTakeLongerAndDeadlineNeverMoves() {
        var dest = new Destination(at(29), 29, 64, true);
        assertFalse(stepCost(SAFE, REPOSITION, dest, 0));
        assertFalse(stepCost(EXPOSED, SEEK_COVER, to(39), 0));
        assertFalse(stepCost(SAFE, RELAY, new Destination(at(29), 29, 65, true), 0));
        assertFalse(stepCost(SCREENED, RELAY, to(29), .001));
        assertFalse(stepCost(SAFE, RELAY, dest, .001));
        assertTrue(policy.grantStep(OPEN, sample(ID, 36, 0), SAFE, at(36), false, dest, 0, 10));
        assertEquals(0, exposureLimit(policy.active()));
        assertEquals(Outcome.STOP, policy.active().check(74, true, true, true));
    }
}
