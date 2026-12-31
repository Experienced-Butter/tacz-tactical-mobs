package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.example.tacztactical.core.team.ExposureOfferPolicy.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.*;
import static org.junit.jupiter.api.Assertions.*;

class ExposureOfferPolicyTest {
    private static TeamPhasePlan plan(Phase phase, long start, int lease) {
        var gun = new Assignment(Duty.AIMED_FIRE, Profile.STATIONARY, Optional.empty(), "sector", 1);
        return new TeamPhasePlan(phase, start, lease, 1, Map.of("gun", gun));
    }

    @Test void p0sFirstShotAfterReviewCanReachFinalWindowButLateShotsCannot() {
        for (int first : new int[]{46, 16, 20}) {
            var hold = plan(Phase.HOLD_FIRE, 100, 48);
            var allowed = new ArrayList<Integer>();
            Long shot = null;
            for (int age = 0; age < 48; age++) {
                if (due(hold, 100 + age) && supports(true, 100, shot, 100 + age)) allowed.add(age);
                if (age == first) shot = 100L + age; // shooting follows the review, not vice versa
            }
            assertEquals(first == 16 ? List.of(18) : List.of(), allowed);
        }
    }

    @Test void reviewNeverBorrowsReturnTimeOrRunsOnIssueOrOutsideHold() {
        assertFalse(due(null, 104));
        assertFalse(due(plan(Phase.LIMITED_ADVANCE, 100, 48), 104));
        assertFalse(due(plan(Phase.HOLD_FIRE, 100, 48), 99));
        for (int lease = 1; lease <= 80; lease++) {
            var hold = plan(Phase.HOLD_FIRE, 100, lease);
            int count = 0;
            for (int age = 0; age <= lease + 1; age++) {
                if (!due(hold, 100 + age)) continue;
                assertTrue(age > 0 && lease - age >= 30);
                assertTrue(age % 4 == 0 || lease - age == 30);
                count++;
            }
            assertEquals((Math.max(0, lease - 30) + 3) / 4, count);
        }
    }

    @Test void readyWithoutFixedEvidenceAndOtherCommandsDoNotCount() {
        assertFalse(supports(true, 100, null, 104));
        assertFalse(supports(true, 100, 99L, 104));
        assertFalse(supports(true, 100, 104L, 104));
        assertFalse(supports(true, 100, 105L, 104));
        assertFalse(supports(true, 105, 104L, 104));
        assertTrue(supports(true, 100, 100L, 104));
    }

    @Test void receiptMayNotReplaceALostLanePoseHealthOrAmmoGate() {
        for (int age = 1; age <= 8; age++) assertFalse(supports(false, 100, 100L, 100 + age));
    }

    @Test void launchLeavesOneTickOfExistingReceiptWithoutExtendingItsTtl() {
        assertTrue(supports(true, 100, 100L, 107));
        assertFalse(supports(true, 100, 100L, 108));
        assertFalse(supports(true, 100, 100L, 109));
        assertTrue(supports(true, Long.MAX_VALUE - 10, Long.MAX_VALUE - 1, Long.MAX_VALUE));
    }
}
