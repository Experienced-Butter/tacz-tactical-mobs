package com.example.tacztactical.core.team;

import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.*;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static com.example.tacztactical.core.team.TeamPhasePlanner.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryCoverFallbackTest {
    private static final UUID CAP = new UUID(1, 1), ID = new UUID(1, 2), TARGET = new UUID(2, 1);
    private static final EngagementBand BAND = new EngagementBand(30, 40);
    private static final Foot HIDE = new Foot(1, 64, 1);
    private static final Destination SIDE = new Destination(HIDE, 26.25, 32, true);
    private final RecoveryManeuverPolicy policy = new RecoveryManeuverPolicy();

    private static Gate gate(int block) {
        return new Gate(block == 7 ? PLANNED : NO_ACTIVE_FIRE, CAP, TARGET, Set.of(CAP, ID),
                block == 1, block == 2, block == 3, block == 4, block == 5, block == 6);
    }

    private static Member sample(boolean hard, int block) {
        var gun = new Gun(BAND, block == 1 ? 0 : 30, 30, block != 2, false, block == 3, false);
        var contact = new Contact(TARGET.toString(), 26, block == 4, block == 5, false,
                block == 6, block == 7 ? MovementThreatPolicy.NEAR_MISS_RUN_THRESHOLD : 0);
        return new Member(ID.toString(), Role.MACHINE_GUNNER, block == 8 ? MovementThreatPolicy.LOW_HEALTH : 1,
                gun, contact, hard, 0, Map.of());
    }

    @Test void insideIdealCanChangeFiringPositionWithoutAuthorizingACharge() {
        var mg = sample(true, 0);
        assertFalse(policy.grant(gate(0), mg, SAFE, false, SIDE, 0, 1));
        assertEquals(Purpose.REPOSITION, purpose(SAFE, BAND, 26, 26.25));
        assertEquals(Purpose.FORWARD, purpose(SCREENED, BAND, 36, 33));
        assertNull(purpose(SAFE, BAND, 26, 25.49));
        assertNull(purpose(SAFE, BAND, 26, 28.01));
        assertNull(purpose(SAFE, BAND, 35, 29.9));
        assertTrue(policy.grantCover(gate(0), mg, SAFE, false, SIDE, 1.5, 1));
        assertFalse(policy.active().destination().reliefWindow());
        assertFalse(mg.contact().aimedLane() || mg.contact().suppressionLane());
    }

    @Test void emergencyKeepsItsRealOriginAndRequiresPhysicalArrivalAndProtection() {
        var m = sample(false, 0);
        assertFalse(policy.grant(gate(0), m, EXPOSED, false, SIDE, 0, 1));
        assertFalse(policy.eligibleForCover(gate(0), m, SAFE, false, 1));
        assertFalse(policy.eligibleForCover(gate(0), sample(true, 0), EXPOSED, false, 1));
        assertEquals(Purpose.SEEK_COVER, purpose(EXPOSED, BAND, 34, 32));
        assertTrue(policy.grantCover(gate(0), m, EXPOSED, false, SIDE, 1, 1));
        var lease = policy.active();
        assertEquals(EXPOSED, lease.origin());
        assertEquals(33, lease.until());
        assertEquals(Outcome.RUN, lease.check(5, true, false, true));
        assertEquals(Outcome.STOP, lease.check(6, true, true, false));
        assertEquals(Outcome.RESAMPLE, lease.check(7, true, true, true));
        assertEquals(Outcome.STOP, lease.check(33, true, true, true));
    }

    @Test void pressureMissingGunAndOtherCommandOwnersStayClosed() {
        for (int i = 1; i <= 8; i++) assertFalse(policy.grantCover(gate(0), sample(false, i), EXPOSED, false, SIDE, 0, 10));
        for (int i = 1; i <= 7; i++) assertFalse(policy.grantCover(gate(i), sample(false, 0), EXPOSED, false, SIDE, 0, 10));
        assertFalse(policy.grantCover(gate(0), sample(false, 0), EXPOSED, true, SIDE, 0, 10));
        assertNull(policy.active());
    }

    @Test void emergencyBudgetsDoNotLeakIntoScreenedOrProtectedLegs() {
        var m = sample(false, 0);
        assertEquals(6, exposureTicks(EXPOSED));
        assertEquals(0, exposureTicks(SCREENED));
        assertEquals(8, exposureTicks(SAFE));
        for (double cost : new double[]{-1, 1.001, Double.POSITIVE_INFINITY, Double.NaN})
            assertFalse(coverDestination(m, EXPOSED, SIDE, cost));
        assertFalse(coverDestination(m, SCREENED, SIDE, .001));
        assertTrue(coverDestination(m, SCREENED, SIDE, 0));
        assertFalse(coverDestination(m, EXPOSED, new Destination(HIDE, 26, 33, true), 0));
        assertFalse(coverDestination(m, EXPOSED, new Destination(HIDE, 26, 32, false, true), 0));
        assertNull(purpose(EXPOSED, BAND, 12, 13));
        assertNull(purpose(EXPOSED, BAND, 12.2, 12));
    }

    @Test void switchingOriginDoesNotResetBackoffOrTheTwoAttemptBudget() {
        assertTrue(policy.grantCover(gate(0), sample(false, 0), EXPOSED, false, SIDE, 0, 10));
        assertFalse(policy.grantCover(gate(0), sample(true, 0), SAFE, false, SIDE, 0, 11));
        policy.finish(20);
        assertFalse(policy.grantCover(gate(0), sample(true, 0), SAFE, false, SIDE, 0, 34));
        assertTrue(policy.grantCover(gate(0), sample(true, 0), SAFE, false, SIDE, 0, 35));
        policy.finish(50);
        assertFalse(policy.grantCover(gate(0), sample(false, 0), EXPOSED, false, SIDE, 0, 100));
    }
}
