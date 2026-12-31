package com.example.tacztactical.core.team;

import com.example.tacztactical.core.team.TeamPhasePlan.Assignment;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.TeamPhaseValidity.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TeamPhaseValidityTest {
    private static final UUID CAP = new UUID(0, 1), MEMBER = new UUID(0, 2), OTHER = new UUID(0, 3);
    private static final UUID TARGET = new UUID(0, 4);
    private static final Set<UUID> TEAM = Set.of(CAP, MEMBER);
    private static final TeamPhasePlan HOLD = hold(118804, 48);

    private static TeamPhasePlan hold(long issued, int ticks) {
        var fire = new Assignment(TeamPhasePlan.Duty.AIMED_FIRE, TeamPhasePlan.Profile.STATIONARY,
                Optional.empty(), TARGET.toString(), 1);
        var watch = new Assignment(TeamPhasePlan.Duty.OVERWATCH, TeamPhasePlan.Profile.STATIONARY,
                Optional.empty(), TARGET.toString(), 0);
        return new TeamPhasePlan(TeamPhasePlan.Phase.HOLD_FIRE, issued, ticks, 1,
                Map.of(CAP.toString(), fire, MEMBER.toString(), watch));
    }

    @Test void returnBorrowsOnlyTheEightRemainingTicksOfTheRecordedHold() {
        assertEquals(PLAN_MISSING, check(null, 118804, CAP, CAP, TARGET, TARGET, TEAM));
        assertEquals(PLAN_NOT_STARTED, check(HOLD, 118803, CAP, CAP, TARGET, TARGET, TEAM));
        assertEquals(CURRENT, check(HOLD, 118804, CAP, CAP, TARGET, TARGET, TEAM));
        for (long tick = 118844; tick < 118852; tick++) {
            assertEquals(CURRENT, check(HOLD, tick, CAP, CAP, TARGET, TARGET, TEAM));
        }
        assertEquals(PLAN_EXPIRED, check(HOLD, 118852, CAP, CAP, TARGET, TARGET, TEAM));
        assertEquals(PLAN_EXPIRED, check(HOLD, 118853, CAP, CAP, TARGET, TARGET, TEAM));
    }

    @Test void reissueKeepsOriginalDeadlineAndExpiryTakesPrecedence() {
        var reissue = hold(118822, 30);
        assertEquals(CURRENT, check(reissue, 118851, CAP, CAP, TARGET, TARGET, TEAM));
        assertEquals(PLAN_EXPIRED, check(reissue, 118852, CAP, CAP, TARGET, TARGET, TEAM));
        assertEquals(PLAN_EXPIRED, check(reissue, 118852, CAP, OTHER, TARGET, OTHER, Set.of()));
    }

    @Test void commandAndFocusMustStayPresentAndIdentical() {
        assertEquals(ISSUER_MISSING, check(HOLD, 118844, null, CAP, TARGET, TARGET, TEAM));
        assertEquals(CAPTAIN_LOST, check(HOLD, 118844, CAP, null, TARGET, TARGET, TEAM));
        assertEquals(CAPTAIN_CHANGED, check(HOLD, 118844, CAP, MEMBER, TARGET, TARGET, TEAM));
        assertEquals(FOCUS_LOST, check(HOLD, 118844, CAP, CAP, null, TARGET, TEAM));
        assertEquals(FOCUS_LOST, check(HOLD, 118844, CAP, CAP, TARGET, null, TEAM));
        assertEquals(FOCUS_CHANGED, check(HOLD, 118844, CAP, CAP, TARGET, OTHER, TEAM));
    }

    @Test void linkedRosterMustIncludeIssuerAndMatchEveryAssignmentEvenAtSameSize() {
        assertEquals(ISSUER_UNLINKED, check(HOLD, 118844, CAP, CAP, TARGET, TARGET, Set.of(MEMBER)));
        assertEquals(ROSTER_CHANGED, check(HOLD, 118844, CAP, CAP, TARGET, TARGET, Set.of(CAP)));
        assertEquals(ROSTER_CHANGED, check(HOLD, 118844, CAP, CAP, TARGET, TARGET, Set.of(CAP, OTHER)));
        assertEquals(ROSTER_CHANGED, check(HOLD, 118844, CAP, CAP, TARGET, TARGET, Set.of(CAP, MEMBER, OTHER)));
    }
}
