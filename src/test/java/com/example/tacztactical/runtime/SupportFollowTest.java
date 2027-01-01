package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.example.tacztactical.runtime.SupportStation.*;
import static com.example.tacztactical.runtime.SupportStation.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

/** r65 timing fixtures. Synthetic safe corridors, not a Minecraft replay. */
class SupportFollowTest {
    private static final UUID CAP = new UUID(1, 1), A = new UUID(2, 1), B = new UUID(2, 2);
    private static final Vec3 POINT = new Vec3(12, 57.6, 106);

    private static Leg leg(Mode mode, long start, long plan) {
        return new Leg(mode, start, plan, CAP, A, POINT, null, 3, mode == RELAY);
    }

    @Test void redMgKeepsItsScreenedGoalThroughTheTick295AllocationGap() {
        var leg = leg(RELAY, 288, -1);
        var start = new Vec3(11.30, 56, 49.11);
        var goal = new Vec3(16.50, 56, 64.50);
        var screen = new Vec3(12, 56, 68.6);
        for (int t = 288; t <= 305; t++) {
            boolean available = t != 295;
            boolean normal = t < 296 || t >= 304;
            var feet = start.lerp(goal, (t - 288) / 100.0);
            var line = LongGunStandoff.limits(feet, leg.point(), 46, start, List.of(screen), List.of());
            double lead = screen.subtract(feet).dot(line.front());
            assertNull(leg.stop(t, CAP, A, null, -1, true, normal, false, t >= 292 ? 4 : 3));
            assertTrue(dispatch(leg.mode(), available, true, false, false));
            assertNull(routeFailure(leg.screened(), lead, true, true, true, screened(line, lead).permits(goal)));
            assertEquals(available && normal, leg.mayCover(-1, normal, available));
            assertEquals(normal && available ? POINT : goal, lookPoint(RELAY, normal && available ? POINT : null, goal));
        }
    }

    @Test void redRifleOutlivesItsDepartureGapAndDoesNotBorrowSight() {
        var gap = new Gap();
        Vec3 point = null;
        for (int t = 724; t <= 767; t++)
            point = gap.observe(t, CAP, A, t == 724 ? POINT : null, 724, 3, false);
        assertEquals(POINT, point);
        var leg = new Leg(RECONTACT, 767, -1, CAP, A, point, null, 3, false);
        var goal = new Vec3(18.5, 56, 59.5);
        for (int t = 768; t <= 790; t++) {
            var admission = gap.observe(t, CAP, A, null, -1, 3, false);
            if (t >= 773) assertNull(admission);
            assertNull(leg.stop(t, CAP, A, null, -1, true, false, false, 3));
            assertTrue(dispatch(RECONTACT, false, true, false, false));
            assertNull(routeFailure(leg.screened(), 0, true, true, true, true));
            assertFalse(leg.mayCover(-1, true, true));
            assertEquals(goal, lookPoint(RECONTACT, point, goal));
        }
    }

    @Test void blueMgAndRifleKeepTheirInitialGaitThroughRepeatedRefreshes() {
        for (long start : new long[]{421, 432, 457, 620, 676, 737, 761, 833, 988}) {
            boolean running = start == 457 || start == 988;
            var leg = leg(RELAY, start, running ? 356370 : -1);
            for (long t = start + 1; t < start + 110; t++) {
                long plan = t % 7 < 4 ? 355934 + t : -1;
                boolean fresh = t % 16 < 8;
                UUID focus = t % 6 == 0 ? null : t % 5 == 0 ? B : A;
                assertNull(leg.stop(t, CAP, focus, null, plan, true, fresh, false, 4));
                assertTrue(dispatch(RELAY, false, true, plan >= 0, plan >= 0));
                var next = leg.observe(focus, fresh ? POINT.add(t % 3, 0, 0) : null);
                assertEquals(focus != null && fresh ? focus : leg.focus(), next.focus());
                assertEquals(start, next.start());
                assertEquals(!running, next.walking());
                assertFalse(next.mayCover(plan, fresh, false));
                leg = next;
            }
            assertEquals("timeout", leg.stop(start + 110, CAP, B, null, -1, true, true, false, 4));
        }
    }

    @Test void changedIdentityNeedsAnObservedPointToRebind() {
        var before = leg(RELAY, 1, -1);
        assertSame(before, before.observe(B, null));
        assertSame(before, before.observe(null, POINT));
        var after = before.observe(B, POINT.add(2, 0, -2));
        assertEquals(B, after.focus());
        assertEquals(POINT.add(2, 0, -2), after.point());
        assertSame(after, after.observe(null, null));
        assertFalse(after.mayCover(-1, false, true));
        assertFalse(after.mayCover(5, true, true));
        assertTrue(after.mayCover(-1, true, true));
    }

    @Test void onlyTheOwnerCanBridgeAndNoOneCanBorrowTheFloor() {
        assertFalse(dispatch(null, false, true, false, false));
        assertFalse(dispatch(FOLLOW_SCREEN, false, true, false, false));
        for (var mode : List.of(RELAY, RECONTACT, STALEMATE)) {
            assertTrue(dispatch(mode, false, true, false, false));
            assertFalse(dispatch(mode, true, true, true, false));
            assertTrue(dispatch(mode, false, true, true, true));
            assertFalse(dispatch(mode, true, false, true, true));
            assertEquals("roster", leg(mode, 1, -1).stop(2, B, A, null, -1, true, true, false, 3));
            assertEquals("safety", leg(mode, 1, -1).stop(2, CAP, A, null, -1, false, true, false, 3));
        }
    }

    @Test void aQuietScanGapIsNotResumedFire() {
        var quiet = leg(STALEMATE, 300, -1);
        assertNull(quiet.stop(320, CAP, null, null, -1, true, false, false, 3));
        assertEquals("fire_resumed", quiet.stop(321, CAP, A, null, -1, true, false, true, 3));
        assertEquals("fire_resumed", quiet.stop(321, CAP, A, null, -1, true, false, false, 4));
        assertEquals("handoff", leg(FOLLOW_SCREEN, 300, -1).stop(320, CAP, A, null, -1, true, false, false, 3));
    }

    @Test void noPathLostScreenOccupiedCellExposedFrontAndLostSupportAreNotRefreshes() {
        assertEquals("path", routeFailure(true, 12, true, false, true, true));
        assertEquals("screen", routeFailure(true, 0, true, true, true, true));
        assertEquals("occupancy", routeFailure(true, 12, true, true, false, true));
        assertEquals("front", routeFailure(true, 12, true, true, true, false));
        assertEquals("support", routeFailure(true, 12, false, true, true, true));
        var start = new Vec3(12, 56, 49);
        var line = LongGunStandoff.limits(start, POINT, 46, start, List.of(new Vec3(12, 56, 68)), List.of());
        assertFalse(screened(line, 0).permits(new Vec3(12, 56, 64)));
        assertNull(find(RELAY, start, start.add(0, 1.6, 0), POINT, 46, line, v -> v, v -> true, v -> true, v -> null));
    }

    @Test void movementDoesNotOverrideReloadEmptyWoundOrCloseDefence() {
        for (var role : List.of(Role.MACHINE_GUNNER, Role.RIFLEMAN)) {
            boolean granted = dispatch(RELAY, false, true, false, false);
            assertTrue(eligible(role, WeaponCategory.MID, granted, true, true, 6, false));
            assertFalse(eligible(role, WeaponCategory.MID, granted, true, true, 6, true));
            assertFalse(eligible(role, WeaponCategory.MID, granted, true, true, 0, false));
            assertFalse(eligible(role, WeaponCategory.MID, granted, false, true, 6, false));
            assertFalse(dispatch(RELAY, true, false, false, false));
        }
    }
}
