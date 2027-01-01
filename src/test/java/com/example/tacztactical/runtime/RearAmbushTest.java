package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RearAmbushTest {
    private final UUID shotgun = new UUID(4, 0x4a2d7c), far = new UUID(1, 2);
    private final Vec3 mg = new Vec3(21.09, 57.62, 45.76);

    @Test void r55HitTurnsMachineGunBeforeTheOutOfRangeFocusAndRequiresNewSight() {
        var focus = new RearAmbush.Cue(far, mg.add(0, 0, 55), 381, true);
        var bearing = new RearAmbush.Cue(shotgun, mg.add(0, 0, -12), 369, false);
        assertFalse(NearDefence.turn(-1, Role.MACHINE_GUNNER, false, new Vec3(0, 0, 1),
                new Vec3(0, 0, -10.55), 10.55 * 10.55));
        assertSame(bearing, RearAmbush.choose(mg, 370, bearing, null, focus, false));
        assertNull(RearAmbush.step(mg, bearing, 370, v -> fail(), v -> fail()));
        var own = new RearAmbush.Cue(shotgun, mg.add(0, 0, -10.55), 375, true);
        assertSame(own, RearAmbush.choose(mg, 376, bearing, own, focus, false));
        assertSame(own, RearAmbush.choose(mg, 381, bearing, own, focus, false));
        assertTrue(RearAmbush.victim(mg, 393, bearing, own));
        assertFalse(RearAmbush.victim(mg, 393, bearing, null));
        assertNull(RearAmbush.choose(mg, 401, bearing, own, focus, true));
    }

    @Test void rifleAndCaptainCanClearOneBlockOfCoverWithoutCharging() {
        // r55 firing distances, locally rotated to +Z. The cover box is a synthetic fixture.
        var feet = new Vec3(13.5, 56, 43.5);
        var cover = new AABB(13, 56, 44, 14, 58, 45);
        for (double distance : new double[]{6.1, 7.5, 6.7, 10.7}) {
            var eye = feet.add(0, 1.62, 0);
            var report = new RearAmbush.Cue(shotgun, eye.add(0, 0, distance), 564, true);
            Predicate<Vec3> lane = pos -> cover.clip(pos.add(0, 1.62, 0), report.point()).isEmpty();
            assertFalse(lane.test(feet));
            var goal = RearAmbush.step(feet, report, 569, lane, p -> p.x > feet.x);
            assertNotNull(goal);
            assertTrue(lane.test(goal));
            assertTrue(goal.distanceTo(feet) <= 2.5 && goal.x > feet.x);
            assertEquals(feet.z, goal.z);
            assertNull(RearAmbush.step(feet, report, 569, lane, p -> false));
            assertNull(RearAmbush.step(feet, report, 569, p -> false, p -> fail()));
            assertNull(RearAmbush.step(feet, report, 589, lane, p -> fail()));
        }
    }

    @Test void noEvidenceNoWallTrackingNoRemoteOrFutureReports() {
        var board = new RearAmbush.Board();
        var rear = new RearAmbush();
        assertNull(RearAmbush.choose(mg, 10, null, null, null, true));
        rear.hit(board, shotgun, mg.add(12, 0, 0), null, false, 10);
        assertNull(board.report, "a hidden hit never creates a shared sight");
        rear.hit(board, shotgun, mg.add(12, 0, 0), null, true, 11);
        assertFalse(board.report.visual());
        assertNull(RearAmbush.choose(mg, 10, null, null, board.report, true));
        assertNull(RearAmbush.choose(mg, 22, null, null, board.report, true));
        rear.hit(board, shotgun, mg, mg.add(0, 0, 15), true, 23);
        assertNotNull(RearAmbush.choose(mg, 23, null, null, board.report, true));
        assertNull(RearAmbush.choose(mg.add(0, 0, -2), 23, null, null, board.report, true));
    }

    @Test void aCasualtyReportBorrowsOneResponderNotTheWholeTeam() {
        var board = new RearAmbush.Board();
        var victim = new RearAmbush();
        victim.hit(board, shotgun, mg, mg.add(0, 0, 7.5), true, 568);
        UUID rifle = new UUID(1, 3), captain = new UUID(1, 4);
        assertNotNull(RearAmbush.choose(mg, 569, null, null, board.report, board.available(rifle, 569)));
        board.reserve(rifle, 569);
        assertTrue(board.available(rifle, 570));
        assertNull(RearAmbush.choose(mg, 570, null, null, board.report, board.available(captain, 570)));
        assertTrue(board.available(captain, 575));
    }

    @Test void neverStealADutyOrOverrideWeaponAndSafetyGates() {
        for (Role role : new Role[]{Role.RIFLEMAN, Role.MACHINE_GUNNER, Role.CAPTAIN}) {
            assertTrue(RearAmbush.eligible(role, true, true, true, 24, false, false, false));
            assertFalse(RearAmbush.eligible(role, false, true, true, 24, false, false, false));
            assertFalse(RearAmbush.eligible(role, true, false, true, 24, false, false, false));
            assertFalse(RearAmbush.eligible(role, true, true, false, 24, false, false, false));
            assertFalse(RearAmbush.eligible(role, true, true, true, 0, false, false, false));
            assertFalse(RearAmbush.eligible(role, true, true, true, 24, true, false, false));
            assertFalse(RearAmbush.eligible(role, true, true, true, 24, false, true, false));
            assertFalse(RearAmbush.eligible(role, true, true, true, 24, false, false, true));
        }
        assertFalse(RearAmbush.eligible(Role.SHOTGUNNER, true, true, true, 6, false, false, false));
    }
}
