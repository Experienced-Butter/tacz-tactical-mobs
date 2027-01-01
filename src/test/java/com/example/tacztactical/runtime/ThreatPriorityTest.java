package com.example.tacztactical.runtime;

import com.example.tacztactical.runtime.ThreatPriority.Contact;
import com.example.tacztactical.runtime.ThreatPriority.Sample;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ThreatPriorityTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final Sample FAR = new Sample(40, 100);

    private static Contact enemy(UUID id, double distance, double previous) {
        return new Contact(id, new Sample(distance, 100), new Sample(previous, 94), true);
    }

    private static UUID pick(Sample focus, Contact... contacts) {
        return ThreatPriority.choose(100, 52, focus, null, -1, List.of(contacts));
    }

    @Test void immediateOrConfirmedNearOverridesFarButOneDistantFrameDoesNot() {
        assertEquals(A, pick(FAR, new Contact(A, new Sample(12, 100), null, true)));
        assertEquals(A, pick(FAR, enemy(A, 19, 19)));
        assertNull(pick(FAR, new Contact(A, new Sample(19, 100), null, true)));
        assertNull(pick(FAR, enemy(A, 30, 34)));
    }

    @Test void measuredClosingRaisesPriorityOnlyWithRecentHistory() {
        assertEquals(A, pick(FAR, enemy(A, 24, 25)));
        assertNull(pick(FAR, enemy(A, 24, 23)));
        assertNull(pick(FAR, new Contact(A, new Sample(24, 100), new Sample(26, 87), true)));
        assertNull(pick(FAR, new Contact(A, new Sample(24, 100), new Sample(26, 101), true)));
        assertEquals(B, pick(FAR, enemy(A, 16, 16), enemy(B, 17, 19)));
    }

    @Test void staleOrFutureTeamReportCannotPreserveFarLockOrAuthoriseDirectFire() {
        var close = enemy(A, 9, 10);
        assertNull(pick(new Sample(8, 88), close));
        assertNull(pick(new Sample(10, 100), close));
        assertEquals(A, pick(new Sample(8, 87), close));
        assertEquals(A, pick(new Sample(8, 101), close));
        assertNull(pick(FAR, new Contact(A, null, new Sample(5, 98), true)));
        assertNull(pick(FAR, new Contact(A, new Sample(5, 99), null, true)));
    }

    @Test void rangeOrBlockedLaneVetoEvenInsideDanger() {
        var blocked = new Contact(A, new Sample(4, 100), null, false);
        assertNull(pick(FAR, blocked));
        assertEquals(B, pick(FAR, blocked, enemy(B, 10, 11)));
        assertNull(ThreatPriority.choose(100, 12, FAR, A, 95, List.of(enemy(A, 12.1, 13))));
        assertNull(ThreatPriority.choose(100, 52, FAR, A, 95, List.of(blocked)));
    }

    @Test void holdThenRequireMaterialImprovementAndAllowPointBlankEmergency() {
        var held = enemy(A, 16, 17);
        var nearer = enemy(B, 10, 10);
        assertEquals(A, ThreatPriority.choose(100, 52, FAR, A, 85, List.of(held, nearer)));
        assertEquals(B, ThreatPriority.choose(100, 52, FAR, A, 84, List.of(held, nearer)));
        assertEquals(A, ThreatPriority.choose(100, 52, FAR, A, 50, List.of(held, enemy(B, 14, 15))));
        assertEquals(B, ThreatPriority.choose(100, 52, FAR, A, 99, List.of(held, enemy(B, 6, 6))));
    }

    @Test void releaseOnDeathLostSightRetreatOrCloserFocus() {
        assertNull(ThreatPriority.choose(100, 52, FAR, A, 98, List.of()));
        assertNull(ThreatPriority.choose(100, 52, FAR, A, 98, List.of(enemy(A, 26.1, 24))));
        assertEquals(A, ThreatPriority.choose(100, 52, FAR, A, 98, List.of(enemy(A, 25, 24))));
        assertNull(ThreatPriority.choose(100, 52, new Sample(7, 100), A, 98, List.of(enemy(A, 14, 12))));
    }

    @Test void equalDistancesAreStableAcrossRosterOrderAndAnInvalidFrameCannotWin() {
        assertEquals(A, pick(FAR, enemy(B, 11, 11), enemy(A, 11, 11)));
        assertEquals(A, pick(FAR, enemy(A, 11, 11), enemy(B, 11, 11)));
        assertNull(pick(FAR, enemy(A, Double.NaN, 12), enemy(B, 0, 7)));
        assertNull(pick(new Sample(11, 100), enemy(A, 11, 12)));
    }

    @Test void pointBlankFirstFrameStillRequiresRealSeparationAndACurrentSafeLane() {
        var first = new Contact(A, new Sample(2, 100), null, true);
        assertEquals(A, pick(new Sample(6, 100), first));
        assertNull(pick(new Sample(3.99, 100), first));
        assertNull(pick(new Sample(2, 100), first));
        assertNull(pick(new Sample(1, 100), first));
        assertNull(pick(FAR, new Contact(A, first.sight(), null, false)));
        assertNull(pick(FAR, new Contact(A, new Sample(2, 99), new Sample(5, 95), true)));
    }

    @Test void fortyTicksOfCrowdedRerankingDoNotStealALiveAimButABlockerDoes() {
        for (int tick = 100; tick < 140; tick++) {
            var contacts = new java.util.ArrayList<Contact>();
            for (int i = 2; i <= 16; i++) {
                contacts.add(new Contact(new UUID(0, i), new Sample(8 + (tick + i) % 4, tick), null, true));
            }
            contacts.add(new Contact(A, new Sample(11, tick), null, true));
            java.util.Collections.rotate(contacts, tick % 16);
            assertEquals(A, ThreatPriority.choose(tick, 52, new Sample(40, tick), A, 100, contacts));
        }
        var blocked = new Contact(A, new Sample(11, 140), new Sample(12, 136), false);
        var clear = new Contact(B, new Sample(12, 140), null, true);
        assertEquals(B, ThreatPriority.choose(140, 52, new Sample(40, 140), A, 100, List.of(blocked, clear)));
    }
}
