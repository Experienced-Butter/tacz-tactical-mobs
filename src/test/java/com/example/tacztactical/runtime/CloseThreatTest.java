package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CloseThreatTest {
    private static final UUID FAR = new UUID(1, 2), NEAR = new UUID(1, 3);

    @Test void verifiedCloseSightIsPrivateEvenWhileTeamIsUnderPressure() {
        assertEquals(CloseThreat.Response.PRIVATE, CloseThreat.response(true, 100, 180, true));
        assertEquals(CloseThreat.Response.BLOCKED, CloseThreat.response(false, 100, 180, false));
        assertEquals(CloseThreat.Response.BLOCKED, CloseThreat.response(false, 100, 80, true));
        assertEquals(CloseThreat.Response.NORMAL, CloseThreat.response(false, 100, 80, false));
    }

    @Test void clearlyCloserSafeContactOutranksDistantFocusOnlyWithFreshEligibility() {
        var focus = new ThreatPriority.Sample(45, 100);
        var near = new ThreatPriority.Contact(NEAR, new ThreatPriority.Sample(19.5, 100), null, true);
        assertTrue(CloseThreat.outranks(100, 46, focus, near));
        assertFalse(CloseThreat.outranks(100, 18, focus, near));
        assertFalse(CloseThreat.outranks(100, 46, new ThreatPriority.Sample(20.9, 100), near));
        assertFalse(CloseThreat.outranks(100, 46, focus,
                new ThreatPriority.Contact(NEAR, new ThreatPriority.Sample(19.5, 100), null, false)));
        assertFalse(CloseThreat.outranks(100, 46, focus,
                new ThreatPriority.Contact(NEAR, new ThreatPriority.Sample(19.5, 100, true), null, true)));
    }

    @Test void lockMatchesOnlySameTickSameEnemyAndFocus() {
        var lock = new CloseThreat.Lock(NEAR, FAR, 100);
        assertTrue(lock.matches(NEAR, FAR, 100));
        assertFalse(lock.matches(NEAR, FAR, 101));
        assertFalse(lock.matches(NEAR, new UUID(1, 4), 100));
        assertFalse(lock.matches(NEAR, NEAR, 100));
        assertTrue(CloseThreat.idle(false, true, null));
        assertFalse(CloseThreat.idle(true, false, null));
        assertFalse(CloseThreat.idle(true, true, null));
    }
}
