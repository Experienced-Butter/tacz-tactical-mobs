package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Directive;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.runtime.LeaderlessAdvance.Scope;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.runtime.LeaderlessAdvance.*;
import static com.example.tacztactical.runtime.LongGunStandoff.reliefLimits;
import static org.junit.jupiter.api.Assertions.*;

class RearFollowupTest {
    private static final UUID ISSUER = new UUID(1, 2), TARGET = new UUID(1, 3);
    private static final CommandState ORDER = new CommandState(OrderType.FLANK, 141141, 141146, 141194);
    private static final Directive BOUND = new Directive(OrderType.FLANK, Tempo.PRESSURE, Set.of(ASSAULTER),
            Set.of(RIFLEMAN, MACHINE_GUNNER, CAPTAIN), "stalled_bound", 48, true, true);
    private static Vec3 pos(double x, double z) { return new Vec3(x, 56, z); }
    private static Vec3 snap(Vec3 p) { return Vec3.atBottomCenterOf(BlockPos.containing(p)); }
    private static final Vec3 COMMAND = pos(12.5, 48.5), SCREEN = pos(11.5, 72.78);
    private static final Vec3 CONTACT = pos(1.26, 107.49).add(0, 1.5, 0);
    private static final List<Point> REPORTS = List.of(new Point(CONTACT.x, CONTACT.y, CONTACT.z));

    private static NoPlanWindow refused(Directive directive, boolean disabled) {
        var window = new NoPlanWindow();
        for (long t = 141141; t <= 141159; t++) {
            window.update(t, ISSUER, TARGET, ORDER, directive, true, t % 5 == 4, disabled);
            if (t < 141159) assertFalse(window.relieving(t, ISSUER, TARGET, ORDER));
        }
        return window;
    }

    @Test void r52DisabledElementAndThreeRealRefusalsEnableOnlyTheDeliveredAdvanceBeat() {
        var w = refused(BOUND, true);
        assertTrue(w.relieving(141159, ISSUER, TARGET, ORDER));
        assertFalse(w.relieving(141159, TARGET, ISSUER, ORDER));
        assertFalse(w.relieving(141159, ISSUER, TARGET, new CommandState(OrderType.HOLD, 141159, 141164, 141212)));
        assertFalse(refused(BOUND, false).relieving(141159, ISSUER, TARGET, ORDER));
        var sweep = new Directive(OrderType.FLANK, Tempo.PRESSURE, BOUND.maneuverRoles(), BOUND.baseOfFireRoles(),
                "sweep_contact", 48, true, true);
        assertFalse(refused(sweep, true).relieving(141159, ISSUER, TARGET, ORDER));
        w.update(141160, ISSUER, TARGET, ORDER, BOUND, false, false, true); // formal owner preempts
        assertFalse(w.relieving(141160, ISSUER, TARGET, ORDER));
        w.update(141161, ISSUER, TARGET, ORDER, BOUND, true, true, true);
        assertFalse(w.relieving(141161, ISSUER, TARGET, ORDER));
    }

    @Test void missedDecisionRestoredManeuverOrConsolidationRevokesAnExistingWindow() {
        var missed = refused(BOUND, true);
        for (long t = 141160; t <= 141164; t++) missed.update(t, ISSUER, TARGET, ORDER, BOUND, true, false, true);
        assertFalse(missed.relieving(141164, ISSUER, TARGET, ORDER));
        var restored = refused(BOUND, true);
        restored.update(141160, ISSUER, TARGET, ORDER, BOUND, true, false, false);
        assertFalse(restored.relieving(141160, ISSUER, TARGET, ORDER));
        var cover = new Directive(OrderType.SUPPRESS, Tempo.PRESSURE, BOUND.maneuverRoles(), BOUND.baseOfFireRoles(),
                "stalled_cover", 48, false, true);
        var next = new CommandState(OrderType.SUPPRESS, 141189, 141194, 141242);
        var w = refused(BOUND, true);
        for (long t = 141189; t <= 141220; t++) w.update(t, ISSUER, TARGET, next, cover, true, t % 5 == 4, true);
        assertFalse(w.relieving(141220, ISSUER, TARGET, next));
        assertFalse(w.allows(141220, ISSUER, TARGET, next));
    }

    @Test void r52EachBaseRoleCanReachItsOwnRangeBehindTheWoundedLineInSurveyedLegs() {
        var w = refused(BOUND, true);
        for (var role : List.of(MACHINE_GUNNER, RIFLEMAN, CAPTAIN)) {
            var scope = reliefScope(role == CAPTAIN ? Scope.NONE : Scope.NO_PLAN, role, role == CAPTAIN, true,
                    w.relieving(141159, ISSUER, TARGET, ORDER));
            assertEquals(Scope.RELIEF, scope);
            var feet = role == CAPTAIN ? COMMAND : role == RIFLEMAN ? pos(-.64, 54.47) : pos(17.51, 48.99);
            int range = role == MACHINE_GUNNER ? 46 : 42;
            for (int i = 0; i < 5 && feet.add(0, 1.5, 0).distanceTo(CONTACT) > range; i++) {
                var eye = feet.add(0, 1.5, 0);
                assertTrue(scope.approach(eye.distanceTo(CONTACT), range, () -> false));
                var limits = reliefLimits(feet, CONTACT, range, role == CAPTAIN ? feet : COMMAND, List.of(SCREEN), REPORTS);
                assertNotNull(limits);
                var point = snap(waypoint(feet, eye, CONTACT, range));
                var goal = reliefGoal(feet, eye, CONTACT, range, point, limits, RearFollowupTest::snap, p -> true);
                assertNotNull(goal, role.name());
                assertTrue(validGoal(feet, goal, CONTACT));
                assertTrue(limits.permits(goal));
                assertFalse(limits.permits(SCREEN));
                feet = goal;
            }
            assertTrue(feet.add(0, 1.5, 0).distanceTo(CONTACT) <= range);
            assertFalse(scope.approach(range, range, () -> true));
        }
    }

    @Test void reliefCannotBorrowAnAbsentRearOrRetreatingScreen() {
        var feet = pos(12.5, 60.5);
        assertNull(reliefLimits(feet, CONTACT, 42, null, List.of(SCREEN), REPORTS));
        assertNull(reliefLimits(feet, CONTACT, 42, COMMAND, List.of(), REPORTS));
        assertNull(reliefLimits(feet, CONTACT, 42, COMMAND, List.of(SCREEN), List.of()));
        assertNull(reliefLimits(feet, CONTACT, 42, COMMAND, List.of(COMMAND), REPORTS));
        var goal = pos(11.5, 66.5);
        assertTrue(reliefLimits(feet, CONTACT, 42, COMMAND, List.of(SCREEN), REPORTS).permits(goal));
        assertFalse(reliefLimits(feet, CONTACT, 42, COMMAND, List.of(pos(11.5, 65)), REPORTS).permits(goal));
    }

    @Test void r51BothUnsafeRunsRemainForbiddenEvenWithInheritedBound() {
        var rear = pos(18.11, 107);
        var reports = List.of(new Point(12.40, 56.45, 84.75), new Point(18.11, 56, 107));
        for (var feet : List.of(pos(18.5, 55.41), pos(23.5, 52.35))) {
            int range = feet.x < 20 ? 46 : 42;
            var policy = reliefLimits(feet, rear, range, pos(5, 49), List.of(pos(13.52, 71.94)), reports);
            var desired = waypoint(feet, feet, rear, range);
            assertFalse(policy.permits(snap(desired)));
            assertNull(rangeEdge(feet, feet, rear, range, desired, policy, RearFollowupTest::snap));
            assertNull(reliefGoal(feet, feet, rear, range, snap(desired), policy, RearFollowupTest::snap, p -> true));
        }
    }

    @Test void blockedLastCellNeedsAnActualSurveyedLateralLane() {
        var feet = pos(1.5, 62.5);
        var goal = pos(1.5, 67.5);
        var limits = reliefLimits(feet, CONTACT, 42, COMMAND, List.of(SCREEN), REPORTS);
        assertNull(reliefGoal(feet, feet, CONTACT, 42, goal, limits, p -> null, p -> p.x > 2));
        assertNull(reliefGoal(feet, feet, CONTACT, 42, goal, limits, RearFollowupTest::snap, p -> false));
        assertEquals(pos(3.5, 67.5), reliefGoal(feet, feet, CONTACT, 42, goal, limits, RearFollowupTest::snap, p -> p.x > 2));
    }

    @Test void noIndependentServiceNoMissingAmmoNoStaleSightOrWoundedReplacement() {
        assertFalse(Scope.RELIEF.independent());
        assertFalse(Scope.RELIEF.emptyReload(RIFLEMAN.defaultWeapon(), 0));
        assertFalse(Scope.RELIEF.equipped(RIFLEMAN.defaultWeapon(), true, true, 0, false, 100, 99, 12));
        assertFalse(Scope.RELIEF.equipped(RIFLEMAN.defaultWeapon(), true, true, 30, false, 100, 87, 12));
        assertFalse(Scope.RELIEF.equipped(RIFLEMAN.defaultWeapon(), true, false, 30, false, 100, 99, 12));
        assertFalse(Scope.RELIEF.equipped(RIFLEMAN.defaultWeapon(), false, true, 30, false, 100, 99, 12));
        assertFalse(Scope.RELIEF.equipped(RIFLEMAN.defaultWeapon(), true, true, 30, true, 100, 99, 12));
        assertEquals(Scope.NONE, reliefScope(Scope.NO_PLAN, RIFLEMAN, false, false, true));
        assertEquals(Scope.NONE, reliefScope(Scope.NONE, CAPTAIN, false, true, true));
        assertEquals(Scope.NONE, reliefScope(Scope.NONE, ASSAULTER, false, true, true));
        assertEquals(Scope.LONE_CAPTAIN, reliefScope(Scope.LONE_CAPTAIN, CAPTAIN, true, true, false));
        assertEquals(Scope.LEADERLESS, reliefScope(Scope.LEADERLESS, MACHINE_GUNNER, false, true, false));
        var leg = new Leg(TARGET, SCREEN, 100);
        assertEquals(Step.RELEASE, leg.step(TARGET, 110, false));
        assertEquals(Step.RELEASE, leg.step(TARGET, 141, true));
    }
}
