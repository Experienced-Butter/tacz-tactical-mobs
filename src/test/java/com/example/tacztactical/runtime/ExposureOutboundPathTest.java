package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.runtime.TeamExposureDirector.OutboundPath;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.tacztactical.runtime.PeekController.Protection.*;
import static org.junit.jupiter.api.Assertions.*;

class ExposureOutboundPathTest {
    private static final Foot HIDE = new Foot(26, 62, 59), EXIT = new Foot(25, 62, 59);
    private static final Vec3 CENTER = new Vec3(26.5, 62, 59.5);

    @Test void waveThreeCoordinatesAreShortEvenWithZeroCrossTrackError() {
        // The log rounds X to two decimals: the first actual block was 25, not 26.
        for (var pos : List.of(new Vec3(25.999, 62, 59.62), new Vec3(26.03, 62, 59.59), new Vec3(26.05, 62, 59.60))) {
            var path = OutboundPath.at(HIDE, EXIT, CENTER, pos);
            assertEquals(pos.x, path.axis().x);
            assertEquals(59.5, path.axis().z);
            assertFalse(PeekController.arrived(pos, EXIT));
            assertFalse(PeekController.arrived(path.axis(), EXIT));
        }
    }

    @Test void offCenterDepartureAndDriftAreDifferentForBothAxes() {
        var x = OutboundPath.at(HIDE, EXIT, CENTER.add(0, 0, .2), new Vec3(26, 62.1, 59.7));
        assertEquals(59.6, x.straight().z, 1e-9);
        assertEquals(59.5, x.axis().z);
        assertEquals(62.1, x.straight().y);
        var z = OutboundPath.at(new Foot(-2, 62, -4), new Foot(-2, 62, -3),
                new Vec3(-1.7, 62, -3.5), new Vec3(-1.4, 62.1, -3));
        assertEquals(-1.6, z.straight().x, 1e-9);
        assertEquals(new Vec3(-1.5, 62.1, -3), z.axis());
    }

    @Test void missingStartBackwardMotionAndOvershootNeverExtrapolate() {
        assertNull(OutboundPath.at(HIDE, EXIT, null, CENTER).straight());
        assertNull(OutboundPath.at(HIDE, EXIT, CENTER, CENTER.add(.01, 0, 0)).straight());
        assertNull(OutboundPath.at(HIDE, EXIT, CENTER, CENTER.add(-1.01, 0, 0)).straight());
    }

    @Test void syntheticCornerSeparatesLateralDriftFromEarlyOpeningOnTheAxis() {
        Field corner = new Field() {
            public boolean hard(int x, int y, int z) { return x == 26 && z == 58; }
            public boolean walkable(Foot feet) { return true; }
        };
        var threats = List.of(new Point(24.5, 63.5, 51.5));
        var drift = new Vec3(26.12, 62, 59.8);
        var path = OutboundPath.at(HIDE, EXIT, CENTER, drift);
        assertEquals(COVERED, PeekController.protectionCheck(corner, path.straight(), Stance.STANDING, threats));
        assertEquals(HEAD_CLEAR, PeekController.protectionCheck(corner, drift, Stance.STANDING, threats));
        var later = OutboundPath.at(HIDE, EXIT, CENTER, new Vec3(26.03, 62, 59.59));
        assertEquals(HEAD_CLEAR, PeekController.protectionCheck(corner, later.axis(), Stance.STANDING, threats));
        assertFalse(PeekController.arrived(later.axis(), EXIT));
    }
}
