package com.example.tacztactical.core.team;

import com.example.tacztactical.core.MovementThreatPolicy;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryResumptionTest {
    private static final UUID CAP = new UUID(1, 1), ID = new UUID(1, 2), FOCUS = new UUID(2, 1);
    private static final Gate OPEN = new Gate(TeamPhasePlanner.Status.NO_ACTIVE_FIRE, CAP, FOCUS, Set.of(CAP, ID),
            false, false, false, false, false, false);
    private final RecoveryManeuverPolicy book = new RecoveryManeuverPolicy();

    private static Foot at(int x) { return new Foot(x, 64, 0); }
    private static Destination dest(int x, int eta) { return new Destination(at(x), x, eta, true); }
    private static Member sample(double here, boolean hard, double health, UUID sector) {
        return new Member(ID.toString(), Role.SHOTGUNNER, health,
                new Gun(new EngagementBand(7.16, 11), 8, 8, true, false, false, false),
                new Contact(sector.toString(), here, false, false, false, false, 0), hard, 0, Map.of());
    }
    private static boolean grant(RecoveryManeuverPolicy p, int here, Origin origin, int next, int eta, long now) {
        return p.grantRoute(OPEN, sample(here, origin == SAFE, 1, FOCUS), origin, at(here), false,
                dest(next, eta), 0, 20, now);
    }

    @Test void yieldingIsNotArrivalAndCannotSkipFreshSearchGates() {
        assertTrue(grant(book, 43, SAFE, 39, 42, 10));
        assertTrue(book.interrupt(25, "stationary_lane_restored", 0));
        assertNull(book.active());
        assertEquals(new Chain(1, null), book.chain(FOCUS, ID));
        assertTrue(book.retryPending(FOCUS, ID));
        assertFalse(book.retryPending(FOCUS, CAP));
        assertFalse(book.retryPending(CAP, ID));
        assertFalse(grant(book, 41, SAFE, 37, 40, 39));
        assertFalse(grant(book, 41, EXPOSED, 39, 26, 40));
        assertFalse(book.eligibleStep(OPEN, sample(41, true, 1, CAP), SAFE, at(41), false, 40));
        assertFalse(book.eligibleStep(OPEN, sample(41, true, MovementThreatPolicy.LOW_HEALTH, FOCUS), SAFE, at(41), false, 40));
        assertFalse(book.eligibleStep(OPEN, sample(41, true, 1, FOCUS), SAFE, at(41), true, 40));
        var lane = new Gate(OPEN.status(), CAP, FOCUS, OPEN.linked(), false, false, false, false, false, true);
        assertFalse(book.eligibleStep(lane, sample(41, true, 1, FOCUS), SAFE, at(41), false, 40));
        assertFalse(grant(book, 41, SAFE, 41, 40, 40));
        assertTrue(grant(book, 41, SCREENED, 37, 40, 40));
        assertFalse(book.retryPending(FOCUS, ID));
        assertEquals(0, exposureLimit(book.active()));
        assertEquals(Outcome.RUN, book.active().check(41, true, false, true));
        assertEquals(Outcome.RESAMPLE, book.active().check(55, true, true, true));
        book.finish(55, at(37), true);
        assertEquals(new Chain(2, at(37)), book.chain(FOCUS, ID));
        assertFalse(grant(book, 36, SAFE, 33, 40, 70));
        assertFalse(grant(book, 37, SCREENED, 33, 40, 70));
        assertTrue(grant(book, 37, SAFE, 33, 40, 70));
    }

    @Test void repeatedPreemptionStillConsumesAllFourGrants() {
        for (String reason : new String[]{"stationary_lane_restored", "command_preempted", "reservation_lost"}) {
            var p = new RecoveryManeuverPolicy();
            for (int i = 0; i < 4; i++) {
                assertTrue(grant(p, 43, SAFE, 39, 42, i * 20));
                assertEquals(i < 3, p.interrupt(i * 20 + 5, reason, 0));
                assertEquals(new Chain(i + 1, null), p.chain(FOCUS, ID));
            }
            assertFalse(p.retryPending(FOCUS, ID));
            assertFalse(grant(p, 43, SAFE, 37, 60, 10000));
        }
    }

    @Test void aFailedRetryConsumesItsTicketEvenWhenLotsOfTimePasses() {
        for (String reason : new String[]{"unsafe_path", "stalled", "busy_or_pinned", "interrupted", "unknown"}) {
            var p = new RecoveryManeuverPolicy();
            assertTrue(grant(p, 43, SAFE, 39, 42, 10));
            assertTrue(p.interrupt(15, "stationary_lane_restored", 0));
            assertTrue(grant(p, 42, SAFE, 39, 42, 30));
            assertFalse(p.interrupt(35, reason, 0));
            assertFalse(grant(p, 41, SAFE, 36, 50, 5000));
            assertEquals(new Chain(2, null), p.chain(FOCUS, ID));
        }
    }

    @Test void exposureAndInvalidTimeCannotBeReclassifiedAsSafeYields() {
        for (int tick : new int[]{10, 15, 52}) {
            var p = new RecoveryManeuverPolicy();
            assertTrue(grant(p, 43, SAFE, 39, 42, 10));
            assertFalse(p.interrupt(tick, "stationary_lane_restored", tick == 15 ? 1 : 0));
            assertFalse(grant(p, 43, SAFE, 39, 42, 100));
        }
        assertTrue(grant(book, 43, EXPOSED, 41, 30, 10));
        assertFalse(book.interrupt(15, "reservation_lost", 0));
    }

    @Test void shortGunSavesStepsOutsideRangeButCanStillSeekCoverOrCrossTheThreshold() {
        assertFalse(useful(REPOSITION, 43.09, 43.82, 20));
        assertFalse(useful(REPOSITION, 43.14, 43.49, 20));
        assertFalse(useful(RELAY, 43.57, 43.03, 20));
        assertTrue(useful(REPOSITION, 19, 19.5, 20));
        assertTrue(useful(RELAY, 20.8, 20, 20));
        assertTrue(useful(FORWARD, 43, 41.5, 20));
        assertFalse(grant(book, 43, SCREENED, 44, 40, 10));
        assertFalse(grant(book, 43, SAFE, 42, 40, 10));
        assertEquals(0, book.chain(FOCUS, ID).issued());
        assertTrue(grant(book, 43, SAFE, 39, 40, 10));
        assertTrue(grant(new RecoveryManeuverPolicy(), 43, EXPOSED, 44, 28, 10));
        assertFalse(grant(new RecoveryManeuverPolicy(), 16, SAFE, 12, 42, 10));
    }

    @Test void longerPathsNeedRealGainHardCoverZeroExposureAndImmutableDeadline() {
        for (var origin : new Origin[]{SAFE, SCREENED}) for (var purpose : new Purpose[]{FORWARD, RELAY}) {
            assertTrue(routeCost(origin, purpose, dest(35, 65), 0, 43));
            assertTrue(routeCost(origin, purpose, dest(35, 80), 0, 43));
            assertFalse(routeCost(origin, purpose, dest(35, 81), 0, 43));
            assertFalse(routeCost(origin, purpose, dest(35, 80), .001, 43));
            assertFalse(routeCost(origin, purpose, dest(35, 80), Double.POSITIVE_INFINITY, 43));
            assertFalse(routeCost(origin, purpose, dest(35, 80), 0, 36.99));
            assertFalse(routeCost(origin, purpose, new Destination(at(35), 35, 80, false), 0, 43));
        }
        assertFalse(routeCost(SAFE, REPOSITION, dest(35, 65), 0, 43));
        assertFalse(routeCost(EXPOSED, SEEK_COVER, dest(35, 65), 0, 43));
        assertFalse(routeCost(EXPOSED, SEEK_COVER, dest(41, 33), 0, 43));
        assertFalse(routeCost(EXPOSED, SEEK_COVER, dest(41, 32), 1.001, 43));
        assertTrue(routeCost(EXPOSED, SEEK_COVER, dest(41, 32), 1, 43));
        assertEquals(6, exposureTicks(EXPOSED));
        assertTrue(grant(book, 43, SAFE, 35, 80, 10));
        assertEquals(80, repathCeiling(book.active()));
        assertEquals(0, exposureLimit(book.active()));
        assertEquals(Outcome.STOP, book.active().check(90, true, true, true));
        var ordinary = new RecoveryManeuverPolicy();
        assertTrue(grant(ordinary, 43, SAFE, 37, 64, 10));
        assertEquals(64, repathCeiling(ordinary.active()));
        assertTrue(routeCost(SAFE, RELAY, dest(28, 40), 1.28, 30.71));
    }
}
