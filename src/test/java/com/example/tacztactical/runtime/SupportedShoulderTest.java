package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.team.ExposureOfferPolicy;
import com.example.tacztactical.runtime.PeekController.FiringPoint;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SupportedShoulderTest {
    private static final Foot HIDE = new Foot(0, 64, 0);
    private static final Peek PEEK = new Peek(new Foot(1, 64, 0), Side.LEFT, Stance.STANDING, 1, null);
    private static final Vec3 START = new Vec3(.5, 64, .5), EDGE = new Vec3(1.08, 64, .5);
    private static final List<Point> TARGET = List.of(new Point(1.5, 65.5, 56.5));
    private record Wall(boolean present, boolean known, boolean walkable) implements Field {
        public boolean hard(int x, int y, int z) { return present && z == 1 && x == 0; }
        public boolean known(int x, int y, int z) { return known || z != 4; }
        public boolean walkable(Foot foot) { return walkable || foot.equals(HIDE); }
    }
    private static final Wall WALL = new Wall(true, true, true);

    @Test void supportedLongGunMayStopAtRealShoulderWithoutClaimingNavArrival() {
        assertEquals(PeekController.Protection.HEAD_CLEAR, TeamExposureDirector.approachCheck(WALL, START, PEEK.feet(), TARGET));
        assertFalse(PeekController.arrived(EDGE, PEEK.feet()));
        assertFalse(PeekController.atFiringPoint(WALL, EDGE, PEEK, Role.RIFLEMAN, TARGET));
        assertEquals(FiringPoint.OUT_OF_RANGE, PeekController.shoulder(WALL, EDGE, HIDE, PEEK, TARGET, 52));
        double range = TeamExposureDirector.areaRange(Role.RIFLEMAN, 52);
        assertTrue(TeamExposureDirector.shoulderApproach(WALL, START, HIDE, PEEK, TARGET, range, pos -> true));
        assertEquals(FiringPoint.PASS, PeekController.shoulder(WALL, EDGE, HIDE, PEEK, TARGET, range));
        assertEquals(21, TeamExposureDirector.areaRange(Role.ASSAULTER, 21));
        assertEquals(12, TeamExposureDirector.areaRange(Role.SHOTGUNNER, 12));
    }

    @Test void noCoverNoRouteNoReportOrBlockedLaneCannotAuthorizeDeparture() {
        for (var field : List.of(new Wall(false, true, true), new Wall(true, false, true), new Wall(true, true, false)))
            assertFalse(TeamExposureDirector.shoulderApproach(field, START, HIDE, PEEK, TARGET, 64, p -> true));
        assertFalse(TeamExposureDirector.shoulderApproach(WALL, START, HIDE, PEEK, List.of(), 64, p -> true));
        assertFalse(TeamExposureDirector.shoulderApproach(WALL, START, HIDE, PEEK, TARGET, 64, p -> false));
        assertFalse(TeamExposureDirector.shoulderApproach(WALL, START, HIDE, PEEK, TARGET, 64, p -> p.x < 1.05));
        assertFalse(TeamExposureDirector.shoulderApproach(WALL, START, HIDE, PEEK, TARGET, 52, p -> true));
    }

    @Test void noDiagonalOrMultiStepOrOffAxisAndNoNewThreatExposure() {
        for (var foot : List.of(new Foot(2,64,0), new Foot(1,64,1), new Foot(1,65,0))) {
            Peek other = new Peek(foot, Side.LEFT, Stance.STANDING, 1, null);
            assertEquals(FiringPoint.NOT_ARRIVED, PeekController.shoulder(WALL, EDGE, HIDE, other, TARGET, 64));
        }
        assertEquals(FiringPoint.NOT_ARRIVED, PeekController.shoulder(WALL, START, HIDE, PEEK, TARGET, 64));
        assertEquals(FiringPoint.NOT_ARRIVED, PeekController.shoulder(WALL, EDGE.add(0,0,.25), HIDE, PEEK, TARGET, 64));
        assertEquals(FiringPoint.EXCESS_EXPOSURE, PeekController.shoulder(WALL, EDGE, HIDE, PEEK,
                List.of(TARGET.getFirst(), new Point(8,65,.5)), 64));
        assertEquals(FiringPoint.UNKNOWN_RAY, PeekController.shoulder(new Wall(true,false,true), EDGE, HIDE, PEEK, TARGET,64));
    }

    @Test void freshIndependentSupportAndSuccessOnlyThenReturnToProtectedStart() {
        assertFalse(ExposureOfferPolicy.supports(true, 100, null, 116));
        assertFalse(ExposureOfferPolicy.supports(false, 100, 115L, 116));
        assertFalse(ExposureOfferPolicy.supports(true, 100, 108L, 116));
        for (long now : new long[]{116, 176}) {
            assertTrue(ExposureOfferPolicy.supports(true, now - 16, now - 1, now));
            assertTrue(PeekController.protectedAt(WALL, START, Stance.STANDING, TARGET));
            assertEquals(FiringPoint.PASS, PeekController.shoulder(WALL, EDGE, HIDE, PEEK, TARGET, 64));
            var burst = new TeamExposureDirector.Burst();
            var intent = TeamExposureDirector.Intent.SUPPRESSIVE_ENTRY;
            assertFalse(burst.record(intent, FireControl.Outcome.WAIT, now));
            assertTrue(burst.record(intent, FireControl.Outcome.SHOT, now + 1));
            assertFalse(burst.record(intent, FireControl.Outcome.SHOT, now + 1));
            assertTrue(burst.expired(now, now + 8));
            assertTrue(PeekController.arrived(START, HIDE));
            assertFalse(PeekController.protectedAt(WALL, EDGE, Stance.STANDING, TARGET));
        }
    }
}
