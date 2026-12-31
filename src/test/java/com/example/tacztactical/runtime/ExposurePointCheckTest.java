package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.runtime.PeekController.FiringPoint;
import com.example.tacztactical.runtime.PeekController.Protection;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExposurePointCheckTest {
    private static final Vec3 EXIT = new Vec3(.5, 64, .5);
    private static final Peek WINDOW = new Peek(new Foot(0, 64, 0), Side.LEFT, Stance.STANDING, 1, null);
    private static final Point PRIMARY = new Point(8.5, 65.5, .5);
    private static final List<Point> ONE = List.of(PRIMARY);

    private record Lane(boolean wall, boolean known) implements Field {
        @Override public boolean hard(int x, int y, int z) { return wall && x == 3; }
        @Override public boolean known(int x, int y, int z) { return known || x != 3; }
        @Override public boolean walkable(Foot feet) { return true; }
    }

    private static void verify(Field field, Vec3 pos, List<Point> threats, FiringPoint expected, Protection cover) {
        assertEquals(expected, PeekController.firingPointCheck(field, pos, WINDOW, Role.ASSAULTER, threats));
        assertEquals(expected == FiringPoint.PASS, PeekController.atFiringPoint(field, pos, WINDOW, Role.ASSAULTER, threats));
        assertEquals(cover, PeekController.protectionCheck(field, pos, Stance.STANDING, threats));
        assertEquals(cover == Protection.COVERED, PeekController.protectedAt(field, pos, Stance.STANDING, threats));
    }

    @Test void enteringExitCellIsNotArrivalEvenWithAnOpenRay() {
        var open = new Lane(false, true);
        verify(open, EXIT.add(0, 0, .33), ONE, FiringPoint.NOT_ARRIVED, Protection.HEAD_CLEAR);
        verify(open, EXIT.add(0, 0, .31), ONE, FiringPoint.PASS, Protection.HEAD_CLEAR);
    }

    @Test void unknownIsNeitherProtectionNorClearSight() {
        verify(new Lane(true, false), EXIT, ONE, FiringPoint.UNKNOWN_RAY, Protection.HEAD_UNKNOWN);
        verify(new Lane(true, true), EXIT, ONE, FiringPoint.PRIMARY_BLOCKED, Protection.COVERED);
    }

    @Test void secondClearThreatStillExceedsOneThreatBudget() {
        verify(new Lane(false, true), EXIT, List.of(PRIMARY, new Point(.5, 65.5, 8.5)),
                FiringPoint.EXCESS_EXPOSURE, Protection.HEAD_CLEAR);
    }

    @Test void noPrimaryIsNeitherAShotNorCover() {
        verify(new Lane(false, true), EXIT, List.of(), FiringPoint.NO_THREAT, Protection.NO_THREAT);
    }
}
