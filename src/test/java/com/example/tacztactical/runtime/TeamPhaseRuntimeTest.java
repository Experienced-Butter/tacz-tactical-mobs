package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Profile.*;
import static com.example.tacztactical.runtime.TeamPhaseDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class TeamPhaseRuntimeTest {
    private static final UUID C = new UUID(0, 1), R = new UUID(0, 2), E = new UUID(0, 3), L = new UUID(0, 4);
    private static final EngagementBand BAND = new EngagementBand(20, 30);
    private static final Destination FORWARD = new Destination(new Foot(2, 64, 0), 33, 22, true);

    private static Member member(UUID id, int rounds, boolean lane, boolean hard, double distance,
                                 Map<Route, Destination> routes) {
        return new Member(id.toString(), id.equals(C) ? Role.CAPTAIN : Role.RIFLEMAN, 1,
                new Gun(BAND, rounds, 30, rounds > 0, false, false, rounds < 30),
                new Contact(E.toString(), distance, lane, lane, false, false, 0), hard, 0, routes);
    }
    private static Member support() { return member(C, 22, true, false, 26, Map.of()); }
    private static Member runner() { return member(R, 17, true, false, 35, Map.of(Route.FORWARD, FORWARD)); }
    private static TeamPhasePlan issue(Member... members) {
        return decide(C.toString(), 100, Posture.FREE, false, List.of(members), true).orElseThrow();
    }

    @Test void exactCaptainAndObservedFocusAreRequired() {
        var team = List.of(support(), runner());
        for (String impostor : List.of(R.toString(), L.toString()))
            assertTrue(decide(impostor, 100, Posture.FREE, false, team, true).isEmpty());
        assertTrue(decide(null, 100, Posture.FREE, false, team, true).isEmpty());
        assertTrue(decide(C.toString(), 100, Posture.FREE, false, team, false).isEmpty());
        assertTrue(decide(C.toString(), 100, Posture.WITHDRAWING, false, team, true).isEmpty());
        assertTrue(decide(C.toString(), 100, Posture.FREE, false, List.of(support()), true).isEmpty());
    }

    @Test void uniqueAssignmentsCommitSupportAndProfileBeforeMovement() {
        var plan = issue(runner(), support(), member(L, 0, false, true, 29, Map.of()));
        assertEquals(LIMITED_ADVANCE, plan.phase());
        assertEquals(3, plan.assignments().size());
        assertEquals(SUPPRESS, plan.assignments().get(C.toString()).duty());
        assertEquals(RELOAD, plan.assignments().get(L.toString()).duty());
        assertEquals(1, plan.assignments().values().stream().filter(Assignment::activeFire).count());
        var move = plan.assignments().get(R.toString());
        assertEquals(MOVE, move.duty());
        assertEquals(SPRINT_BOUND, move.profile());
        assertEquals(FORWARD, move.destination().orElseThrow());
    }

    @Test void ageAndNominalOpportunityDoNotInventStalemateOrSuppressionEffect() {
        var rear = new Destination(new Foot(-2, 64, 0), 38, 16, true);
        var decoy = member(R, 20, false, true, 35, Map.of(Route.REAR, rear));
        var ambush = member(C, 25, true, true, 24, Map.of());
        assertEquals(HOLD_FIRE, decide(C.toString(), 100_000, Posture.FREE, false,
                List.of(ambush, decoy), true).orElseThrow().phase());
        assertEquals(HOLD_FIRE, issue(support(), member(R, 20, true, false, 30,
                Map.of(Route.FORWARD, new Destination(FORWARD.feet(), 28, 12, true)))).phase());
        assertEquals(HOLD_FIRE, decide(C.toString(), 100, Posture.DEFENSIVE, false,
                List.of(support(), runner()), true).orElseThrow().phase());
        assertEquals(HOLD_FIRE, decide(C.toString(), 100, Posture.FREE, true,
                List.of(support(), runner()), true).orElseThrow().phase());
    }

    @Test void zeroFireAndCqbNeverIssueAnOrdinaryPlan() {
        var empty = member(R, 0, false, true, 21, Map.of());
        assertTrue(decide(C.toString(), 100, Posture.FREE, false,
                List.of(member(C, 0, false, true, 20, Map.of()), empty), true).isEmpty());
        var close = new Member(R.toString(), Role.RIFLEMAN, 1, runner().gun(),
                new Contact(E.toString(), 2, true, true, true, false, 0), false, 0, Map.of());
        assertTrue(decide(C.toString(), 100, Posture.FREE, false, List.of(support(), close), true).isEmpty());
        assertEquals(HOLD_FIRE, issue(member(C, 5, true, false, 25, Map.of()), runner()).phase());
    }

    @Test void leaseNeverExtendsAndRosterFocusOrIssuerChangeCancels() {
        var plan = issue(support(), runner());
        var team = Set.of(C, R);
        assertFalse(current(plan, 99, C, C, E, E, team));
        assertTrue(current(plan, 100, C, C, E, E, team));
        assertTrue(current(plan, 147, C, C, E, E, team));
        assertFalse(current(plan, 148, C, C, E, E, team));
        assertFalse(current(plan, 104, C, null, E, E, team));
        assertFalse(current(plan, 104, C, R, E, E, team));
        assertFalse(current(plan, 104, C, C, E, L, team));
        assertFalse(current(plan, 104, C, C, E, E, Set.of(C, L)));
    }

    @Test void onlyRealRecentStationarySamePlanSameSectorFireCovers() {
        var plan = issue(support(), runner());
        var gun = plan.assignments().get(C.toString());
        var mover = plan.assignments().get(R.toString());
        for (var outcome : FireControl.Outcome.values())
            assertEquals(Set.of(FireControl.Outcome.SHOT, FireControl.Outcome.LAST_SHOT).contains(outcome), fired(outcome));
        assertTrue(supports(gun, mover, 100, 100L, 108, true));
        assertFalse(supports(gun, mover, 100, 100L, 109, true));
        assertFalse(supports(gun, mover, 100, 99L, 101, true));
        assertFalse(supports(gun, mover, 100, 102L, 101, true));
        assertFalse(supports(gun, mover, 100, null, 102, true));
        assertFalse(supports(gun, mover, 100, 101L, 102, false));
        assertFalse(supports(mover, mover, 100, 101L, 102, true));
        assertFalse(supports(new Assignment(SUPPRESS, STATIONARY, Optional.empty(), "other", 6),
                mover, 100, 101L, 102, true));
    }

    @Test void reloadRequiresEitherCoveredOrderOrExclusiveEmptyRecovery() {
        var reload = new Assignment(RELOAD, STATIONARY, Optional.empty(), "focus", 0);
        var fire = new Assignment(SUPPRESS, STATIONARY, Optional.empty(), "focus", 6);
        assertTrue(reloadAllowed(reload, false, false, true, false, true));
        assertFalse(reloadAllowed(reload, false, true, true, false, false));
        assertFalse(reloadAllowed(fire, false, true, true, false, true));
        assertTrue(reloadAllowed(null, true, true, true, false, false));
        assertFalse(reloadAllowed(null, true, false, true, false, false));
        for (boolean recovering : List.of(true, false)) {
            assertFalse(reloadAllowed(recovering ? null : reload, recovering, true, false, false, true));
            assertFalse(reloadAllowed(recovering ? null : reload, recovering, true, true, true, true));
        }
    }

    @Test void reportIsFocusScopedAndShorterThanDefensiveCoverMemory() {
        var cover = new CoverCoordinator();
        var eye = new com.example.tacztactical.core.cover.CoverTactics.Point(0, 65, 2);
        cover.remember(E, eye, 91);
        assertNull(cover.observed(C, 91, 12));
        assertNull(cover.observed(E, 90, 12));
        assertEquals(eye, cover.observed(E, 103, 12));
        assertNull(cover.observed(E, 104, 12));
        assertTrue(eta(5) <= 48);
        assertTrue(eta(6) > 48);
    }

    @Test void movingContactCannotAuthorizeAnInBandStartOrAnOvershoot() {
        assertTrue(stillForward(BAND, 35, 31, false));
        assertFalse(stillForward(BAND, 30, 28, false));
        assertFalse(stillForward(BAND, 35, 35, false));
        assertTrue(stillForward(BAND, 29, 28, true));
        assertFalse(stillForward(BAND, 22, 19.9, true));
        assertFalse(stillForward(new EngagementBand(9, 17), 24, 11, true));
    }
}
