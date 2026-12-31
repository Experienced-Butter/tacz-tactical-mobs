package com.example.tacztactical.core.team;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Gate;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryLandingTransferTest {
    private static final UUID CAP = new UUID(0, 1), OTHER = new UUID(0, 2);
    private static final UUID FIRST = new UUID(1, 1), SECOND = new UUID(1, 2);
    private static final Set<UUID> LINKED = Set.of(CAP, OTHER, new UUID(0, 3), new UUID(0, 4), new UUID(0, 5));
    private static final Foot OLD = new Foot(-24, 62, 63), NEW = new Foot(-21, 62, 62), NEXT = new Foot(-18, 62, 61);
    private final RecoveryManeuverPolicy policy = new RecoveryManeuverPolicy();

    private Gate gate(UUID focus) {
        return new Gate(TeamPhasePlanner.Status.NO_ACTIVE_FIRE, CAP, focus, LINKED,
                false, false, false, false, false, false);
    }

    private Member captain(UUID focus, boolean hard) {
        return new Member(CAP.toString(), Role.CAPTAIN, 1,
                new Gun(new EngagementBand(11, 16), 30, 30, true, false, false, false),
                new Contact(focus.toString(), 41, false, false, false, false, 0), hard, 0, Map.of());
    }

    private Destination hide(Foot feet) { return new Destination(feet, 38, 20, true); }

    private void firstLanding() {
        assertTrue(policy.grantRoute(gate(FIRST), captain(FIRST, false), EXPOSED, NEXT, false, hide(OLD), 0, 42, 283));
        policy.finish(289, OLD, true);
        assertEquals(OLD, policy.chain(FIRST, CAP).landed());
    }

    @Test void returningToOldFocusAfterFormalAdvanceStartsFromVerifiedNewCellOnly() {
        firstLanding();
        assertFalse(policy.permitsStart(FIRST, CAP, SAFE, NEW));
        assertEquals(1, policy.transferLanding(CAP, OLD, hide(NEW), NEW));
        assertEquals(0, policy.chain(SECOND, CAP).issued());
        assertEquals(1, policy.chain(FIRST, CAP).issued());
        assertFalse(policy.permitsStart(FIRST, CAP, SAFE, OLD));
        assertFalse(policy.permitsStart(FIRST, CAP, SCREENED, NEW));
        assertFalse(policy.permitsStart(FIRST, CAP, EXPOSED, NEW));
        assertTrue(policy.eligibleStep(gate(FIRST), captain(FIRST, true), SAFE, NEW, false, 1092));
        assertTrue(policy.grantRoute(gate(FIRST), captain(FIRST, true), SAFE, NEW, false, hide(NEXT), 0, 42, 1092));
        assertEquals(2, policy.chain(FIRST, CAP).issued());
        assertNull(policy.chain(FIRST, CAP).landed());
    }

    @Test void wrongMemberDriftUnprotectedOrUnconfirmedArrivalCannotMoveAReceipt() {
        firstLanding();
        assertEquals(0, policy.transferLanding(OTHER, OLD, hide(NEW), NEW));
        assertEquals(0, policy.transferLanding(CAP, NEXT, hide(NEW), NEW));
        assertEquals(0, policy.transferLanding(CAP, OLD, hide(NEW), NEXT));
        assertEquals(0, policy.transferLanding(CAP, OLD, hide(OLD), OLD));
        assertEquals(0, policy.transferLanding(CAP, OLD, new Destination(NEW, 38, 20, false), NEW));
        assertEquals(0, policy.transferLanding(CAP, null, hide(NEW), NEW));
        assertEquals(0, policy.transferLanding(CAP, OLD, hide(NEW), null));
        assertEquals(OLD, policy.chain(FIRST, CAP).landed());
    }

    @Test void noNewReceiptForAnInterruptedOrStillActiveRecovery() {
        firstLanding();
        assertTrue(policy.grantRoute(gate(SECOND), captain(SECOND, true), SAFE, OLD, false, hide(NEW), 0, 42, 400));
        assertEquals(0, policy.transferLanding(CAP, OLD, hide(NEW), NEW));
        assertFalse(policy.interrupt(410, "arrival_unprotected", 1));
        assertEquals(1, policy.transferLanding(CAP, OLD, hide(NEW), NEW));
        assertEquals(1, policy.chain(SECOND, CAP).issued());
        assertNull(policy.chain(SECOND, CAP).landed());
        assertFalse(policy.permitsStart(SECOND, CAP, SAFE, NEW));
        assertFalse(policy.retryPending(SECOND, CAP));
    }

    @Test void transferNeverResetsBackoffOrOpensThePathAndCommandGates() {
        firstLanding();
        assertEquals(1, policy.transferLanding(CAP, OLD, hide(NEW), NEW));
        assertFalse(policy.available(303));
        assertFalse(policy.eligibleStep(gate(FIRST), captain(FIRST, true), SAFE, NEW, true, 304));
        assertFalse(policy.eligibleStep(gate(FIRST), captain(SECOND, true), SAFE, NEW, false, 304));
        assertFalse(policy.grantRoute(gate(FIRST), captain(FIRST, true), SAFE, NEW, false, hide(NEXT), 1.51, 42, 304));
        assertFalse(policy.grantRoute(gate(FIRST), captain(FIRST, true), SAFE, NEW, false,
                new Destination(NEXT, 38, 81, true), 0, 42, 304));
        assertNull(policy.active());
    }

    @Test void repeatedFormalMovesCannotBypassStepCap() {
        firstLanding();
        for (int i = 1; i < RecoveryManeuverPolicy.MAX_STEPS; i++) {
            assertEquals(1, policy.transferLanding(CAP, OLD, hide(NEW), NEW));
            assertEquals(0, policy.transferLanding(CAP, OLD, hide(NEW), NEW));
            long now = 300 + 30L * i;
            assertTrue(policy.grantRoute(gate(FIRST), captain(FIRST, true), SAFE, NEW, false, hide(OLD), 0, 42, now));
            policy.finish(now + 5, OLD, true);
        }
        assertEquals(0, policy.transferLanding(CAP, OLD, hide(NEW), NEW));
        assertEquals(RecoveryManeuverPolicy.MAX_STEPS, policy.chain(FIRST, CAP).issued());
        assertFalse(policy.permitsStart(FIRST, CAP, SAFE, OLD));
        assertFalse(policy.permitsStart(FIRST, CAP, SAFE, NEW));
    }
}
