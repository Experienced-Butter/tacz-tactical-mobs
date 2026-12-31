package com.example.tacztactical.core.team;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.example.tacztactical.core.team.RecoveryDetourPolicy.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin.*;
import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryDetourPolicyTest {
    private static final List<Point> ENEMY = List.of(new Point(2.5, 1.62, 24.5));
    private static Foot at(int x, int z) { return new Foot(x, 0, z); }
    private static Destination hide(int eta) { return new Destination(at(4, 0), 30, eta, true); }

    // The gap in the front wall opens the shortest route. A second, staggered wall
    // screens the same gap farther back. This fixture tests geometry, not pathfinding.
    private static final Field STAGGERED = new Field() {
        public boolean hard(int x, int y, int z) {
            return z == 1 && x != 2 || z == -1 && x >= 1 && x <= 3;
        }
        public boolean walkable(Foot f) { return !hard(f.x(), f.y(), f.z()); }
    };

    @Test void sameHardEndpointCanHaveAnOpenShortcutAndAHiddenDetour() {
        var start = at(0, 0);
        var end = at(4, 0);
        assertEquals(CoverTactics.Status.SAFE, CoverTactics.assess(STAGGERED, start, ENEMY).status());
        assertEquals(CoverTactics.Status.SAFE, CoverTactics.assess(STAGGERED, end, ENEMY).status());
        // At exactly 12 blocks from the midpoint the near-threat veto must win, even with safe endpoints.
        assertEquals(Double.POSITIVE_INFINITY, segmentExposure(STAGGERED, start.at(0), end.at(0),
                List.of(new Point(2.5, 1.62, 12.5))));
        double shortcut = segmentExposure(STAGGERED, start.at(0), end.at(0), ENEMY);
        assertTrue(shortcut > 0 && Double.isFinite(shortcut));
        assertFalse(edge(SCREENED, false, shortcut));
        var from = start;
        for (var next : List.of(at(0,-1), at(0,-2), at(1,-2), at(2,-2), at(3,-2), at(4,-2), at(4,-1), end)) {
            assertTrue(STAGGERED.walkable(next));
            double cost = segmentExposure(STAGGERED, from.at(0), next.at(0), ENEMY);
            assertTrue(edge(SCREENED, from.equals(start), cost), next.toString());
            assertEquals(0, cost);
            from = next;
        }
    }

    @Test void unknownNearAndSecondaryThreatsCannotBecomeProtection() {
        var a = at(0, 0).at(0);
        var b = at(0,-1).at(0);
        var unknown = new Field() {
            public boolean hard(int x, int y, int z) { return false; }
            public boolean known(int x, int y, int z) { return z != 1; }
            public boolean walkable(Foot f) { return true; }
        };
        assertEquals(Double.POSITIVE_INFINITY, segmentExposure(unknown, a, b, ENEMY));
        assertEquals(Double.POSITIVE_INFINITY, segmentExposure(STAGGERED, a, b, List.of()));
        assertEquals(Double.POSITIVE_INFINITY, segmentExposure(STAGGERED, a, b, List.of(new Point(.5, 1.62, 0))));
        assertFalse(outsideThreats(new Point(-6, 0, 0), new Point(6, 0, 0), List.of(new Point(0, 1.62, 0))));
        var flank = List.of(ENEMY.getFirst(), new Point(-12, 1.62, .5));
        assertEquals(1, segmentExposure(STAGGERED, a, b, flank), 1e-9);
        assertEquals(CoverTactics.Status.COMPROMISED, CoverTactics.assess(STAGGERED, at(0, 0), flank).status());
    }

    @Test void noEmergencyCrossingAndNoBudgetResetOnOpenDeparture() {
        for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, -.01, 1.001}) {
            assertFalse(edge(EXPOSED, true, invalid));
            assertFalse(accepts(EXPOSED, SEEK_COVER, hide(32), invalid, 32));
        }
        assertFalse(edge(null, true, 0));
        for (var origin : List.of(SAFE, SCREENED)) {
            assertFalse(edge(origin, true, .001));
            assertFalse(edge(origin, false, .001));
            assertFalse(accepts(origin, RELAY, hide(47), .001, 36));
            assertFalse(accepts(origin, RELAY, hide(80), .001, 36));
            assertTrue(accepts(origin, RELAY, hide(80), 0, 36));
        }
        assertTrue(edge(EXPOSED, true, 1));
        assertFalse(edge(EXPOSED, false, .01));
        assertTrue(accepts(EXPOSED, SEEK_COVER, hide(32), 1, 32));
        assertFalse(accepts(EXPOSED, SEEK_COVER, hide(32), .25 + .8, 32));
        assertFalse(accepts(EXPOSED, SEEK_COVER, hide(33), 0, 32));
        assertFalse(accepts(EXPOSED, FORWARD, hide(30), 0, 32));
    }

    @Test void aHiddenRouteStillNeedsHardCoverEtaAndGain() {
        assertFalse(accepts(SAFE, FORWARD, new Destination(at(4, 0), 30, 40, false), 0, 36));
        assertFalse(accepts(SCREENED, FORWARD, hide(81), 0, 36));
        assertFalse(accepts(SAFE, RELAY, hide(65), 0, 31.99));
        assertTrue(accepts(SAFE, RELAY, hide(65), 0, 32));
        assertFalse(accepts(SAFE, REPOSITION, hide(49), 0, 32));
        assertFalse(accepts(SAFE, SEEK_COVER, hide(30), 0, 32));
    }

    @Test void boundedSearchRotatesAcrossAllRejectedCandidates() {
        int offset = 0;
        var checked = new HashSet<Integer>();
        for (int round = 0; round < 3; round++) {
            int probes = 0;
            for (int i = 0; i < 8; i++) if (probe(offset, i)) {
                assertTrue(checked.add(i));
                probes++;
            }
            assertTrue(probes <= 3);
            offset = nextOffset(offset, 8);
        }
        assertEquals(8, checked.size());
        assertEquals(0, offset);
        assertEquals(0, nextOffset(6, 1));
        assertFalse(probe(0, -1));
        assertEquals(32, VISITS);
    }

    @Test void detoursUseTheSameLeaseAndCannotBypassFourStepsOrReadiness() {
        UUID cap = new UUID(1, 1), id = new UUID(1, 2), focus = new UUID(2, 1);
        var gate = new RecoveryManeuverPolicy.Gate(TeamPhasePlanner.Status.NO_ACTIVE_FIRE, cap, focus,
                Set.of(cap, id), false, false, false, false, false, false);
        var book = new RecoveryManeuverPolicy();
        for (int i = 0; i < 5; i++) {
            var m = new Member(id.toString(), Role.SHOTGUNNER, 1,
                    new Gun(new EngagementBand(7, 11), 8, 8, true, false, false, false),
                    new Contact(focus.toString(), 45 - i * 6, false, false, false, false, 0), true, 0, Map.of());
            var dest = new Destination(at((i+1)*6, 0), 39 - i * 6, 63, true);
            long now = i * 50L;
            assertTrue(accepts(SAFE, i == 0 ? FORWARD : RELAY, dest, 0, m.contact().distance()));
            assertFalse(book.grantRoute(gate, m, SAFE, at(i*6, 0), true, dest, 0, 12, now));
            assertEquals(i < 4, book.grantRoute(gate, m, SAFE, at(i*6, 0), false, dest, 0, 12, now));
            if (i == 4) break;
            assertEquals(now + 63, book.active().until());
            assertEquals(0, RecoveryManeuverPolicy.exposureLimit(book.active()));
            book.finish(now + 30, dest.feet(), true);
            assertFalse(book.available(now + 44));
        }
        assertEquals(4, book.chain(focus, id).issued());
        assertNull(book.active());
    }
}
