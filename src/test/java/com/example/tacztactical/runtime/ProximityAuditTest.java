package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.Foot;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static com.example.tacztactical.runtime.CoverConflictDirector.commonObstacle;
import static org.junit.jupiter.api.Assertions.*;

class ProximityAuditTest {
    @Test void actualIntersectionIncludesColumnBesideBothAndOppositeFacesOnly() {
        var a = new Foot(0, 64, 0);
        var b = new Foot(1, 64, 0);
        assertTrue(commonObstacle(a, b, (x,y,z) -> x == 1 && y == 65 && z == 1));
        assertTrue(commonObstacle(a, new Foot(2, 64, 0), (x,y,z) -> x == 1 && y == 64 && z == 0));
        assertFalse(commonObstacle(a, b, (x,y,z) -> x == -1));
        assertFalse(commonObstacle(a, b, (x,y,z) -> y == 63));
        assertFalse(commonObstacle(a, new Foot(3, 64, 0), (x,y,z) -> true));
    }

    @Test void unobservedFarAndNearWithoutCommonHardAreNotRejections() {
        var s = new ProximityAudit.Scan();
        s.distance(Double.NaN, 0);
        assertEquals("UNOBSERVED", s.status("NO_MAP"));
        s.distance(36.94 * 36.94, 0);
        s.distance(4, Math.nextUp(1.0));
        assertEquals("OUTSIDE_ENVELOPE", s.status("NO_CAPTAIN"));
        s.distance(4, -1);
        assertEquals("NO_COMMON_HARD", s.status("OPEN"));
        assertEquals(1, s.near);
    }

    @Test void linkedWitnessIsNotHiddenByACloserUnlinkedPair() {
        var s = new ProximityAudit.Scan();
        var a = new UUID(0, 1);
        var b = new UUID(0, 2);
        var other = new UUID(0, 3);
        s.distance(1, 0);
        s.hard(a, other, 1, 0, false);
        assertEquals("COMMAND_BLOCKED", s.status("WITHDRAW"));
        assertEquals("OUT_OF_COMMAND_RANGE", s.status("OPEN"));
        s.distance(4, 0);
        s.hard(b, other, 4, 0, true);
        assertEquals("LINKED_HARD", s.status("OPEN"));
        assertEquals(b, s.witness);
        assertEquals(2, s.distance);
        assertEquals(2, s.hardPairs);
        assertEquals(1, s.linkedHard);
    }

    @Test void rateLimitPreservesSingleTickTransitionsAndGateChanges() {
        var a = new ProximityAudit();
        assertTrue(a.due(1, "OUTSIDE_ENVELOPE", "OPEN"));
        assertFalse(a.due(100, "OUTSIDE_ENVELOPE", "OPEN"));
        assertTrue(a.due(101, "OUTSIDE_ENVELOPE", "OPEN"));
        assertTrue(a.due(102, "COMMAND_BLOCKED", "WITHDRAW"));
        assertTrue(a.due(103, "COMMAND_BLOCKED", "NO_CAPTAIN"));
        assertTrue(a.due(104, "LINKED_HARD", "OPEN"));
        assertTrue(a.due(105, "OUTSIDE_ENVELOPE", "OPEN"));
    }
}
