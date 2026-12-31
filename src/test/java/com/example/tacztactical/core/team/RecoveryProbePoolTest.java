package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.RecoveryProbeAudit.Fixed;
import com.example.tacztactical.core.team.RecoverySearchWindow.Pool;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.RecoveryManeuverPolicy.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryProbePoolTest {
    private static final Foot START = new Foot(0, 64, 0);
    private static final Foot TAKEN = new Foot(8, 64, -1);

    @Test void twoUnreservedSquadBodiesCannotConsumeBothDistantProbes() {
        var other = new Foot(-8, 64, 0);
        var pool = new Pool(Set.of(START, TAKEN, other));
        assertEquals(Pool.ALLY, pool.ordinal(TAKEN, 69));
        assertEquals(Pool.ALLY, pool.ordinal(other, 70));
        int first = pool.ordinal(new Foot(8, 64, 1), 71);
        int second = pool.ordinal(new Foot(9, 64, 0), 76);
        assertEquals(0, first);
        assertEquals(1, second);
        assertEquals(2, pool.size());
        var window = new RecoverySearchWindow().take(UUID.randomUUID(), UUID.randomUUID(), START, pool.size());
        assertTrue(window.includes(first));
        assertTrue(window.includes(second));
        assertFalse(window.includes(Pool.ALLY));
    }

    @Test void snapshotIsLocalAndOnlyExactFeetMatchEvenAtShortRange() {
        var feet = new HashSet<>(Set.of(TAKEN));
        var current = new Pool(feet);
        feet.clear();
        assertEquals(Pool.ALLY, current.ordinal(new Foot(8, 64, -1), 32));
        assertEquals(Pool.ORDINARY, current.ordinal(new Foot(8, 65, -1), 64));
        assertEquals(Pool.ORDINARY, current.ordinal(new Foot(8, 64, -2), 64));
        assertEquals(0, current.size());
        var next = new Pool(feet);
        assertEquals(0, next.ordinal(TAKEN, 65));
        assertEquals(1, next.size());
    }

    @Test void denseOrdinalsRotateRemainingFreeHidesWithoutExpandingTheBudget() {
        var cursors = new RecoverySearchWindow();
        var mover = UUID.randomUUID();
        var target = UUID.randomUUID();
        var seen = new HashSet<Integer>();
        for (int round = 0; round < 3; round++) {
            var pool = new Pool(Set.of(TAKEN));
            for (int i = -2; i <= 3; i++) {
                int ordinal = pool.ordinal(new Foot(8, 64, i), 74);
                if (i == -1) assertEquals(Pool.ALLY, ordinal);
                else assertEquals(i == -2 ? 0 : i + 1, ordinal);
            }
            assertEquals(5, pool.size());
            var window = cursors.take(mover, target, START, pool.size());
            int checks = 0;
            for (int i = 0; i < pool.size(); i++) if (window.includes(i)) {
                seen.add(i);
                checks++;
            }
            assertEquals(2, checks);
        }
        assertEquals(Set.of(0, 1, 2, 3, 4), seen);
    }

    @Test void fixedBreakdownIsStableAndAccountsForEveryFixedFailureOnce() {
        var audit = new RecoveryProbeAudit();
        assertEquals("-", audit.fixedReasons());
        assertEquals(0, audit.fixedTotal());
        for (var reason : Fixed.values()) audit.reject(reason);
        audit.reject(Fixed.COLLISION);
        assertEquals(9, audit.fixedTotal());
        assertEquals("COVER:1|RESERVATION:1|HEIGHT:1|COLLISION:2|ALLY:1|START_NODE:1|END_NODE:1|THREAT:1",
                audit.fixedReasons());
        assertEquals("-", new RecoveryProbeAudit().fixedReasons());
    }

    @Test void closestMeasuredMissUsesExcessNotShortestEtaAndDoesNotInventMissingSamples() {
        var audit = new RecoveryProbeAudit();
        audit.overrun(2, SEEK_COVER, 32, 32);
        audit.overrun(3, RELAY, 76, 80);
        audit.overrun(0, FORWARD, Integer.MAX_VALUE, 64);
        assertEquals("-", audit.closestOverrun());
        audit.overrun(6, SEEK_COVER, 37, 32);
        assertEquals("6:SEEK_COVER:37:32", audit.closestOverrun());
        audit.overrun(1, RELAY, 81, 80);
        audit.overrun(2, FORWARD, 65, 64);
        assertEquals("1:RELAY:81:80", audit.closestOverrun());
        assertEquals(0, audit.fixedTotal());
    }
}
