package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StalemateFollowupTest {
    private static final Vec3 START = new Vec3(-18.50, 69, -116.60);
    private static final Vec3 REPORT = new Vec3(-8.49, 69.66, -67.41);
    private static final Vec3 R91 = new Vec3(-17.55, 69, -111.91);
    private final UUID id = UUID.randomUUID();
    private final Encounter team = new Encounter(id, START, 7, id,
            new Encounter(id, START, 7).doctrine, true);
    private final StalemateBreaker breaker = team.breaker;

    private Encounter.Member add(Role role) {
        var member = team.add(UUID.randomUUID(), role);
        member.needsDraw = false;
        return member;
    }

    @Test void r91ReturnIsNotARefugeUntilLeaseExpiresAndDoesNotFreezeOtherGuns() {
        var gun = add(Role.RIFLEMAN);
        var ally = add(Role.MACHINE_GUNNER);
        assertEquals("short_safe_endpoint", breaker.arrived(gun.id, START, R91, REPORT, 7741));
        var refuge = new Vec3(-18.50, 69, -116.50);
        assertFalse(breaker.permitsRefuge(team, gun, REPORT, refuge, 7742));
        assertTrue(breaker.permitsRefuge(team, ally, REPORT, refuge, 7742));
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, R91.add(1, 0, 1), 7743));
        assertFalse(breaker.permitsRefuge(team, gun, REPORT, refuge, 7988));
        assertFalse(breaker.permitsRefuge(team, gun, REPORT, refuge, 7741 + StalemateBreaker.FRONT_TICKS - 1));
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, refuge, 7741 + StalemateBreaker.FRONT_TICKS));
        assertFalse(breaker.owns(gun.id));
        assertEquals(0, gun.shots);
        assertSame(START, team.anchor);
    }

    @Test void consecutiveQuietWindowsAdvanceFromActualFeetRatherThanTheOldRefuge() {
        var gun = add(Role.CAPTAIN);
        assertTrue(team.loneCaptain(true));
        Vec3 feet = START;
        int tick = 0;
        breaker.sample(gun.id, feet, 24, 0);
        for (int step = 0; step < 3; step++) {
            for (int i = 1; i <= 200; i++) {
                breaker.sample(gun.id, feet, 24, 0);
                assertEquals(i == 200, breaker.due(++tick, true));
            }
            var g = StalemateBreaker.landings(feet, REPORT).getFirst();
            var center = new Vec3(g.x() + .5, feet.y, g.z() + .5);
            var at = center.add(feet.subtract(center).normalize().scale(.45));
            assertEquals(BlockPos.containing(center), BlockPos.containing(at));
            assertTrue(at.subtract(feet).horizontalDistance() >= 5);
            assertEquals("arrived", breaker.arrived(gun.id, feet, at, REPORT, tick));
            assertEquals(200, breaker.idleTicks(), "receipt alone is not displacement");
            assertFalse(breaker.permitsRefuge(team, gun, REPORT, feet, tick + 1));
            feet = at;
            breaker.sample(gun.id, feet, 24, 0);
            assertFalse(breaker.due(++tick, true));
            assertEquals(0, breaker.idleTicks());
        }
        assertTrue(START.subtract(REPORT).horizontalDistance() - feet.subtract(REPORT).horizontalDistance() > 14);
    }

    @Test void fullLandingsAbsorbNavigationToleranceAndShortFallbackIsFarthestFirst() {
        for (int i = 0; i < 360; i += 5) {
            double angle = Math.toRadians(i);
            var from = START.add(.37 * Math.cos(angle), 0, .41 * Math.sin(angle));
            var target = from.add(40 * Math.cos(angle), 14, 40 * Math.sin(angle));
            var goals = StalemateBreaker.landings(from, target);
            assertTrue(goals.getFirst().distance() - CheckedWalk.ARRIVAL_RADIUS >= 5);
            double last = Double.POSITIVE_INFINITY;
            for (var g : goals) {
                assertTrue(g.distance() <= 6.5 && g.forward() >= .8 * g.distance());
                if (g.distance() < 5 + CheckedWalk.ARRIVAL_RADIUS) {
                    assertTrue(g.distance() <= last);
                    last = g.distance();
                } else assertEquals(Double.POSITIVE_INFINITY, last);
            }
        }
        assertTrue(StalemateBreaker.landings(START, null).isEmpty());
        assertTrue(StalemateBreaker.landings(START, START.add(0, 20, 0)).isEmpty());
    }

    @Test void tinyVerticalOrBackwardDisplacementDoesNotInstallAFront() {
        var gun = add(Role.RIFLEMAN);
        for (var move : List.of(START.add(0, 10, 0), START.add(0, 0, .1), START.add(0, 0, -6))) {
            assertEquals("no_forward_gain", breaker.arrived(gun.id, START, move, REPORT, 200));
            assertTrue(breaker.permitsRefuge(team, gun, REPORT, START.add(0, 0, -9), 201));
        }
    }

    @Test void ownDamageAndFireReleaseButAllyFireOnlyResetsTeamClock() {
        var gun = add(Role.RIFLEMAN);
        var ally = add(Role.MACHINE_GUNNER);
        breaker.sample(gun.id, R91, 24, 0);
        breaker.sample(ally.id, START, 24, 0);
        breaker.arrived(gun.id, START, R91, REPORT, 200);
        breaker.sample(ally.id, START, 24, 1);
        assertFalse(breaker.permitsRefuge(team, gun, REPORT, START, 201));
        breaker.sample(gun.id, R91, 24, 1);
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, START, 202));
        breaker.arrived(gun.id, START, R91, REPORT, 400);
        breaker.sample(gun.id, R91, 23, 1);
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, START, 401));
    }

    @Test void reloadChangedThreatAndWithdrawalAreNeverPinned() {
        var gun = add(Role.MACHINE_GUNNER);
        breaker.arrived(gun.id, START, R91, REPORT, 200);
        gun.reloadStarted = 201;
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, START, 201));
        gun.reloadStarted = -1;
        breaker.arrived(gun.id, START, R91, REPORT, 210);
        breaker.expireFront(team, gun, null, 211);
        assertFalse(breaker.permitsRefuge(team, gun, REPORT, START, 212));
        gun.reloadStarted = 213;
        breaker.expireFront(team, gun, null, 213);
        gun.reloadStarted = -1;
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, START, 240));
        breaker.arrived(gun.id, START, R91, REPORT, 300);
        team.threatUntil = 310;
        breaker.expireFront(team, gun, REPORT, 301);
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, START, 311));
        breaker.arrived(gun.id, START, R91, REPORT, 400);
        assertTrue(breaker.permitsRefuge(team, gun, REPORT.add(9, 0, 0), START, 401));
        breaker.arrived(gun.id, START, R91, REPORT, 600);
        team.withdrawn = true;
        assertTrue(breaker.permitsRefuge(team, gun, REPORT, START, 601));
    }

    @Test void fiveSurvivorsRotateOnlyLongGunsAndNeverReserveTheRetry() {
        var first = add(Role.RIFLEMAN);
        var captain = add(Role.CAPTAIN);
        add(Role.SHOTGUNNER);
        var machine = add(Role.MACHINE_GUNNER);
        var last = add(Role.RIFLEMAN);
        Predicate<Encounter.Member> ready = m -> StalemateBreaker.available(m, true, false, 25);
        assertEquals(captain.id, StalemateBreaker.nextChoice(team, first.id, 1, ready));
        assertEquals(machine.id, StalemateBreaker.nextChoice(team, captain.id, 1, ready));
        assertEquals(last.id, StalemateBreaker.nextChoice(team, machine.id, 1, ready));
        assertNull(StalemateBreaker.nextChoice(team, last.id, 1, ready));
        assertNull(StalemateBreaker.nextChoice(team, first.id, 2, ready));
        captain.needsDraw = true;
        machine.reloadStarted = 42;
        assertEquals(last.id, StalemateBreaker.nextChoice(team, first.id, 1, ready));
        assertFalse(StalemateBreaker.available(last, true, true, 30));
        assertFalse(StalemateBreaker.available(last, true, false, 0));
    }

    @Test void healthyMp5SurvivorAndSniperStayOutOfLongGunOffers() {
        var close = add(Role.ASSAULTER);
        assertFalse(StalemateBreaker.available(close, true, false, 30));
        int offers = 0, logs = 0;
        for (int t = 1; t <= 7360; t++) {
            breaker.sample(close.id, START, 24, 0);
            if (breaker.due(t, true)) {
                offers++;
                if (breaker.logDenial("no_eligible_gunner", t)) logs++;
            }
        }
        assertEquals(180, offers);
        assertEquals(18, logs);
        assertEquals(7360, breaker.idleTicks());
        assertTrue(breaker.logDenial("no_safe_route", 7361));
        assertFalse(breaker.logDenial("no_safe_route", 7401));
        assertFalse(StalemateBreaker.available(add(Role.SNIPER), true, false, 5));
    }

    @Test void checkedWalkRejectsBlockedSidesHotInteriorOccupiedGoalAndOverBudgetLeg() {
        var start = new BlockPos(0, 69, 0);
        var diagonal = start.offset(1, 0, 1);
        var goal = diagonal.offset(1, 0, 0);
        var path = List.of(start, diagonal, goal);
        assertTrue(CheckedWalk.validSteps(start, goal, 0, path.size(), path::get, p -> true, 9));
        for (var blocked : List.of(diagonal, goal, start.offset(1, 0, 0), start.offset(0, 0, 1))) {
            assertFalse(CheckedWalk.validSteps(start, goal, 0, path.size(), path::get, p -> !blocked.equals(p), 9));
        }
        assertFalse(CheckedWalk.validSteps(start, goal, 0, path.size(), path::get, p -> true, 2));
        assertFalse(CheckedWalk.validSteps(start, goal, 0, 2, path::get, p -> true, 9));
        assertFalse(CheckedWalk.validSteps(start, goal, 2, 3, path::get, p -> true, 9));
        assertFalse(CheckedWalk.validSteps(start, start.above(2), 0, 1, i -> start.above(2), p -> true, 9));
    }
}
