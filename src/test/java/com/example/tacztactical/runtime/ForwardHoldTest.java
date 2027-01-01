package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.VoxelRay;
import com.example.tacztactical.core.team.ShortRangePolicy;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ForwardHoldTest {
    private static final Vec3 SPAWN = new Vec3(10, 56, 53);
    private static final Vec3 RED1 = new Vec3(9.52, 56, 72.70), RED4 = new Vec3(10.50, 56, 74.65);
    private static final Vec3 BLUE = new Vec3(13.49, 57.62, 108.55), RIFLE = new Vec3(27.30, 57.62, 109.48);
    private static final ShortRangeCombat.Contact FIX = new ShortRangeCombat.Contact(BLUE, true, 229, true);

    private static Field wall(int height) {
        return new Field() {
            public boolean hard(int x, int y, int z) { return x >= 7 && x <= 9 && z == 78 && y >= 56 && y < 56 + height; }
            public boolean walkable(Foot f) { return f.y() == 56 && !hard(f.x(), f.y(), f.z()); }
        };
    }

    @Test void r62BothApproachesAcquireDifferentProtectedPostsBeforeCrossingTheWall() {
        var field = wall(2);
        var eye = CoverFront.point(BLUE);
        assertTrue(ForwardHold.forward(SPAWN, RED1, FIX, 229, 12));
        assertTrue(ForwardHold.forward(SPAWN, RED4, FIX, 229, 12));
        var first = CoverSide.foothold(field, CoverFront.point(RED1), eye, f -> true, f -> false);
        assertNotNull(first);
        var second = CoverSide.foothold(field, CoverFront.point(RED4), eye, f -> !first.equals(f), f -> false);
        assertNotNull(second);
        assertNotEquals(first, second);
        for (var post : new Foot[] { first, second }) {
            assertEquals(77, post.z());
            assertTrue(CoverSide.protectedAt(field, post.at(0), eye));
            assertEquals(Sight.BLOCKED, VoxelRay.trace(field, post.at(.68), eye).sight());
            assertFalse(ForwardHold.bounded(new Vec3(11.5, 56, 84.5), CoverField.center(post), BLUE));
            assertFalse(ForwardHold.bounded(new Vec3(10.5, 56, 86.5), CoverField.center(post), BLUE));
            assertTrue(ForwardHold.bounded(RED1, CoverField.center(post), BLUE));
            assertTrue(ForwardHold.bounded(RED4, CoverField.center(post), BLUE));
            assertFalse(FireControl.areaAllowed(Role.ASSAULTER, true, true, CoverField.center(post).distanceTo(BLUE)));
        }
    }

    @Test void inRangeUsesLowWallOrShoulderWithARealMuzzleRayNotAFakeShotThroughTheWall() {
        var near = new Point(13.49, 57.62, 96.5);
        for (int height : new int[] { 1, 2 }) {
            var field = wall(height);
            var post = CoverSide.foothold(field, CoverFront.point(RED4), near, f -> true,
                    f -> VoxelRay.trace(field, f.at(1.62), near).sight() == Sight.CLEAR);
            assertNotNull(post);
            assertTrue(CoverSide.protectedAt(field, post.at(0), near));
            assertEquals(Sight.CLEAR, VoxelRay.trace(field, post.at(1.62), near).sight());
            assertEquals(height == 1 ? 9 : 10, post.x());
            assertTrue(ShortRangePolicy.directional(true, true, 12, 30, 19.5, 27, false));
        }
    }

    @Test void noOpenFieldNoPassedWallNoUnavailableSlotAndNoFalseShoulder() {
        var rear = CoverFront.point(RED4);
        var front = new Point(8.5, 56, 79.5);
        var eye = CoverFront.point(BLUE);
        assertNull(CoverSide.foothold(wall(0), rear, eye, f -> true, f -> true));
        assertNull(CoverSide.foothold(wall(2), front, eye, f -> true, f -> true));
        assertNull(CoverSide.foothold(wall(2), rear, eye, f -> false, f -> true));
        assertNull(CoverSide.foothold(wall(2), rear, eye, f -> f.x() == 10, f -> false));
        assertNull(CoverSide.foothold(wall(2), rear, null, f -> true, f -> true));
    }

    @Test void redAndBlueUseLiveDirectionNotMapCoordinates() {
        var eye = new Point(9, 57.62, 53);
        var goal = CoverSide.foothold(wall(2), new Point(8, 56, 82), eye, f -> true, f -> false);
        assertNotNull(goal);
        assertEquals(79, goal.z());
        assertTrue(CoverSide.protectedAt(wall(2), goal.at(0), eye));
    }

    @Test void noLockNoClueNoStaleReportNoSpawnAndNoCloseDefenceOverride() {
        assertFalse(ForwardHold.forward(SPAWN, RED4, null, 229, 12));
        assertFalse(ForwardHold.forward(SPAWN, RED4, new ShortRangeCombat.Contact(BLUE, false, 229, true), 229, 12));
        assertFalse(ForwardHold.forward(SPAWN, RED4, FIX, 240, 12));
        assertFalse(ForwardHold.forward(SPAWN, RED4, FIX, 228, 12));
        assertFalse(ForwardHold.forward(SPAWN, SPAWN.add(0, 0, 5), FIX, 229, 12));
        assertFalse(ForwardHold.forward(SPAWN, BLUE.add(0, 0, -12), FIX, 229, 12));
        assertFalse(ForwardHold.forward(SPAWN, BLUE.add(0, 0, 20), FIX, 229, 12));
    }

    @Test void twoR62BearingsAreDistinctButDuplicateParallelAndRearReportsAreNot() {
        assertTrue(ForwardHold.separated(RED4, BLUE, RIFLE));
        assertTrue(ForwardHold.separated(RED1, BLUE, RIFLE));
        assertFalse(ForwardHold.separated(RED4, BLUE, BLUE));
        assertFalse(ForwardHold.separated(RED4, BLUE, BLUE.add(1, 0, 0)));
        assertFalse(ForwardHold.separated(RED4, BLUE, SPAWN));
    }

    @Test void sustainRealDangerButReleaseSafeSupportedOrStaggeredBounds() {
        assertTrue(new ForwardHold.Risk(true, true, false, false, false, true).waitForCover(80, 1));
        assertTrue(new ForwardHold.Risk(false, false, true, false, true, true).waitForCover(80, 4));
        assertFalse(new ForwardHold.Risk(false, false, false, false, false, false).waitForCover(0, 4));
        assertFalse(new ForwardHold.Risk(false, true, false, false, true, false).waitForCover(0, 4));
        var coordinated = new ForwardHold.Risk(true, true, false, false, true, true);
        assertTrue(coordinated.waitForCover(19, 1));
        assertFalse(coordinated.waitForCover(20, 1));
        var gap = new ForwardHold.Risk(false, true, false, false, false, true);
        assertTrue(gap.waitForCover(0, 4));
        assertFalse(gap.waitForCover(32, 4));
        assertTrue(gap.waitForCover(32, 1));
        assertFalse(gap.waitForCover(36, 1));
        var isolated = new ForwardHold.Risk(false, true, false, true, false, false);
        assertTrue(isolated.waitForCover(55, 4));
        assertFalse(isolated.waitForCover(56, 4));
        assertEquals(MovementState.RUN, ShortRangePolicy.independentAdvanceGait(false));
    }

    @Test void existingGuardsKeepFormalWoundedAndReloadingGunsOutOfTheLocalRunBranch() {
        for (var role : new Role[] { Role.SHOTGUNNER, Role.ASSAULTER }) {
            assertEquals(ShortRangePolicy.Authority.DEFER, ShortRangePolicy.authority(role, true, true, true, false));
            assertEquals(ShortRangePolicy.Authority.DEFER, ShortRangePolicy.authority(role, false, false, false, false));
        }
        assertEquals(ShortRangePolicy.Authority.DEFER, ShortRangePolicy.authority(Role.RIFLEMAN, true, false, false, false));
        assertFalse(ShortRangePolicy.directional(true, true, 0, 30, 17, 27, false));
        assertFalse(ShortRangePolicy.directional(true, false, 30, 30, 17, 27, false));
        assertFalse(ShortRangePolicy.directional(true, true, 10, 30, 17, 27, false));
    }
}
