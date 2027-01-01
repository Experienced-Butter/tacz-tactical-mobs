package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.team.TeamPhasePlan.Duty;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static com.example.tacztactical.runtime.SupportStation.*;
import static com.example.tacztactical.runtime.SupportStation.Mode.RELAY;
import static org.junit.jupiter.api.Assertions.*;

class SupportCohesionTest {
    private static final UUID CAPTAIN = new UUID(1, 1), FOCUS = new UUID(1, 2);
    private static final Vec3 EYE = new Vec3(0, 1.66, 0);
    private static Vec3 at(double x, double z) { return new Vec3(x, 56, z); }
    private static Vec3 ground(Vec3 p) { return at(Math.floor(p.x) + .5, Math.floor(p.z) + .5); }

    @Test void sustainedFireDoesNotPreventABoundButStaleOrUsefulPostsDo() {
        var contact = new Contact();
        for (int t = 0; t < 40; t++) {
            contact.tick(t, CAPTAIN, true, 5 + t / 4, false);
            assertEquals(t >= FOLLOW, contact.relay(t, 12, false));
            assertNull(contact.mode(t, true, false, true));
        }
        assertFalse(contact.relay(39, 9.99, false));
        assertFalse(contact.relay(39, Double.POSITIVE_INFINITY, false));
        assertFalse(contact.relay(39, 45, true));
        contact.tick(40, CAPTAIN, false, 15, false);
        assertFalse(contact.relay(40, 45, false));
        contact.tick(41, CAPTAIN, true, 15, false);
        assertFalse(contact.relay(41, 45, false));
    }

    @Test void r61BlueAndRedReachDirectRangeWithoutPassingTheirScreen() {
        bound(at(19.33, 107.50), at(17.05, 42.05), at(19.34, 108.51), at(7.46, 60.55), 46);
        bound(at(20.59, 96.20), at(15.38, 40.52), at(19.34, 108.51), at(4.43, 52.49), 42);
        // Red's recorded shooting position with a synthetic, still fit forward element.
        bound(at(22.37, 47.26), at(21.65, 106.50), at(12, 48), at(14, 75), 42);
    }

    private static void bound(Vec3 feet, Vec3 target, Vec3 captain, Vec3 screen, int range) {
        var report = target.add(EYE);
        var limits = LongGunStandoff.limits(feet, report, range, captain, List.of(screen), List.of());
        assertTrue(feet.distanceTo(target) > range);
        var route = find(RELAY, feet, feet.add(EYE), report, range, limits, SupportCohesionTest::ground,
                v -> false, eye -> true, Function.identity());
        assertNotNull(route);
        assertEquals(route.goal(), route.path());
        assertTrue(route.goal().distanceTo(target) < range);
        assertTrue(screen.subtract(route.goal()).dot(limits.front()) >= 2);
        assertTrue(feet.distanceTo(route.goal()) <= 24);
    }

    @Test void chooseShoulderNotRejectedFaceOrBlockedLaneEvenWhenAlreadyInRange() {
        var feet = at(0.5, 0.5);
        var point = at(.5, 41.5).add(EYE);
        var limits = LongGunStandoff.limits(feet, point, 42, feet, List.of(at(.5, 25)), List.of());
        var route = find(RELAY, feet, feet.add(EYE), point, 42, limits,
                p -> p.x < 0 ? null : p, p -> p.x > 2, eye -> eye.x > 3, Function.identity());
        assertNotNull(route);
        assertEquals(4.5, route.goal().x);
        assertTrue(route.goal().z > 3);
        assertNull(find(RELAY, feet, feet.add(EYE), point, 42, limits,
                p -> null, p -> true, p -> true, Function.identity()));
        assertNull(find(RELAY, feet, feet.add(EYE), point, 42, limits,
                Function.identity(), p -> true, p -> false, Function.identity()));
    }

    @Test void noPathAndIncapacitatedLeadFailClosed() {
        var feet = at(.5, 0);
        var report = at(.5, 57).add(EYE);
        var line = LongGunStandoff.limits(feet, report, 42, feet, List.of(at(.5, 35)), List.of());
        assertNull(find(RELAY, feet, feet.add(EYE), report, 42, screened(line, 12),
                Function.identity(), g -> true, e -> true, Function.identity()));
        var calls = new AtomicInteger();
        assertNull(find(RELAY, feet, feet.add(EYE), report, 42, line,
                Function.identity(), g -> true, e -> true, g -> { calls.incrementAndGet(); return null; }));
        assertEquals(MAX_PATHS, calls.get());
        assertNull(find(RELAY, feet, feet.add(EYE), null, 42, line,
                Function.identity(), g -> true, e -> true, Function.identity()));
    }

    @Test void onlyCurrentSpareWatchWithIndependentLiveFloorMayMove() {
        for (var duty : Duty.values()) assertEquals(duty == Duty.OVERWATCH, spare(duty, true, true));
        assertFalse(spare(Duty.OVERWATCH, false, true));
        assertFalse(spare(Duty.OVERWATCH, true, false));
        assertFalse(spare(null, true, true));
        var category = Perception.classify("tacz:m4a1");
        assertTrue(eligible(Role.RIFLEMAN, category, true, true, true, 30, false));
        assertFalse(eligible(Role.RIFLEMAN, category, true, false, true, 30, false));
        assertFalse(eligible(Role.RIFLEMAN, category, true, true, true, 0, false));
        assertFalse(eligible(Role.RIFLEMAN, category, true, true, true, 30, true));
        assertFalse(eligible(Role.CAPTAIN, category, true, true, true, 30, false));
    }

    @Test void approachingRifleAndStaticMachineGunShareActualCoverBudget() {
        var mover = new CoveringFire.Gun(new UUID(2, 1), Role.RIFLEMAN, Perception.classify("tacz:m4a1"),
                30, 30, true, false, true, true, false);
        var anchor = new CoveringFire.Gun(new UUID(2, 2), Role.MACHINE_GUNNER, Perception.classify("tacz:m249"),
                75, 75, true, true, true, true, false);
        var point = at(17.05, 42.05).add(EYE);
        var report = new CoveringFire.Report(FOCUS, point, 10);
        var step = new CoveringFire.Stride(MovementState.WALK, false, true, at(20.59, 96.20), at(20.59, 95.90));
        var budget = new CoveringFire();
        assertTrue(step.advancingTo(point));
        var cover = budget.offer(anchor, at(19.33, 107.5).add(EYE), 46, FOCUS, report, 10, mover::id, ray -> true);
        assertNotNull(cover);
        assertEquals("COVERING_FIRE", cover.source());
        assertFalse(budget.record(cover, null));
        assertTrue(budget.record(cover, FireControl.Outcome.SHOT));
        assertNull(budget.walking(mover, step, step.feet().add(EYE), 42, FOCUS, report, 11, anchor::id, ray -> true));
        assertNull(budget.walking(mover, step, step.feet().add(EYE), 42, FOCUS, report, 15, () -> null, ray -> true));
        var walk = budget.walking(mover, step, step.feet().add(EYE), 42, FOCUS, report, 15, anchor::id, ray -> true);
        assertNotNull(walk);
        assertEquals("WALKING_FIRE", walk.source());
        assertTrue(budget.record(walk, FireControl.Outcome.SHOT));
        assertFalse(budget.record(walk, FireControl.Outcome.SHOT));
    }
}
