package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamPhasePlanner;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.core.team.TeamSnapshot.*;
import com.example.tacztactical.runtime.CaptainScreen.Ally;
import com.example.tacztactical.runtime.CaptainScreen.Station;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.AIMED_FIRE;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.MOVE;
import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.SUPPRESS;
import static org.junit.jupiter.api.Assertions.*;

class CaptainScreenTest {
    private static final Vec3 EAST = new Vec3(40, 0, 0);
    private static Ally fit(double x) { return new Ally(new Vec3(x, 0, 0), true); }
    private static Station post(Vec3 v, boolean cover) { return new Station(v, true, true, cover, true); }

    @Test void r82SearchLegCannotPutBlueCaptainAtHisDeathPointAheadOfAScreen() {
        // Recorded search origin, goal and death point. The friendly screen is a controlled fixture,
        // not later casualty positions passed off as a simultaneous snapshot.
        var start = new Vec3(6.50, 67, 1.11);
        var death = new Vec3(6.50, 67, 8.92);
        var goal = new Vec3(-.50, 66, 14.50);
        var screen = CaptainScreen.form(start, goal, OVERWATCH, List.of(new Ally(new Vec3(5, 67, 6), true)));
        var rear = screen.aim(goal);
        assertFalse(screen.behind(death));
        assertEquals(rear, screen.choose(goal, List.of(post(death, true), post(rear, true)), v -> true));
        assertEquals(5, screen.front() - rear.subtract(start).dot(screen.axis()), 1e-6);
    }

    @Test void redFireSupportRecoversBehindScreenRatherThanChasingEast() {
        var death = new Vec3(-9.98, 66, 10.66);
        var goal = death.add(20, 0, 0);
        var screen = CaptainScreen.form(death, goal, FIRE_SUPPORT, List.of(new Ally(death.add(-1, 0, 2), true)));
        assertFalse(screen.behind(death));
        assertTrue(screen.transit(death.add(-1, 0, 0)));
        assertEquals(death.x - 5, screen.aim(goal).x, 1e-6);
    }

    @Test void allDoctrinesFollowAdvancingScreenWithoutEndlessRetreat() {
        for (var doctrine : List.of(ASSAULT, LINE_INFANTRY, FIRE_SUPPORT, OVERWATCH)) {
            var first = CaptainScreen.form(Vec3.ZERO, EAST, doctrine, List.of(fit(8)));
            var post = first.aim(EAST);
            assertTrue(first.behind(post) && post.x > 0);
            var still = CaptainScreen.form(post, EAST, doctrine, List.of(fit(8)));
            assertEquals(post, still.aim(EAST));
            assertTrue(CaptainScreen.form(post, EAST, doctrine, List.of(fit(14))).aim(EAST).x > post.x);
        }
    }

    @Test void woundedReloadingOutOfCommandAndMissingAlliesCannotProvideAScreen() {
        assertNull(CaptainScreen.form(Vec3.ZERO, EAST, OVERWATCH, List.of()));
        assertNull(CaptainScreen.form(Vec3.ZERO, EAST, OVERWATCH, List.of(new Ally(EAST, false), fit(81))));
        assertNull(CaptainScreen.form(Vec3.ZERO, Vec3.ZERO, ASSAULT, List.of(fit(1))));
    }

    @Test void personalDefenceCriticalHealthResourceOwnersAndWithdrawalTakePrecedence() {
        assertTrue(CaptainScreen.eligible(Role.CAPTAIN, true, 1, false, false, 13));
        assertFalse(CaptainScreen.eligible(Role.CAPTAIN, true, 1, false, false, 12));
        assertFalse(CaptainScreen.eligible(Role.CAPTAIN, true, .4, false, false, 20));
        assertFalse(CaptainScreen.eligible(Role.CAPTAIN, true, 1, true, false, 20));
        assertFalse(CaptainScreen.eligible(Role.CAPTAIN, true, 1, false, true, 20));
        assertFalse(CaptainScreen.eligible(Role.CAPTAIN, false, 1, false, false, 20));
        assertFalse(CaptainScreen.eligible(Role.RIFLEMAN, true, 1, false, false, 20));
    }

    @Test void rejectsWallFrontOccupiedAndUnreachableRatherThanAwardingACheapInvalidStation() {
        var screen = CaptainScreen.form(Vec3.ZERO, EAST, OVERWATCH, List.of(fit(10)));
        var aim = screen.aim(EAST);
        var blocked = List.of(new Station(aim, false, true, false, true), new Station(aim, true, false, true, true));
        assertNull(screen.choose(aim, blocked, v -> true));
        assertNull(screen.choose(aim, List.of(post(aim, true)), v -> false));
        var rear = aim.add(0, 0, 2);
        assertEquals(rear, screen.choose(aim, List.of(post(aim, false), post(rear, true)), v -> true));
        assertEquals(aim, screen.choose(aim, List.of(post(aim, false), post(rear, true)), aim::equals));
    }

    @Test void loneFlankerAndDetoursCannotStretchCommandOrCrossFront() {
        var screen = CaptainScreen.form(Vec3.ZERO, EAST, ASSAULT,
                List.of(fit(7), fit(45), new Ally(new Vec3(-79, 0, 0), false)));
        assertEquals(11, screen.front());
        assertTrue(screen.behind(new Vec3(1, 0, 0)));
        assertFalse(screen.behind(new Vec3(1.1, 0, 0)));
        assertFalse(screen.transit(new Vec3(3, 0, 0)));
        assertFalse(CaptainScreen.form(Vec3.ZERO, EAST, ASSAULT, List.of(fit(10))).transit(new Vec3(11, 0, 0)));
    }

    private static Member unit(String id, Role role, double distance, double end, boolean lane) {
        var gun = new Gun(new EngagementBand(19, 30), 30, 30, true, false, false, true);
        return new Member(id, role, 1, gun, new Contact("east", distance, lane, lane, false, false, 0),
                true, 0, end == 0 ? Map.of() : Map.of(Route.FORWARD,
                new Destination(new Foot((int) end, 0, 0), end, 12, true)));
    }

    private static TeamPhasePlan plan(Member captain, Member rifle) {
        var snapshot = new TeamSnapshot(300, true, Posture.FREE, false,
                List.of(captain, rifle, unit("b", Role.RIFLEMAN, 38, 0, false), unit("c", Role.RIFLEMAN, 38, 0, false),
                        unit("d", Role.RIFLEMAN, 38, 0, false)), new Window(true, 160, 10, 10, true),
                Optional.empty(), Feint.DISABLED);
        return TeamPhasePlanner.plan(snapshot).plan().orElseThrow();
    }

    @Test void activeCaptainSupportsRifleInsteadOfTakingPoint() {
        var plan = plan(unit("a", Role.CAPTAIN, 36, 25, true), unit("r", Role.RIFLEMAN, 36, 26, true));
        assertEquals(MOVE, plan.assignments().get("r").duty());
        assertEquals(SUPPRESS, plan.assignments().get("a").duty());
        assertTrue(plan.assignments().get("a").activeFire());
    }

    @Test void cannotPassScreenButCanFollowItToProtectedStation() {
        var captain = unit("a", Role.CAPTAIN, 36, 25, false);
        assertNotEquals(MOVE, plan(captain, unit("r", Role.RIFLEMAN, 27, 0, true)).assignments().get("a").duty());
        assertEquals(MOVE, plan(captain, unit("r", Role.RIFLEMAN, 20, 0, true)).assignments().get("a").duty());
    }

    @Test void aimedFireRequiresActualLaneEvenAtSafeDistance() {
        var rifle = unit("r", Role.RIFLEMAN, 20, 0, true);
        assertEquals(AIMED_FIRE, plan(unit("a", Role.CAPTAIN, 24, 0, true), rifle).assignments().get("a").duty());
        assertFalse(plan(unit("a", Role.CAPTAIN, 24, 0, false), rifle).assignments().get("a").activeFire());
    }

    @Test void onlyDistantBoundCanStillProceedWithRealSupport() {
        var result = plan(unit("a", Role.CAPTAIN, 36, 29, false), unit("r", Role.RIFLEMAN, 35, 0, true));
        assertEquals(MOVE, result.assignments().get("a").duty());
        assertEquals(SUPPRESS, result.assignments().get("r").duty());
        assertTrue(result.assignments().get("r").activeFire());
    }

    @Test void aWorkingSecondLineBeatsABlindWallButDoesNotBypassRouting() {
        var screen = CaptainScreen.form(Vec3.ZERO, EAST, OVERWATCH, List.of(fit(10)));
        var goal = screen.aim(EAST);
        var blind = new Station(goal, true, true, true, false);
        var lane = post(goal.add(0, 0, 2), false);
        assertEquals(lane.feet(), screen.choose(goal, List.of(blind, lane), v -> true));
        assertEquals(goal, screen.choose(goal, List.of(blind, lane), goal::equals));
    }

    @Test void aRearEndpointDoesNotHideAnExposedDetour() {
        var screen = CaptainScreen.form(Vec3.ZERO, EAST, OVERWATCH, List.of(fit(10)));
        var end = new net.minecraft.core.BlockPos(4, 0, 0);
        var goal = Vec3.atBottomCenterOf(end);
        var last = new net.minecraft.world.level.pathfinder.Node(4, 0, 0);
        var exposed = new net.minecraft.world.level.pathfinder.Node(10, 0, 0);
        var direct = new net.minecraft.world.level.pathfinder.Path(List.of(last), end, true);
        var detour = new net.minecraft.world.level.pathfinder.Path(List.of(exposed, last), end, true);
        assertEquals(2, screen.rank(goal, direct));
        assertEquals(0, screen.rank(goal, detour));
        assertEquals(0, detour.getNextNodeIndex());
    }

    @Test void commandRadiusIncludesElevationAndDoesNotExtendToNinety() {
        assertNotNull(CaptainScreen.form(Vec3.ZERO, EAST, ASSAULT, List.of(fit(80))));
        assertNull(CaptainScreen.form(Vec3.ZERO, EAST, ASSAULT, List.of(fit(90))));
        assertNull(CaptainScreen.form(Vec3.ZERO, EAST, ASSAULT, List.of(new Ally(new Vec3(80, 1, 0), true))));
    }

    @Test void absentMemberDoesNotReadTheWorldOrGrantCommand() {
        assertNull(CaptainScreen.capture(null, null, null, null, EAST, true, 42));
        assertSame(EAST, CaptainScreen.adjust(null, null, null, null, EAST, EAST, null, 42));
    }
}
