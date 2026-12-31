package com.example.tacztactical.core.team;

import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static com.example.tacztactical.core.team.ExposureWindowAudit.Finding.*;
import static com.example.tacztactical.core.team.ExposureWindowAudit.inspect;
import static org.junit.jupiter.api.Assertions.*;

class ExposureWindowAuditTest {
    private static final Foot HIDE = new Foot(0, 64, 0);
    private static final Point PRIMARY = new Point(10.5, 65.62, .5);

    private static class Wall implements Field {
        int width, walks;
        Foot gap, unknown, solid;

        public boolean known(int x, int y, int z) { return !new Foot(x, y, z).equals(unknown); }
        public boolean hard(int x, int y, int z) {
            return x == 1 && Math.abs(z) <= width || new Foot(x, y, z).equals(solid);
        }
        public boolean walkable(Foot p) { walks++; return !p.equals(gap); }
    }

    private final Wall field = new Wall();
    private final Assessment hide = CoverTactics.assess(field, HIDE, List.of(PRIMARY));

    @Test void distinguishesAnOccludedStepFromAnOpenPrimaryOnly() {
        assertEquals(Status.SAFE, hide.status());
        assertEquals(PRIMARY_CLEAR, inspect(field, HIDE, hide, Side.RIGHT, PRIMARY));
        field.width = 2;
        for (var side : Side.values()) assertEquals(PRIMARY_BLOCKED, inspect(field, HIDE, hide, side, PRIMARY));
    }

    @Test void unknownOrSolidHeadCellStopsBeforeWalkability() {
        int before = field.walks;
        field.unknown = new Foot(0, 65, -1);
        field.solid = new Foot(0, 65, 1);
        assertEquals(UNKNOWN_CELL, inspect(field, HIDE, hide, Side.LEFT, PRIMARY));
        assertEquals(SOLID_CELL, inspect(field, HIDE, hide, Side.RIGHT, PRIMARY));
        assertEquals(before, field.walks);
    }

    @Test void gapIsNotAnUnknownPrimaryRay() {
        field.gap = new Foot(0, 64, 1);
        field.unknown = new Foot(3, 65, -1);
        assertEquals(NOT_WALKABLE, inspect(field, HIDE, hide, Side.RIGHT, PRIMARY));
        assertEquals(PRIMARY_UNKNOWN, inspect(field, HIDE, hide, Side.LEFT, PRIMARY));
    }

    @Test void compromisedHideCannotBeReportedAsClear() {
        var compromised = new Assessment(Status.COMPROMISED, Reason.EXPOSED, hide.face(), 1);
        assertEquals(HIDE_NOT_SAFE, inspect(field, HIDE, compromised, Side.LEFT, PRIMARY));
        var invalid = new Assessment(Status.INVALID, Reason.NO_FACE, Optional.empty(), -1);
        assertEquals(HIDE_NOT_SAFE, inspect(field, HIDE, invalid, Side.RIGHT, PRIMARY));
    }

    @Test void perpendicularSidesRotateWithTheCoverFaceAtNegativeCoordinates() {
        var origin = new Foot(-23, 62, -11);
        var south = new Assessment(Status.SAFE, Reason.PROTECTED, Optional.of(new Face(0, 1)), -1);
        field.gap = new Foot(-22, 62, -11);
        field.unknown = new Foot(-24, 62, -11);
        assertEquals(NOT_WALKABLE, inspect(field, origin, south, Side.LEFT, PRIMARY));
        assertEquals(UNKNOWN_CELL, inspect(field, origin, south, Side.RIGHT, PRIMARY));
    }
}
