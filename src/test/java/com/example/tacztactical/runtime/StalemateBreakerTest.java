package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StalemateBreakerTest {
    private final UUID id = UUID.randomUUID();
    private final Encounter e = new Encounter(id, Vec3.ZERO, 7);
    private final StalemateBreaker clock = e.breaker;

    @Test void twoSidesReachExactlyTwoHundredIndependently() {
        var enemy = new Encounter(UUID.randomUUID(), Vec3.ZERO, 7).breaker;
        for (int t = 1; t <= 200; t++) {
            enemy.sample(id, Vec3.ZERO, 20, t / 25);
            assertFalse(enemy.due(t, true));
            assertEquals(t == 200, clock.due(t, true));
            assertFalse(clock.due(t, true));
        }
        assertEquals(0, enemy.idleTicks());
        assertEquals(200, clock.idleTicks());
    }

    @Test void failedOfferBacksOffButActualProgressRequiresAnotherTenSeconds() {
        for (int t = 1; t <= 240; t++) {
            clock.sample(id, Vec3.ZERO, 20, 0);
            assertEquals(t == 200 || t == 240, clock.due(t, true));
        }
        clock.sample(id, new Vec3(.25, 0, 0), 20, 0);
        for (int t = 241; t <= 441; t++) assertEquals(t == 441, clock.due(t, true));
    }

    @Test void adsMoveIntentVerticalBobAndJitterAreNotReactions() {
        var m = e.add(id, Role.RIFLEMAN);
        for (int t = 1; t <= 200; t++) {
            m.aimSince = t;
            m.aiming = !m.aiming;
            m.nextMove = m.nextShot = t + 2;
            clock.sample(id, new Vec3(t % 2 * .02, t % 3, 0), 20, m.shots);
            assertEquals(t == 200, clock.due(t, true));
        }
    }

    @Test void fireDamageDeathAndSlowMovementEachReset() {
        var sniper = e.add(id, Role.SNIPER);
        var ally = e.add(UUID.randomUUID(), Role.MACHINE_GUNNER);
        for (int t = 1; t <= 650; t++) {
            clock.sample(sniper.id, Vec3.ZERO, 20, t >= 150 ? 1 : 0);
            clock.sample(ally.id, new Vec3(0, 0, Math.clamp((t - 445) * .05, 0, .25)), t >= 300 ? 19 : 20, 0);
            if (t == 600) clock.casualty();
            assertFalse(clock.due(t, true));
            assertEquals(t % 150, clock.idleTicks());
        }
    }

    @Test void inactiveAndMissingSamplesNeverCreditWallClockTime() {
        assertFalse(StalemateBreaker.fighting(e));
        for (int t = 1; t <= 500; t++) assertFalse(clock.due(t, t % 190 != 0));
        assertFalse(clock.due(1000, true));
        assertEquals(1, clock.idleTicks());
        assertFalse(clock.due(1001, false));
        assertEquals(0, clock.idleTicks());
    }

    @Test void onlyRecentReportedLociCanGuideTheWalkNeverFire() {
        e.target = UUID.randomUUID();
        assertNull(StalemateBreaker.direction(e, 200));
        e.lastSeen = new Vec3(-40, 65, 5);
        e.seenAt = 1;
        assertEquals(e.lastSeen, StalemateBreaker.direction(e, 201));
        assertNull(SniperPositioner.report(e, 201));
        assertNull(StalemateBreaker.direction(e, 282));
        assertNull(StalemateBreaker.direction(e, 0));
        assertEquals(1, e.seenAt);
    }

    @Test void eligibleLongGunsIncludeSoloCaptainButExcludeSpecialistEmptyAndLocked() {
        for (var role : List.of(Role.CAPTAIN, Role.RIFLEMAN, Role.MACHINE_GUNNER)) {
            var m = e.add(UUID.randomUUID(), role);
            m.needsDraw = false;
            if (role == Role.CAPTAIN) assertTrue(e.loneCaptain(true));
            assertTrue(StalemateBreaker.available(m, true, false, 1), role.toString());
            assertFalse(StalemateBreaker.available(m, false, false, 10));
            assertFalse(StalemateBreaker.available(m, true, true, 10));
            assertFalse(StalemateBreaker.available(m, true, false, 0));
            m.reloadStarted = 1;
            assertFalse(StalemateBreaker.available(m, true, false, 10));
        }
        for (var role : List.of(Role.SNIPER, Role.SHOTGUNNER)) {
            var m = e.add(UUID.randomUUID(), role);
            m.needsDraw = false;
            assertFalse(StalemateBreaker.available(m, true, false, 5));
        }
    }

    @Test void horizontalProjectionSelectsFiveOrLongestRemainingForwardStep() {
        var start = new Vec3(-2.5, 60, .5);
        var goals = StalemateBreaker.goals(start, new Vec3(80, 105, .5));
        assertEquals(new StalemateBreaker.Goal(2, 0, 5, 5), goals.getFirst());
        assertTrue(goals.stream().allMatch(g -> g.forward() > 0 && g.distance() <= 5.5));
        var bounded = goals.stream().filter(g -> g.z() == 0 && g.x() <= 0).findFirst().orElseThrow();
        assertEquals(3, bounded.distance());
        assertTrue(goals.stream().noneMatch(g -> g.x() <= -3));
        assertTrue(StalemateBreaker.goals(start, null).isEmpty());
        assertTrue(StalemateBreaker.goals(start, start.add(0, 30, 0)).isEmpty());
    }

    @Test void diagonalGoalsUseTheActualFractionalOrigin() {
        var start = new Vec3(3.9, 60, -12.7);
        var g = StalemateBreaker.goals(start, start.add(-10, 2, -10)).getFirst();
        assertEquals(5, g.distance(), .5);
        assertTrue(g.forward() > 4.4);
        assertEquals(Math.hypot(g.x() + .5 - start.x, g.z() + .5 - start.z), g.distance(), .00001);
    }
}
