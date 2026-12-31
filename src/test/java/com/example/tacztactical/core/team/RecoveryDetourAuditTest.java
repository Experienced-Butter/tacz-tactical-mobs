package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.RecoveryDetourPolicy.Failure;
import com.example.tacztactical.core.team.TeamSnapshot.Destination;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryDetourAuditTest {
    private static Destination hide(int eta) {
        return new Destination(new Foot(-22, 62, 59), 30, eta, true);
    }

    @Test void theApproachCanPushAnOtherwiseValidFirstEdgeOverBudget() {
        var audit = new RecoveryProbeAudit();
        var dest = hide(32);
        assertTrue(RecoveryDetourPolicy.accepts(EXPOSED, SEEK_COVER, dest, 1, 31));
        double approach = Math.ulp(1.0), total = 1 + approach;
        assertFalse(RecoveryDetourPolicy.accepts(EXPOSED, SEEK_COVER, dest, total, 31));
        audit.rejectedDetour(5, null, EXPOSED, SEEK_COVER, dest, 32, approach, total);
        assertEquals("5:PRIMARY:EXPOSED:SEEK_COVER:-22,62,59:32/32:" + approach + ":" + total + ":EXPOSURE",
                audit.detourDetails());
    }

    @Test void distinguishLateSpareFromLateAndExposedWithoutChangingDefaultAudit() {
        var audit = new RecoveryProbeAudit();
        audit.overrun(5, SEEK_COVER, 36, 32);
        assertFalse(RecoveryDetourPolicy.accepts(EXPOSED, SEEK_COVER, hide(33), 1, 31));
        audit.rejectedDetour(5, Failure.ETA, EXPOSED, SEEK_COVER, hide(33), 32, 0, 1);
        audit.rejectedDetour(2, Failure.INTERIOR, EXPOSED, SEEK_COVER, hide(34), 32, .25, 1.25);
        assertEquals("5:ETA:EXPOSED:SEEK_COVER:-22,62,59:33/32:0.0:1.0:ETA|"
                + "2:INTERIOR:EXPOSED:SEEK_COVER:-22,62,59:34/32:0.25:1.25:EXPOSURE+ETA", audit.detourDetails());
        assertEquals("5:SEEK_COVER:36:32", audit.closestOverrun());
    }

    @Test void unknownIsNotAClaimOfMeasuredExposure() {
        var audit = new RecoveryProbeAudit();
        audit.rejectedDetour(1, null, SAFE, REPOSITION, hide(48), 48, 0, Double.POSITIVE_INFINITY);
        audit.rejectedDetour(3, null, SCREENED, FORWARD, hide(65), 64, Double.NaN, Double.NaN);
        assertEquals("1:PRIMARY:SAFE:REPOSITION:-22,62,59:48/48:0.0:-:UNKNOWN_OR_NEAR|"
                + "3:PRIMARY:SCREENED:FORWARD:-22,62,59:65/64:-:-:UNKNOWN_OR_NEAR+ETA", audit.detourDetails());
    }

    @Test void useTheActualDetourGateNotTheDefaultSafeAllowance() {
        var audit = new RecoveryProbeAudit();
        assertTrue(RecoveryManeuverPolicy.routeCost(SAFE, REPOSITION, hide(48), .1, 31));
        assertFalse(RecoveryDetourPolicy.accepts(SAFE, REPOSITION, hide(48), .1, 31));
        audit.rejectedDetour(0, null, SAFE, REPOSITION, hide(48), 48, .1, .1);
        assertTrue(audit.detourDetails().endsWith(":EXPOSURE"));
    }

    @Test void unrelatedVetoIsNotBlamedOnExposureOrEta() {
        var audit = new RecoveryProbeAudit();
        var dest = new Destination(new Foot(1, 2, 3), 30, 32, false);
        assertFalse(RecoveryDetourPolicy.accepts(EXPOSED, SEEK_COVER, dest, 0, 31));
        audit.rejectedDetour(1, null, EXPOSED, SEEK_COVER, dest, 32, 0, 0);
        assertTrue(audit.detourDetails().endsWith(":OTHER_RULE"));
    }

    @Test void detailsStayWithinOneSearchAndRemainOneTraceToken() {
        var audit = new RecoveryProbeAudit();
        assertEquals("-", audit.detourDetails());
        for (int i = 0; i < 10; i++) audit.rejectedDetour(i, null, EXPOSED, SEEK_COVER, hide(32), 32, .3, 1.1);
        var details = audit.detourDetails();
        assertEquals(RecoveryDetourPolicy.SEARCHES, details.split("\\|").length);
        assertFalse(details.contains("="));
        assertFalse(details.chars().anyMatch(Character::isWhitespace));
        assertEquals("-", new RecoveryProbeAudit().detourDetails());
    }
}
