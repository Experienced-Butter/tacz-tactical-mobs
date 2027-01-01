package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.runtime.LongGunStandoff.*;
import static org.junit.jupiter.api.Assertions.*;

class LongGunStandoffTest {
    private static Vec3 pos(double x, double z) { return new Vec3(x, 56, z); }
    private static final Vec3 FAR = pos(0, 60);

    @Test void aimingMarginCannotStrandAnInRangeDryCellOrBypassTheTerrainProjection() {
        var feet = pos(.5, .5);
        var report = pos(.5, 45.5);
        var target = LeaderlessAdvance.waypoint(feet, feet, report, 42);
        var limits = limits(feet, report, 42, null, List.of(pos(.5, 5.5)), List.of());
        assertFalse(limits.permits(target));
        var edge = LeaderlessAdvance.rangeEdge(feet, feet, report, 42, target, limits, point -> point);
        assertEquals(pos(.5, 3.5), edge);
        assertEquals(42, edge.distanceTo(report), 1e-6);
        assertNull(LeaderlessAdvance.rangeEdge(feet, feet, report, 42, target, limits, ignored -> null));
        assertNull(LeaderlessAdvance.rangeEdge(feet, feet, report, 42, target, limits, ignored -> target));
        assertNull(LeaderlessAdvance.rangeEdge(feet, feet, report, 42, target, limits, ignored -> pos(.5, 2.5)));
    }

    @Test void twelfthObservedContactVetoesBothR51RunsUntilItsActualExpiry() {
        var cover = new CoverCoordinator();
        var id = new UUID(3, 0);
        var rear = pos(18.11, 107);
        for (int i = 0; i < 11; i++) cover.remember(new UUID(3, i), new Point(18.11 + i, 56, 107), 116402);
        cover.remember(new UUID(3, 11), new Point(12.40, 56.45, 84.75), 116400);
        cover.refreshReports(id, null, -1, 116403);
        assertEquals(12, cover.threats.size());
        for (var feet : List.of(pos(18.50, 55.41), pos(23.50, 52.35))) {
            int range = feet.x < 20 ? 46 : 42;
            var waypoint = LeaderlessAdvance.waypoint(feet, feet, rear, range);
            var goal = Vec3.atBottomCenterOf(BlockPos.containing(waypoint));
            var policy = limits(feet, rear, range, pos(5, 49), List.of(pos(13.52, 71.94)), cover.threats);
            assertFalse(policy.permits(goal));
            assertNull(LeaderlessAdvance.rangeEdge(feet, feet, rear, range, waypoint, policy,
                    point -> Vec3.atBottomCenterOf(BlockPos.containing(point))));
        }
        cover.refreshReports(id, null, -1, 116449);
        assertTrue(limits(pos(18.5, 55.41), rear, 46, null, List.of(), cover.threats).permits(pos(18.5, 61.5)));
    }

    @Test void r51RejectsBothSecondLegsEvenBehindTheFriendlyScreen() {
        var screen = List.of(pos(13.52, 71.94));
        var near = new Point(12.40, 56.45, 84.75);
        var rear = pos(18.11, 107);
        var machine = pos(18.50, 55.41);
        var rifle = pos(23.50, 52.35);
        var machineGoal = pos(18.50, 61.50);
        var rifleGoal = pos(22.50, 58.50);
        assertTrue(LeaderlessAdvance.validGoal(machine, machineGoal, rear));
        assertTrue(LeaderlessAdvance.validGoal(rifle, rifleGoal, rear));
        assertTrue(limits(machine, rear, 46, null, screen, List.of()).permits(machineGoal));
        assertFalse(limits(machine, rear, 46, null, screen, List.of(near)).permits(machineGoal));
        assertFalse(limits(rifle, rear, 42, null, screen, List.of(near)).permits(rifleGoal));
        assertTrue(limits(rifle, rear, 42, null, screen, List.of(near)).permits(pos(25.5, 52.5)));
    }

    @Test void aLateralSlotCannotOvertakeTheScreenEvenOnTheReverseAxis() {
        for (int facing : new int[]{-1, 1}) {
            var policy = limits(pos(0, 0), FAR.scale(facing), 42, pos(0, -2 * facing),
                    List.of(pos(-4, facing), pos(8, 7 * facing)), List.of());
            assertTrue(policy.permits(pos(-8, 5 * facing)));
            assertFalse(policy.permits(pos(-8, 8 * facing)));
            assertTrue(policy.permits(pos(-8, -facing)));
        }
    }

    @Test void alreadyOverrunMayWithdrawOrSlideAwayButNotCloseFurther() {
        var limits = limits(pos(0, 0), FAR, 42, null, List.of(pos(0, -4)), List.of(new Point(0, 56, 18)));
        assertFalse(limits.permits(pos(0, 1)));
        assertTrue(limits.permits(pos(0, -4)));
        assertTrue(limits.permits(pos(5, 0)));
        assertFalse(limits(pos(-8, 0), FAR, 46, null, List.of(), List.of(new Point(0, 56, 29)))
                .permits(pos(8, 0)), "safe endpoints but segment crosses the buffer");
    }

    @Test void safeEndpointDoesNotLicenseAnUnsafeNavigationDetour() {
        var limits = limits(pos(.5, .5), pos(.5, 60), 42, null, List.of(pos(.5, 4.5)), List.of());
        var goal = new BlockPos(2, 56, 1);
        var path = new Path(List.of(new Node(0, 56, 0), new Node(1, 56, 3), new Node(2, 56, 1)), goal, true);
        assertTrue(limits.permits(Vec3.atBottomCenterOf(goal)));
        assertFalse(limits.permitsPath(path));
        assertEquals(0, path.getNextNodeIndex());
        assertTrue(FREE.permitsPath(path));
    }

    @Test void supportClassificationDoesNotGrantAnAssaultRoleNoPlanAuthority() {
        for (var role : List.of(RIFLEMAN, MACHINE_GUNNER, SNIPER)) assertTrue(support(role, role.defaultWeapon()));
        assertFalse(support(ASSAULTER, WeaponCategory.CLOSE));
        assertTrue(support(ASSAULTER, RIFLEMAN.defaultWeapon()));
        assertFalse(LeaderlessAdvance.longGun(ASSAULTER));
        assertFalse(LeaderlessAdvance.Scope.NO_PLAN.equipped(RIFLEMAN.defaultWeapon(), false, true, 1, false, 40, 40, 12));
    }

    @Test void legalRunReachesRangeAndKeepsItsOriginalLease() {
        var shooter = pos(0, 0);
        var report = pos(0, 45);
        var goal = LeaderlessAdvance.waypoint(shooter, shooter, report, 42);
        var limits = limits(shooter, report, 42, pos(0, -12), List.of(pos(0, 9)), List.of());
        assertTrue(limits.permits(goal));
        assertTrue(goal.distanceTo(report) < 42);
        assertEquals(MovementState.RUN, LeaderlessAdvance.transferMode());
        var target = new UUID(2, 4);
        var leg = new LeaderlessAdvance.Leg(target, goal, 100);
        assertEquals(LeaderlessAdvance.Step.FOLLOW, leg.step(target, 139, true));
        assertEquals(LeaderlessAdvance.Step.RESURVEY, leg.step(target, 140, true));
        assertEquals(LeaderlessAdvance.Step.RELEASE, leg.step(target, 105, false));
    }

    @Test void noScreenUsesCaptainOnlyWhenAReportIsNearAndARealSoloCanStillTransfer() {
        var feet = pos(0, 0);
        var captain = pos(0, -6);
        var goal = pos(0, 3);
        assertTrue(limits(feet, FAR, 42, captain, List.of(), List.of()).permits(goal));
        assertFalse(limits(feet, FAR, 42, captain, List.of(), List.of(new Point(0, 56, 35))).permits(goal));
        assertTrue(limits(feet, FAR, 42, null, List.of(), List.of(new Point(0, 56, 35))).permits(goal));
        assertTrue(FREE.permits(goal));
        assertTrue(LeaderlessAdvance.Scope.LONE_CAPTAIN.approach(60, 42, () -> true));
        assertFalse(LeaderlessAdvance.Scope.LONE_CAPTAIN.approach(60, 42, () -> false));
    }
}
