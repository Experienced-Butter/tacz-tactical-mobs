package com.example.tacztactical.core.team;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlanner.Status.*;
import static com.example.tacztactical.core.team.TeamReadinessPolicy.candidate;
import static org.junit.jupiter.api.Assertions.*;

class TeamReadinessPolicyTest {
    private static final UUID C = new UUID(0, 1), R = new UUID(0, 2), S = new UUID(0, 3), E = new UUID(0, 4);
    private static final Point AREA = new Point(1, 65, 20);
    private static final Set<UUID> TEAM = Set.of(C, R, S);
    private static final Map<UUID, String> GUNS = Map.of(R, "gun");

    private static Member member(UUID id, int rounds, boolean ready, boolean direct, boolean area) {
        var gun = new Gun(new EngagementBand(20, 30), rounds, 30, ready, false, false, false);
        return new Member(id.toString(), id.equals(C) ? Role.CAPTAIN : Role.MACHINE_GUNNER, 1, gun,
                new Contact(E.toString(), 24, direct, area, false, false, 0), false, 0, Map.of());
    }

    private static TeamSnapshot snapshot(Member mg) {
        return new TeamSnapshot(100, true, Posture.DEFENSIVE, false,
                List.of(member(C, 0, false, false, false), mg), new Window(true, -1, -1, -1, false),
                Optional.empty(), Feint.DISABLED);
    }

    @Test void holdUsesPersonalLineWithoutChangingLegacyPlanOrAreaMinimum() {
        var dual = snapshot(member(R, 6, true, true, true));
        assertEquals(SUPPRESS, TeamPhasePlanner.plan(dual).plan().orElseThrow().assignments().get(R.toString()).duty());
        var hold = TeamPhasePlanner.planDirectHold(dual).plan().orElseThrow();
        assertEquals(AIMED_FIRE, hold.assignments().get(R.toString()).duty());
        assertEquals(1, hold.minimumFire());
        assertEquals(NO_ACTIVE_FIRE, TeamPhasePlanner.planDirectHold(snapshot(member(R, 5, true, false, true))).status());
        assertEquals(SUPPRESS, TeamPhasePlanner.planDirectHold(snapshot(member(R, 6, true, false, true)))
                .plan().orElseThrow().assignments().get(R.toString()).duty());
    }

    @Test void geometryDoesNotMakeAnOfflineGunLive() {
        var one = member(R, 1, false, true, false);
        assertEquals(NO_ACTIVE_FIRE, TeamPhasePlanner.planDirectHold(snapshot(one)).status());
        assertTrue(candidate(one, true, false, 400, 8, 0));
        assertFalse(candidate(one, true, false, 401, 8, 0));
        assertFalse(candidate(one, true, false, 0, 0, 0));
        assertFalse(candidate(one, false, true, 0, 0, 0));
        assertFalse(candidate(one, true, true, 0, 9, 0));
        assertFalse(candidate(member(R, 0, false, true, true), true, true, 0, 0, 0));
        assertFalse(candidate(member(R, 5, false, false, true), true, true, 0, 0, 0));
        assertTrue(candidate(member(R, 6, false, false, true), true, true, 0, 0, 0));
        assertFalse(candidate(member(R, 30, false, false, false), true, true, 0, 0, 0));
    }

    @Test void grantDoesNotSlideOrRenewOnTheSameEvidence() {
        var policy = new TeamReadinessPolicy();
        assertTrue(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, 100, 100));
        var first = policy.order();
        for (long tick = 100; tick < 108; tick++) {
            assertTrue(first.valid(C, E, tick));
            assertFalse(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, tick, tick));
            assertSame(first, policy.order());
        }
        assertFalse(first.valid(C, E, 108));
        assertFalse(first.valid(R, E, 101));
        assertFalse(first.valid(C, R, 101));
        policy.finish(108, false);
        assertFalse(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, 112, 112));
        assertTrue(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, 113, 113));
        policy.finish(121, false);
        assertFalse(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, 126, 126));
        assertNull(policy.order());
        policy.finish(127, true);
        assertTrue(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, 128, 128));
    }

    @Test void physicallyReadyGunnerMayStillNeedAuthorizedPosePreparation() {
        // Live P0B evidence: canFire/ready=true, aiming=false, area=PASS. These were wrongly
        // excluded by an inverted !g.ready() gate, leaving TEAM_PREPARE_GRANT at zero.
        assertTrue(candidate(member(R, 30, true, false, true), true, true, 0, 0, 0));
        assertFalse(candidate(member(R, 30, true, false, true), true, false, 0, 0, 0));
    }

    @Test void refusesMissingAuthorityAndBoundsTeamAndOriginalObservation() {
        var policy = new TeamReadinessPolicy();
        for (var status : TeamPhasePlanner.Status.values()) if (status != NO_ACTIVE_FIRE)
            assertFalse(policy.grant(status, C, E, TEAM, GUNS, AREA, 100, 100));
        assertFalse(policy.grant(NO_ACTIVE_FIRE, E, E, TEAM, GUNS, AREA, 100, 100));
        assertFalse(policy.grant(NO_ACTIVE_FIRE, C, E, Set.of(C), GUNS, AREA, 100, 100));
        assertFalse(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, 101, 100));
        assertFalse(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, GUNS, AREA, 87, 100));
        assertTrue(policy.grant(NO_ACTIVE_FIRE, C, E, TEAM, Map.of(C,"a", R,"b", S,"c", E,"d"), AREA, 88, 100));
        assertEquals(Set.of(C, R), policy.order().guns().keySet());
        assertFalse(policy.order().valid(C, E, 101));
        assertThrows(UnsupportedOperationException.class, () -> policy.order().guns().clear());
    }
}
