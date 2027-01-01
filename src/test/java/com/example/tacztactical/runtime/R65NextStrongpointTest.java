package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.cover.CoverSide;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class R65NextStrongpointTest {
    private static final UUID TARGET = new UUID(65, 1);
    private static final Vec3 SOUTH = new Vec3(15.5, 57, 104.5), NORTH = new Vec3(8.5, 57, 51.5);
    private static final Vec3 RED = feet(14.67, 67.53), BLUE = feet(9.64, 79.47);
    private static final ForwardHold.Risk QUIET = new ForwardHold.Risk(false, false, false, false, false, false);
    private static final Field CENTRAL = walls(78);

    private static Vec3 feet(double x, double z) { return new Vec3(x, 56, z); }

    private static Field walls(Integer... rows) {
        var zs = Set.of(rows);
        return new Field() {
            public boolean hard(int x, int y, int z) {
                return x >= 7 && x <= 9 && y >= 56 && y <= 57 && zs.contains(z);
            }
            public boolean walkable(Foot f) { return f.y() == 56 && !hard(f.x(), f.y(), f.z()); }
        };
    }

    private static ShortRangeCombat.Contact sight(Vec3 point, int now) {
        return new ShortRangeCombat.Contact(point, true, now, true);
    }

    private static Vec3 start(ForwardHold post, Field field, Vec3 here, Vec3 point, int now) {
        return post.begin(field, TARGET, here, sight(point, now), now, 10, .42, f -> true, f -> false);
    }

    private static Vec3 tick(ForwardHold post, Field field, Vec3 here, Vec3 point, int now) {
        return post.update(field, TARGET, here, sight(point, now), now, 0, 3, f -> true, f -> false, p -> QUIET);
    }

    @Test void red911bf6DoesNotRunDownTheEmptyRightFlankEvenOutsideTheOldCorridor() {
        for (var here : new Vec3[]{RED, feet(15.20, 70.47), feet(17.5, 70.47), feet(18.5, 70.47)}) {
            var post = new ForwardHold();
            var goal = start(post, CENTRAL, here, SOUTH, 284);
            assertEquals(feet(9.5, 77.5), goal);
            assertNotEquals(feet(17.5, 79.5), goal);
            assertNotEquals(feet(18.5, 82.5), goal);
            assertEquals(MovementState.RUN, post.gait(here));
            assertTrue(ForwardHold.atPost(CENTRAL, goal, goal, SOUTH));
            assertNull(post.pivot(284, TARGET, CENTRAL, here, SOUTH));
        }
    }

    @Test void rearLineCanReachAndPublishOneStablePostWithoutAWaypointInTheOpen() {
        var post = new ForwardHold();
        var here = feet(8.5, 52.5);
        var goal = start(post, CENTRAL, here, SOUTH, 100);
        assertEquals(feet(8.5, 77.5), goal);
        for (int t = 101; t <= 200; ++t) {
            var feet = here.lerp(goal, (t - 100) / 100.0);
            assertSame(goal, tick(post, CENTRAL, feet, SOUTH, t));
            if (t < 188) assertEquals(MovementState.RUN, post.gait(feet));
            else assertEquals(MovementState.WALK, post.gait(feet));
            if (t < 195) assertNull(post.pivot(t, TARGET, CENTRAL, feet, SOUTH));
        }
        assertEquals(goal, post.pivot(200, TARGET, CENTRAL, goal, SOUTH));
    }

    @Test void blue523fb6ReleaseDoesNotAuthoriseOverwatchIntoTheField() {
        var post = new ForwardHold();
        assertNotNull(start(post, CENTRAL, feet(9.5, 88.5), NORTH, 711));
        for (int t = 712; t < 788; t++) assertNotNull(tick(post, CENTRAL, BLUE, NORTH, t));
        assertEquals(BLUE, post.pivot(787, TARGET, CENTRAL, BLUE, NORTH));
        assertNull(tick(post, CENTRAL, BLUE, NORTH, 788));
        assertTrue(post.assigned(795));
        assertFalse(post.assigned(796));
        assertNull(start(post, CENTRAL, BLUE, NORTH, 796));
        assertFalse(post.claims(feet(12.5, 67.5), 796));
        assertEquals(MovementState.WALK, post.gait(BLUE));
        assertFalse(ForwardHold.bounded(feet(12.5, 67.5), BLUE, NORTH));
        var next = start(post, walls(78, 67), BLUE, NORTH, 797);
        assertEquals(feet(9.5, 68.5), next);
        assertEquals(MovementState.RUN, post.gait(BLUE));
        assertSame(next, tick(post, walls(78, 67), BLUE, NORTH, 798));
    }

    @Test void aFiringShoulderNeedsBothAUsableLaneAndAnAdjacentTuck() {
        var post = new ForwardHold();
        var shoulder = post.begin(CENTRAL, TARGET, RED, sight(SOUTH, 20), 20, 10, .42,
                f -> true, f -> f.x() == 10);
        assertEquals(feet(10.5, 77.5), shoulder);
        assertTrue(CoverSide.protectedAt(CENTRAL, CoverFront.point(shoulder), CoverFront.point(SOUTH)));
        assertNull(new ForwardHold().begin(CENTRAL, TARGET, RED, sight(SOUTH, 20), 20, 10, .42,
                f -> f.x() == 10, f -> false));
    }

    @Test void noWallExposedSideBeyondRadiusOrInsideBrakeBandCannotStart() {
        var post = new ForwardHold();
        assertNull(start(post, walls(), RED, SOUTH, 20));
        assertNull(start(post, CENTRAL, BLUE, SOUTH, 21));
        assertNull(start(post, CENTRAL, feet(8.5, 49.5), SOUTH, 22));
        assertNull(start(post, CENTRAL, RED, new Vec3(9.5, 57, 84.5), 23));
        assertFalse(post.assigned(23));
    }

    @Test void noVisualOrStaleFixCannotMintOrContinueARun() {
        var post = new ForwardHold();
        var clue = new ShortRangeCombat.Contact(SOUTH, false, 20, true);
        assertNull(post.begin(CENTRAL, TARGET, RED, clue, 20, 10, .42, f -> true, f -> true));
        assertNull(post.begin(CENTRAL, TARGET, RED, sight(SOUTH, 9), 20, 10, .42, f -> true, f -> true));
        assertNotNull(start(post, CENTRAL, RED, SOUTH, 20));
        assertNull(post.update(CENTRAL, TARGET, RED, clue, 21, 0, 1, f -> true, f -> true, p -> QUIET));
        assertEquals(MovementState.WALK, post.gait(RED));
    }

    @Test void disconnectedOccupiedOrNonwalkableCannotWinEvenWithAGoodShot() {
        var post = new ForwardHold();
        assertNull(post.begin(CENTRAL, TARGET, RED, sight(SOUTH, 20), 20, 10, .42, f -> false, f -> true));
        Field wet = new Field() {
            public boolean hard(int x, int y, int z) { return CENTRAL.hard(x, y, z); }
            public boolean walkable(Foot f) { return false; }
        };
        assertNull(start(post, wet, RED, SOUTH, 21));
        var goal = start(post, CENTRAL, RED, SOUTH, 22);
        assertNotNull(goal);
        assertNull(post.update(CENTRAL, TARGET, RED, sight(SOUTH, 23), 23, 0, 1, f -> false, f -> true, p -> QUIET));
        assertNull(post.pivot(23, TARGET, CENTRAL, goal, SOUTH));
    }

    @Test void aFartherLaneCannotSkipTheNextUsableWallAndARemovedWallBrakes() {
        var post = new ForwardHold();
        var goal = post.begin(walls(71, 78), TARGET, feet(8.5, 60.5), sight(SOUTH, 20), 20, 10, .42,
                f -> true, f -> f.z() == 77);
        assertEquals(feet(8.5, 70.5), goal);
        assertNull(tick(post, walls(), feet(8.5, 61), SOUTH, 21));
        assertFalse(post.parked());
        assertNull(post.pivot(21, TARGET, CENTRAL, goal, SOUTH));
    }
}
