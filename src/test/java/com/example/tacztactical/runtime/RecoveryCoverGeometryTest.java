package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy.Origin;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.example.tacztactical.runtime.TeamPhaseDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryCoverGeometryTest {
    private static final Vec3 START = new Vec3(.5, 64, .5), END = new Vec3(.5, 64, 1.5);
    private static final Point EAST = new Point(30.5, 65.62, .5);
    private record Wall(boolean known, int firstZ) implements Field {
        public boolean known(int x, int y, int z) { return known; }
        public boolean hard(int x, int y, int z) { return x == 1 && z >= firstZ; }
        public boolean walkable(Foot f) { return true; }
    }

    @Test void exposureIncludesTheDepartureSideOfACornerAndAllThreats() {
        var east = List.of(EAST);
        assertEquals(0, segmentExposure(new Wall(true, 0), START, END, east));
        assertEquals(1, segmentExposure(new Wall(true, 2), START, END, east), 1e-8);
        double partial = segmentExposure(new Wall(true, 1), START, END, east);
        assertTrue(partial > .5 && partial < 1);
        assertEquals(partial, segmentExposure(new Wall(true, 1), END, START, east), 1e-8);
        assertEquals(1, segmentExposure(new Wall(true, 0), START, END,
                List.of(EAST, new Point(-30, 65.62, .5))), 1e-8);
        assertEquals(Double.POSITIVE_INFINITY, segmentExposure(new Wall(false, 0), START, END, east));
    }

    @Test void endpointsAloneDoNotProveTheLegStaysOutsideImmediateThreat() {
        var tangent = List.of(new Point(12.5, 65.62, 1));
        assertTrue(outsideThreats(START, START, tangent));
        assertTrue(outsideThreats(END, END, tangent));
        assertFalse(outsideThreats(START, END, tangent));
        assertFalse(outsideThreats(START, END, List.of()));
        assertEquals(Double.POSITIVE_INFINITY, segmentExposure(new Wall(true, 0), START, END, tangent));
    }

    @Test void sameLineBackstepNeedsBetterSpacingOrAWindowWhileSideStepChangesAngle() {
        var back = START.add(-1, 0, 0);
        assertFalse(alternatePosition(START, back, EAST, 20, false, Origin.SAFE));
        assertTrue(alternatePosition(START, back, EAST, 34, false, Origin.SAFE));
        assertTrue(alternatePosition(START, back, EAST, 20, true, Origin.SAFE));
        assertTrue(alternatePosition(START, back, EAST, 20, false, Origin.SCREENED));
        assertTrue(alternatePosition(START, END, EAST, 20, false, Origin.SAFE));
    }

    @Test void shortPhysicalPathStillNeedsItsOwnSlotAndFixedEta() {
        assertTrue(eta(2.9) <= 32);
        assertTrue(eta(3) > 32);
        assertTrue(eta(5.2) > 48);
        var slots = new CoverOccupancy();
        var team = new UUID(1, 1);
        var mover = new UUID(1, 2);
        var other = new UUID(1, 3);
        var hide = new Foot(0, 64, 1);
        assertTrue(slots.claim(team, other, "east", hide, 0));
        assertFalse(slots.free(team, mover, "east", hide, 1));
        assertFalse(ownsRecovery(slots, team, mover, hide, 1));
        assertTrue(slots.claim(team, mover, "east", hide, CoverOccupancy.TTL));
        assertTrue(ownsRecovery(slots, team, mover, hide, CoverOccupancy.TTL));
    }
}
