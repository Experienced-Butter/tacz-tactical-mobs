package com.example.tacztactical.core.team;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static com.example.tacztactical.core.team.ExposureWindowAudit.Finding.*;
import static org.junit.jupiter.api.Assertions.*;

class ExposureWindowEvidenceTest {
    private static final Foot HIDE = new Foot(0, 64, 0);
    private static final Point PRIMARY = new Point(-10.5, 65.6, .5);
    private static final Assessment SAFE = new Assessment(Status.SAFE, Reason.PROTECTED,
            Optional.of(new Face(-1, 0)), -1);

    private static class Wall implements Field {
        int reads;
        @Override public boolean known(int x, int y, int z) { reads++; return true; }
        @Override public boolean walkable(Foot feet) { reads++; return true; }
        @Override public boolean hard(int x, int y, int z) {
            reads++;
            return x == -1 && z >= 0 || x == -3 && z < 0 || x == -4;
        }
    }

    @Test void blockedBothWaysDoesNotImplyTheSameWall() {
        var wall = new Wall();
        var threats = List.of(PRIMARY);
        var actual = CoverTactics.assess(wall, HIDE, threats);
        assertEquals(SAFE, actual);
        assertTrue(CoverTactics.peeks(wall, HIDE, threats, Role.CAPTAIN, false).isEmpty());
        var left = ExposureWindowEvidence.inspect(wall, HIDE, actual, Side.LEFT, PRIMARY);
        var right = ExposureWindowEvidence.inspect(wall, HIDE, actual, Side.RIGHT, PRIMARY);
        assertEquals(new ExposureWindowEvidence(PRIMARY_BLOCKED, "-1,65,1"), left);
        assertEquals(new ExposureWindowEvidence(PRIMARY_BLOCKED, "-3,65,-1"), right);
    }

    @Test void noAdditionalWorldReadsOrRayTraversal() {
        for (var side : Side.values()) {
            var old = new Wall();
            var measured = new Wall();
            assertEquals(ExposureWindowAudit.inspect(old, HIDE, SAFE, side, PRIMARY),
                    ExposureWindowEvidence.inspect(measured, HIDE, SAFE, side, PRIMARY).finding());
            assertEquals(old.reads, measured.reads);
        }
    }

    @Test void hardEndpointDoesNotBecomeAnIntermediateBlocker() {
        var endpoint = new Point(-3.5, 65.6, .5);
        assertEquals(new ExposureWindowEvidence(PRIMARY_UNKNOWN, "-"),
                ExposureWindowEvidence.inspect(new Wall(), HIDE, SAFE, Side.LEFT, endpoint));
    }

    @Test void unknownBeforeTheWallRemainsUnknown() {
        var wall = new Wall() {
            @Override public boolean known(int x, int y, int z) { return x != -2; }
        };
        assertEquals(new ExposureWindowEvidence(PRIMARY_UNKNOWN, "-"),
                ExposureWindowEvidence.inspect(wall, HIDE, SAFE, Side.RIGHT, PRIMARY));
    }

    @Test void solidExitAndClearRayHaveNoBlockerToken() {
        var wall = new Wall() {
            @Override public boolean hard(int x, int y, int z) { return x == 0 && z == 1; }
        };
        assertEquals(new ExposureWindowEvidence(SOLID_CELL, "-"),
                ExposureWindowEvidence.inspect(wall, HIDE, SAFE, Side.LEFT, PRIMARY));
        assertEquals(new ExposureWindowEvidence(PRIMARY_CLEAR, "-"),
                ExposureWindowEvidence.inspect(wall, HIDE, SAFE, Side.RIGHT, PRIMARY));
    }
}
