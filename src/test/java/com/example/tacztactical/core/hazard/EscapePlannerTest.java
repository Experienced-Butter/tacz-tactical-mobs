package com.example.tacztactical.core.hazard;

import com.example.tacztactical.core.hazard.Hazard.Point;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.tacztactical.core.hazard.Hazard.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class EscapePlannerTest {
    private static final Point HERE = new Point(0, 64, 0);

    private static Hazard charge(double x, double z) { return new Hazard(PRIMED_TNT, new Point(x, 64, z), 60); }

    @Test void blastBoundaryUsesThreeDimensionsAndIgnoresUnlitCarts() {
        assertTrue(charge(12, 0).threat(HERE) > 0);
        assertEquals(0, charge(12.01, 0).threat(HERE));
        assertEquals(0, charge(12, 0).threat(new Point(0, 65, 0)));
        assertTrue(EscapePlanner.primary(HERE, List.of(new Hazard(PRIMED_MINECART, HERE, -1))).isEmpty());
        assertTrue(new Hazard(PRIMED_MINECART, HERE, 0).threat(HERE) > 0);
    }

    @Test void imminentBlastOutranksHotGroundAndLongerFuse() {
        var now = new Hazard(PRIMED_MINECART, new Point(12, 64, 0), 0);
        var hot = new Hazard(LAVA, HERE, -1);
        assertSame(now, EscapePlanner.primary(HERE, List.of(hot, charge(-12, 0), now)).orElseThrow());
        assertTrue(charge(1, 0).threat(HERE) > charge(10, 0).threat(HERE));
    }

    @Test void distantFlamesDoNotCausePanicButStandingOnMagmaDoes() {
        assertTrue(EscapePlanner.primary(HERE, List.of(new Hazard(FIRE, new Point(2.1, 64, 0), -1),
                new Hazard(LAVA, new Point(3.1, 64, 0), -1))).isEmpty());
        assertTrue(new Hazard(MAGMA, new Point(0, 63.5, 0), -1).threat(HERE) > 0);
        assertTrue(new Hazard(FIRE, HERE, -1).threat(HERE) > 0);
    }

    @Test void nearChargeRequiresLongRingButDistantOnePrefersShortRing() {
        for (int d : new int[]{1, 6}) {
            var tnt = charge(d, 0);
            var goal = EscapePlanner.candidates(HERE, List.of(tnt), tnt, 0).getFirst();
            assertEquals(d == 1 ? -12 : -8, goal.x(), 1e-6);
            assertEquals(0, goal.z(), 1e-6);
            assertTrue(goal.distance(tnt.at()) > 12);
        }
    }

    @Test void equalOpposingChargesAllowPerpendicularEscape() {
        var threats = List.of(charge(-3, 0), charge(3, 0));
        var goal = EscapePlanner.candidates(HERE, threats, threats.getFirst(), Math.PI / 2).getFirst();
        assertEquals(0, goal.x(), 1e-6);
        assertTrue(goal.z() > 0);
        for (Hazard h : threats) assertTrue(goal.distance(h.at()) > 12);
    }

    @Test void twoPerpendicularThreatsPushDiagonally() {
        double angle = EscapePlanner.direction(HERE, List.of(charge(-3, 0), charge(0, -3)), -1);
        assertEquals(Math.PI / 4, angle, 1e-6);
    }

    @Test void rejectSecondBlastZoneAndApproachingPathNodeEvenIfExitIsFarAway() {
        var threats = List.of(charge(2, 0), charge(-15, 0));
        assertFalse(EscapePlanner.safeStep(HERE, new Point(1, 64, 0), threats));
        assertFalse(EscapePlanner.safeStep(HERE, new Point(-4, 64, 0), threats));
        assertTrue(EscapePlanner.safeStep(HERE, new Point(0, 64, 4), threats));
        assertFalse(EscapePlanner.improves(HERE, new Point(-12, 64, 0), threats.getFirst(), threats));
    }

    @Test void neverChooseHotExitAndAllowTerrainToFilterPreferredSide() {
        var tnt = charge(4, 0);
        var threats = List.of(tnt, new Hazard(LAVA, new Point(-8, 64, 0), -1));
        assertFalse(EscapePlanner.improves(HERE, new Point(-8, 64, 0), tnt, threats));
        var choices = EscapePlanner.candidates(HERE, threats, tnt, 0);
        assertTrue(choices.size() <= 24);
        var alternate = choices.stream().filter(pt -> pt.x() >= -1 && pt.z() > 0).findFirst().orElseThrow();
        assertTrue(alternate.distance(tnt.at()) > HERE.distance(tnt.at()));
    }

    @Test void standingOnFireUsesPreferredDirectionInsteadOfNormalizingZero() {
        var fire = new Hazard(FIRE, HERE, -1);
        Point goal = EscapePlanner.candidates(HERE, List.of(fire), fire, Math.PI).getFirst();
        assertEquals(-4, goal.x(), 1e-6);
        assertEquals(0, goal.z(), 1e-6);
    }
}
