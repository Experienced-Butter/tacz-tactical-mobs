package com.example.tacztactical.core.cover;

import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoverSideTest {
    // One solid wall column at (1,56,1); the threat eye is on the +z side.
    private static final Field WALL = new Field() {
        @Override public boolean hard(int x, int y, int z) { return x == 1 && y == 56 && z == 1; }
        @Override public boolean walkable(Foot feet) { return !hard(feet.x(), feet.y(), feet.z()); }
    };
    private static final Point EYE = new Point(1.5, 57, 6);
    private static final Point REAR = new Point(1.5, 56, .5), FRONT = new Point(1.5, 56, 2.5);

    @Test void wallProtectsRearSideButNotTheEnemyFacingFront() {
        assertTrue(CoverSide.protectedAt(WALL, REAR, EYE));
        assertFalse(CoverSide.protectedAt(WALL, FRONT, EYE));
        assertTrue(CoverSide.behind(WALL, REAR, EYE).isEmpty());
        assertFalse(CoverSide.behind(WALL, FRONT, EYE).isEmpty(),
                "the exposed front must report a real hide on the protected side");
    }

    @Test void stationCannotLeaveProtectedSideForExposedFrontButMayReturnToCover() {
        assertFalse(CoverSide.station(WALL, REAR, FRONT, EYE));
        assertTrue(CoverSide.station(WALL, FRONT, REAR, EYE));
        assertTrue(CoverSide.station(WALL, REAR, REAR, EYE));
        assertFalse(CoverSide.station(WALL, FRONT, FRONT, EYE),
                "staying at the exposed face is rejected while a real hide is available");
        assertTrue(CoverSide.station(WALL, FRONT, new Point(8.5, 56, 2.5), EYE),
                "no cover at the goal or current exposed side means ordinary movement remains allowed");
        assertTrue(CoverSide.station(WALL, REAR, new Point(8.5, 56, 2.5), EYE),
                "leaving a rear wall to advance across open ground is not exposed-face camping");
    }
}
