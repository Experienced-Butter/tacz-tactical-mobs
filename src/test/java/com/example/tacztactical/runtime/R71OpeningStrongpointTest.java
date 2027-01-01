package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.cover.CoverTactics.Field;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class R71OpeningStrongpointTest {
    private static final UUID CAPTAIN = new UUID(71, 1), TARGET = new UUID(71, 2);
    private static final Vec3 SOUTH = new Vec3(2.73, 57, 105.32), NORTH = new Vec3(-.68, 57, 49.65);
    private static final ForwardHold.Risk QUIET = new ForwardHold.Risk(false, false, false, false, false, false);
    private static final Field WALL = field(true, true);

    private static Field field(boolean wall, boolean reachable) {
        return new Field() {
            public boolean hard(int x, int y, int z) {
                return wall && x >= 7 && x <= 9 && z == 78 && y >= 56 && y <= 57;
            }
            public boolean walkable(Foot f) { return reachable && f.y() == 56 && !hard(f.x(), f.y(), f.z()); }
        };
    }

    private static Vec3 feet(double x, double z) { return new Vec3(x, 56, z); }
    private static ShortRangeCombat.Contact seen(Vec3 point, int t) {
        return new ShortRangeCombat.Contact(point, true, t, true);
    }
    private static Vec3 launch(ForwardHold post, Vec3 here, Vec3 point) {
        return post.beginOpening(WALL, TARGET, here, seen(point, 100), 100, 10, .42, f -> true, f -> false);
    }

    @Test void bothRetreatedLinesWalkIntoBoundRangeThenRunAndPublishOnlyOnArrival() {
        for (var here : new Vec3[]{feet(.03,48.18), feet(13.88,49.06), feet(15.92,49.12),
                feet(-.97,110), feet(13.38,107.05), feet(13.69,107.68)}) {
            var point = here.z < 78 ? SOUTH : NORTH;
            var post = new ForwardHold();
            assertNull(post.begin(WALL, TARGET, here, seen(point, 100), 100, 10, .42, f -> true, f -> false));
            var goal = launch(post, here, point);
            assertNotNull(goal, here.toString());
            assertEquals(here.z < 78 ? 77.5 : 79.5, goal.z);
            assertTrue(goal.x >= 7.5 && goal.x <= 9.5);
            assertEquals(MovementState.WALK, post.gait(here));
            for (int t = 101; t <= 200; t++) {
                var at = here.lerp(goal, (t - 100) / 100.0);
                assertSame(goal, post.update(WALL, TARGET, at, seen(point, t), t, 0, 1,
                        f -> true, f -> false, p -> QUIET));
                if (t < 195) assertNull(post.pivot(t, TARGET, WALL, at, point));
                if (t == 150) assertEquals(MovementState.RUN, post.gait(at));
            }
            assertEquals(MovementState.WALK, post.gait(goal));
            assertEquals(goal, post.pivot(200, TARGET, WALL, goal, point));
        }
    }

    @Test void standardFiftyBlockOpeningAndOldRadiusContractCoexist() {
        var goal = launch(new ForwardHold(), feet(8.5, 53.5), new Vec3(8.5, 57, 103.5));
        assertEquals(feet(8.5, 77.5), goal);
        var post = new ForwardHold();
        assertNull(post.begin(WALL, TARGET, feet(8.5, 49.5), seen(SOUTH, 100), 100, 10, .42, f -> true, f -> true));
        assertNotNull(launch(post, feet(8.5, 49.5), SOUTH));
    }

    @Test void noWallNoPathNoVacancyExposedCornerAndRemoteWallsDoNotCreateOrders() {
        var post = new ForwardHold();
        var here = feet(.03, 48.18);
        for (var map : new Field[]{field(false, true), field(true, false)})
            assertNull(post.beginOpening(map, TARGET, here, seen(SOUTH,100), 100, 10, .42, f -> true, f -> true));
        assertNull(post.beginOpening(WALL, TARGET, here, seen(SOUTH,100), 100, 10, .42, f -> false, f -> true));
        assertNull(post.beginOpening(WALL, TARGET, here, seen(SOUTH,100), 100, 10, .42, f -> f.x() == 6, f -> false));
        assertNull(launch(post, feet(8.5, 79.5), SOUTH));
        assertNull(launch(post, feet(8.5, 40), SOUTH));
        assertFalse(post.assigned(100));
    }

    @Test void staleNonVisualAndSecondaryContactsCannotLaunchOrSupplyFire() {
        var post = new ForwardHold();
        var here = feet(8.5, 48.18);
        for (var report : new ShortRangeCombat.Contact[]{seen(SOUTH, 0),
                new ShortRangeCombat.Contact(SOUTH, false, 100, true), new ShortRangeCombat.Contact(SOUTH, true, 100, false)})
            assertNull(post.beginOpening(WALL, TARGET, here, report, 100, 10, .42, f -> true, f -> false));
        var report = seen(SOUTH, 100);
        assertFalse(ShortRangeCombat.forwardReady(report, 100, 0, false, false));
        assertFalse(ShortRangeCombat.forwardReady(report, 100, 1, true, false));
        assertFalse(ShortRangeCombat.forwardReady(report, 100, 1, false, true));
        assertFalse(post.assigned(100));
    }

    @Test void crossfirePreventsSprintAndDamageAppliesFiniteBrake() {
        var post = new ForwardHold();
        var goal = launch(post, feet(8.5, 48), SOUTH);
        assertNotNull(goal);
        var at = feet(8.5, 56);
        assertSame(goal, post.update(WALL, TARGET, at, seen(SOUTH, 101), 101, 0, 1, f -> true, f -> false,
                p -> new ForwardHold.Risk(true, true, false, false, false, true)));
        assertEquals(MovementState.WALK, post.gait(at));
        assertNull(post.update(WALL, TARGET, at, seen(SOUTH, 105), 105, 0, 1, f -> true, f -> false,
                p -> new ForwardHold.Risk(false, true, true, false, false, false)));
        assertFalse(post.claims(goal, 105));
        assertTrue(post.assigned(112));
        assertFalse(post.assigned(113));
    }

    @Test void noFireRecoveryOnlyOffersOneFreeScoutForTheCurrentOutOfRangeContact() {
        var window = new TeamPhaseDirector.OpeningWindow(CAPTAIN, TARGET, 100);
        assertTrue(window.allows(CAPTAIN, TARGET, 100, true, false, 50, 32));
        assertFalse(window.allows(CAPTAIN, TARGET, 100, false, false, 50, 32));
        assertFalse(window.allows(CAPTAIN, TARGET, 100, true, true, 50, 32));
        assertFalse(window.allows(CAPTAIN, TARGET, 100, true, false, 32, 32));
        assertFalse(window.allows(CAPTAIN, TARGET, 121, true, false, 50, 32));
        assertFalse(window.allows(CAPTAIN, TARGET, 99, true, false, 50, 32));
        assertFalse(window.allows(TARGET, TARGET, 100, true, false, 50, 32));
        assertFalse(window.allows(CAPTAIN, CAPTAIN, 100, true, false, 50, 32));
    }
}
