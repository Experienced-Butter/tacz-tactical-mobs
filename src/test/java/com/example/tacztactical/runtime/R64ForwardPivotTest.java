package com.example.tacztactical.runtime;

import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Real voxel checks plus the same state transition used by team and independent short guns. */
class R64ForwardPivotTest {
    private static final UUID TARGET = new UUID(64, 1);
    private static final Vec3 START = feet(7.46, 67.17), RED = feet(7.5, 77.5), BLUE = feet(7.5, 79.5);
    private static final Vec3 NORTH = new Vec3(7.5, 57, 52), SOUTH = new Vec3(13.30, 57, 107.14);
    private static final ForwardHold.Risk DANGER = new ForwardHold.Risk(true, true, false, false, false, true);
    private static final ForwardHold.Risk QUIET = new ForwardHold.Risk(false, false, false, false, false, true);
    private static final Field WALL = wall(true), OPEN = wall(false);

    private static Vec3 feet(double x, double z) { return new Vec3(x, 56, z); }

    private static Field wall(boolean present) {
        return new Field() {
            public boolean hard(int x, int y, int z) {
                return present && z == 78 && x >= 7 && x <= 9 && y >= 56 && y < 58;
            }
            public boolean walkable(Foot f) { return f.y() == 56 && !hard(f.x(), f.y(), f.z()); }
        };
    }

    private static ShortRangeCombat.Contact sight(Vec3 point, int tick) {
        return new ShortRangeCombat.Contact(point, true, tick - 1, true);
    }

    private static Vec3 step(ForwardHold post, Field field, Vec3 feet, Vec3 eye, int now, long threat,
                             ForwardHold.Risk risk) {
        return post.update(field, TARGET, feet, sight(eye, now), now, threat, 1, f -> true, f -> false, p -> risk);
    }

    @Test void d85992WalkKeepsItsRouteThroughThreatAndOneOffRiskAndCannotRestProne() {
        var post = new ForwardHold();
        assertTrue(ForwardHold.forward(feet(7.5, 53), START, sight(SOUTH, 223), 223, 12));
        var goal = step(post, WALL, START, SOUTH, 223, 0, DANGER);
        assertEquals(RED, goal);
        assertEquals(11, Math.ceil(goal.distanceTo(START)));
        assertNull(post.pivot(223, TARGET, WALL, START, SOUTH));
        for (int t = 224; t <= 295; ++t) {
            var here = START.lerp(RED, Math.min(1, (t - 223) / 54.0));
            assertSame(goal, step(post, WALL, here, SOUTH, t, 338886, QUIET));
            assertFalse(OpenPronePolicy.candidate(EnvironmentKind.OPEN, OpenPronePolicy.Intent.STANDBY,
                    post.assigned(t), true, false, true, 0));
            if (t <= 253) assertNull(post.pivot(t, TARGET, WALL, here, SOUTH));
            if (t >= 277) assertEquals(here, post.pivot(t, TARGET, WALL, here, SOUTH));
        }
    }

    @Test void a34915PublishesTheOccupiedShoulderNotTheUnreachedCell() {
        var post = new ForwardHold();
        var shoulder = feet(6.60, 79.28);
        var goal = step(post, WALL, feet(7.53, 88.15), NORTH, 307, 0, DANGER);
        assertEquals(BLUE, goal);
        for (int t = 308; t <= 412; t++) {
            var here = t < 357 ? feet(7.53, 88.15).lerp(shoulder, (t - 307) / 50.0) : shoulder;
            assertSame(goal, step(post, WALL, here, NORTH, t, 0, QUIET));
            if (t >= 357) {
                assertTrue(post.parked());
                assertEquals(shoulder, post.pivot(t, TARGET, WALL, shoulder, NORTH));
                assertTrue(post.claims(feet(6.5, 79.5), t));
            }
        }
        assertNull(post.pivot(412, new UUID(64, 2), WALL, shoulder, NORTH));
        assertNull(post.pivot(421, TARGET, WALL, shoulder, NORTH));
    }

    @Test void arrivingOnAcquisitionTickStartsAnExactStaggeredHoldThenBrakes() {
        var post = new ForwardHold();
        assertEquals(RED, step(post, WALL, RED, SOUTH, 10, 0, DANGER));
        assertEquals(RED, post.pivot(10, TARGET, WALL, RED, SOUTH));
        for (int t = 11; t < 78; ++t) assertEquals(RED, step(post, WALL, RED, SOUTH, t, 100, QUIET));
        assertNull(step(post, WALL, RED, SOUTH, 78, 100, QUIET));
        assertNull(post.pivot(78, TARGET, WALL, RED, SOUTH));
        for (int t = 78; t < 86; ++t) {
            assertNull(step(post, WALL, RED, SOUTH, t, 100, QUIET));
            assertTrue(post.assigned(t));
        }
        assertFalse(post.assigned(86));
        for (int slot = 0; slot < 4; slot++) {
            assertTrue(ForwardHold.retain(QUIET, 63 + 4 * slot, slot));
            assertFalse(ForwardHold.retain(QUIET, 64 + 4 * slot, slot));
        }
    }

    @Test void lossOfCoverSuspendsPublicationAndMovementBeforeDroppingTheClaim() {
        var post = new ForwardHold();
        var goal = step(post, WALL, RED, SOUTH, 20, 0, DANGER);
        assertNotNull(goal);
        assertNull(step(post, OPEN, RED, SOUTH, 21, 0, QUIET));
        assertNull(post.pivot(21, TARGET, WALL, RED, SOUTH));
        assertTrue(post.assigned(21));
        assertSame(goal, step(post, WALL, RED, SOUTH, 23, 0, QUIET));
        assertEquals(RED, post.pivot(23, TARGET, WALL, RED, SOUTH));
        for (int t = 24; t <= 32; t++) assertNull(step(post, OPEN, RED, SOUTH, t, 0, QUIET));
        assertFalse(post.claims(goal, 32));
        assertTrue(post.assigned(39));
        assertFalse(post.assigned(40));
    }

    @Test void noDangerOrInitialThreatCannotStartAPostAndNoWallCannotFakeIt() {
        assertNull(step(new ForwardHold(), WALL, START, SOUTH, 223, 0, QUIET));
        assertNull(step(new ForwardHold(), WALL, START, SOUTH, 223, 224, DANGER));
        assertNull(step(new ForwardHold(), OPEN, START, SOUTH, 223, 0, DANGER));
        assertFalse(ForwardHold.atPost(OPEN, RED, RED, SOUTH));
        assertFalse(ForwardHold.atPost(WALL, BLUE, BLUE, SOUTH));
        assertFalse(ForwardHold.atPost(WALL, feet(6.6, 78.8), BLUE, NORTH));
        assertFalse(ForwardHold.atPost(WALL, RED.add(0, 1, 0), RED, SOUTH));
        assertFalse(ForwardHold.atPost(WALL, feet(7.5, 75.5), RED, SOUTH));
    }

    @Test void failedRouteRetriesSameObjectButDoesNotClaimForever() {
        var post = new ForwardHold();
        var goal = step(post, WALL, START, SOUTH, 223, 0, DANGER);
        assertNotNull(goal);
        post.route(223, false);
        assertSame(goal, step(post, WALL, START, SOUTH, 224, 0, QUIET));
        post.route(224, true);
        for (int t = 225; t <= 237; ++t) {
            assertSame(goal, step(post, WALL, START, SOUTH, t, 0, QUIET));
            post.route(t, false);
        }
        assertFalse(post.claims(goal, 237));
        assertTrue(post.assigned(244));
        assertFalse(post.assigned(245));
    }

    @Test void displacedOrTimedOutApproachHasAFiniteSafeStop() {
        var post = new ForwardHold();
        assertEquals(RED, step(post, WALL, START, SOUTH, 223, 0, DANGER));
        assertNull(step(post, WALL, RED.add(0, 0, -13.01), SOUTH, 224, 0, QUIET));
        assertTrue(post.assigned(224));
        assertFalse(post.claims(RED, 224));
        assertEquals(RED, step(post, WALL, START, SOUTH, 250, 0, DANGER));
        for (int t = 251; t <= 484; t++) assertEquals(RED, step(post, WALL, START, SOUTH, t, 0, QUIET));
        assertNull(step(post, WALL, START, SOUTH, 485, 0, QUIET));
        assertTrue(post.assigned(485));
        assertFalse(post.claims(RED, 485));
    }

    @Test void freshVisualAndAFunctioningLoadedGunAreMandatory() {
        var fresh = sight(SOUTH, 223);
        assertTrue(ShortRangeCombat.forwardReady(fresh, 223, 1, false, false));
        assertFalse(ShortRangeCombat.forwardReady(fresh, 223, 0, false, false));
        assertFalse(ShortRangeCombat.forwardReady(fresh, 223, 1, true, false));
        assertFalse(ShortRangeCombat.forwardReady(fresh, 223, 1, false, true));
        assertFalse(ShortRangeCombat.forwardReady(null, 223, 1, false, false));
        assertFalse(ShortRangeCombat.forwardReady(fresh, 260, 1, false, false));
        var clue = new ShortRangeCombat.Contact(SOUTH, false, 223, true);
        assertFalse(ShortRangeCombat.forwardReady(clue, 223, 1, false, false));
        assertNull(new ForwardHold().update(WALL, TARGET, START, clue, 223, 0, 1, f -> true, f -> true, p -> DANGER));
    }

    @Test void realDangerExtendsConsolidationButNeverPermanentlyLocksIt() {
        assertTrue(ForwardHold.retain(DANGER, 80, 1));
        assertFalse(ForwardHold.retain(DANGER, 120, 1));
        var supported = new ForwardHold.Risk(false, true, false, false, true, true);
        assertTrue(ForwardHold.retain(supported, 19, 1));
        assertFalse(ForwardHold.retain(supported, 20, 1));
        assertTrue(ForwardHold.retain(new ForwardHold.Risk(false, true, true, false, true, true), 80, 1));
        assertTrue(ForwardHold.retain(new ForwardHold.Risk(false, true, false, true, true, false), 55, 1));
    }
}
