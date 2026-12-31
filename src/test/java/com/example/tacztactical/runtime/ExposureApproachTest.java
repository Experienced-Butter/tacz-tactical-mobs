package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.tacztactical.runtime.PeekController.Protection.*;
import static com.example.tacztactical.runtime.TeamExposureDirector.approachCheck;
import static org.junit.jupiter.api.Assertions.*;

class ExposureApproachTest {
    private static final Foot WEST = new Foot(25, 62, 59);
    private static final Vec3 START = new Vec3(26.5, 62, 59.5);
    private static final Field CORNER = new Field() {
        public boolean hard(int x, int y, int z) { return x == 26 && z == 58; }
        public boolean walkable(Foot feet) { return true; }
    };

    @Test void clearEndpointAndProtectedStartDoNotGuaranteeAProtectedWalk() {
        // Synthetic corner, with the two real wave-four departure offsets.
        var threats = List.of(new Point(24.5, 63.5, 51.5));
        for (var start : List.of(new Vec3(26.64, 62, 59.68), new Vec3(26.43, 62, 59.47))) {
            assertTrue(PeekController.protectedAt(CORNER, start, Stance.STANDING, threats));
            assertEquals(HEAD_CLEAR, approachCheck(CORNER, start, WEST, threats));
        }
        assertEquals(HEAD_CLEAR, PeekController.protectionCheck(CORNER, CoverField.center(WEST), Stance.STANDING, threats));
    }

    @Test void edgeCoveredButInsideExitCellAlreadyExposed() {
        var threats = List.of(new Point(26.2, 63.5, 51.5));
        assertTrue(PeekController.protectedAt(CORNER, new Vec3(26, 62, 59.5), Stance.STANDING, threats));
        assertEquals(HEAD_CLEAR, approachCheck(CORNER, START, WEST, threats));
    }

    @Test void saferOppositeWindowStillAvailableAndSecondaryThreatStillVetoes() {
        var right = new Point(27.5, 63.5, 51.5);
        var left = new Point(25.5, 63.5, 51.5);
        assertEquals(HEAD_CLEAR, approachCheck(CORNER, START, new Foot(27, 62, 59), List.of(right)));
        assertEquals(COVERED, approachCheck(CORNER, START, WEST, List.of(right)));
        assertEquals(HEAD_CLEAR, PeekController.protectionCheck(CORNER, CoverField.center(WEST), Stance.STANDING, List.of(right)));
        assertEquals(HEAD_CLEAR, approachCheck(CORNER, START, WEST, List.of(right, left)));
    }

    @Test void unknownAlongZAndEmptyReportsNeverPass() {
        Field unknown = new Field() {
            public boolean hard(int x, int y, int z) { return false; }
            public boolean known(int x, int y, int z) { return x != 29; }
            public boolean walkable(Foot feet) { return true; }
        };
        var south = new Foot(26, 62, 60);
        assertEquals(HEAD_UNKNOWN, approachCheck(unknown, START, south, List.of(new Point(35.5, 63.5, 60.5))));
        assertEquals(NO_THREAT, approachCheck(CORNER, START, south, List.of()));
    }
}
