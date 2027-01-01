package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.cover.CoverTactics.Foot;
import com.example.tacztactical.core.cover.CoverTactics.Point;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static com.example.tacztactical.runtime.SupportStation.Mode.*;
import static com.example.tacztactical.runtime.SupportStation.*;
import static org.junit.jupiter.api.Assertions.*;

class SupportStationTest {
    private static final UUID CAPTAIN = new UUID(1, 1);
    private static final Vec3 EYE = new Vec3(0, 1.6, 0);
    private static Vec3 at(double x, double z) { return new Vec3(x, 56, z); }
    private static Vec3 cell(Vec3 v) { return at(Math.floor(v.x) + .5, Math.floor(v.z) + .5); }

    @Test void r53After908NoFitScreenAndNoNeedForAnIncapacitatedRole() {
        var c = new Contact();
        for (int t = 908; t < 988; t++) {
            c.tick(t, CAPTAIN, true, 23, false);
            assertNull(c.mode(t, false, true, true));
        }
        c.tick(988, CAPTAIN, true, 23, false);
        var mode = c.mode(988, false, true, true);
        assertEquals(STALEMATE, mode);
        var feet = at(-2.76, 50.88);
        var report = at(19, 107).add(EYE);
        var limits = LongGunStandoff.limits(feet, report, 42, at(11.49, 49.73), List.of(), List.of());
        var route = find(mode, feet, feet.add(EYE), report, 42, limits, SupportStationTest::cell,
                goal -> false, eye -> eye.x > 2, Function.identity());
        assertNotNull(route);
        assertEquals(route.goal(), route.path());
        assertTrue(feet.distanceTo(route.goal()) > CoverField.MAX_TRAVEL);
        assertTrue(route.goal().add(EYE).distanceTo(report) < 42);
        assertTrue(route.goal().z > 65 && route.goal().z < 78);
    }

    @Test void firstBoundNeedsLivingScreenAndUnfiredOutOfRangeGun() {
        var c = new Contact();
        for (int t = 0; t <= 8; t++) c.tick(t, CAPTAIN, true, 0, false);
        assertNull(c.mode(8, false, true, true));
        assertNull(c.mode(8, true, true, false));
        assertNull(c.mode(8, true, false, true));
        var mode = c.mode(8, true, true, true);
        assertEquals(FOLLOW_SCREEN, mode);
        var feet = at(23.45, 52.23);
        var report = at(20, 105).add(EYE);
        var limits = LongGunStandoff.limits(feet, report, 46, at(11, 50), List.of(at(12, 65)), List.of());
        var route = find(mode, feet, feet.add(EYE), report, 46, limits, SupportStationTest::cell,
                p -> false, p -> true, Function.identity());
        assertNotNull(route);
        assertTrue(route.goal().z < 64 && route.goal().add(EYE).distanceTo(report) < 46);
        assertTrue(limits.permits(route.goal()));
    }

    @Test void r52DeadOrRetreatedAssaultCanBeReplacedAtAUsefulShoulder() {
        var feet = at(8.5, 48.5);
        var report = at(8.5, 107.5).add(EYE);
        var limits = LongGunStandoff.limits(feet, report, 42, at(11, 50), List.of(), List.of());
        var chosen = find(STALEMATE, feet, feet.add(EYE), report, 42, limits, SupportStationTest::cell,
                g -> g.x == 12.5, eye -> eye.x > 9, Function.identity());
        assertNotNull(chosen);
        assertEquals(12.5, chosen.goal().x);
        assertTrue(chosen.goal().z > 65 && chosen.goal().add(EYE).distanceTo(report) <= 42);
    }

    @Test void reportsExpireAndRealShotsOrIncomingFireResetSilence() {
        var c = new Contact();
        for (int t = 0; t <= 160; t++) {
            c.tick(t, CAPTAIN, t != 150, t < 70 ? 1 : 2, t == 130);
            assertNull(c.mode(t, false, false, true));
        }
        c.tick(250, CAPTAIN, true, 2, false);
        assertNull(c.mode(250, false, true, true));
        c.tick(251, null, true, 2, false);
        assertNull(c.mode(251, true, true, true));
    }

    @Test void wallUnloadedNoPathAndFiniteBudget() {
        var feet = at(0, 51);
        var report = at(0, 107).add(EYE);
        var limits = LongGunStandoff.limits(feet, report, 42, feet, List.of(), List.of());
        var calls = new AtomicInteger();
        Function<Vec3, Vec3> blocked = g -> { calls.incrementAndGet(); return null; };
        assertNull(find(STALEMATE, feet, feet.add(EYE), null, 42, limits, Function.identity(), g -> true, e -> true, blocked));
        assertNull(find(STALEMATE, feet, feet.add(EYE), report, 42, limits, g -> null, g -> true, e -> true, blocked));
        assertNull(find(STALEMATE, feet, feet.add(EYE), report, 42, limits, Function.identity(), g -> true, e -> false, blocked));
        assertEquals(0, calls.get());
        assertNull(find(STALEMATE, feet, feet.add(EYE), report, 42, limits, Function.identity(), g -> true, e -> true, blocked));
        assertEquals(MAX_PATHS, calls.get());
    }

    @Test void r51NoShortcutPastReportedCloserAssaulterForEitherGun() {
        var rear = at(18, 107).add(EYE);
        var near = new Point(12.40, 56.45, 84.75);
        for (int range : new int[]{42, 46}) {
            var feet = at(18.5, 55.41);
            var limits = LongGunStandoff.limits(feet, rear, range, null, List.of(at(18, 74)), List.of(near));
            assertNull(find(STALEMATE, feet, feet.add(EYE), rear, range, limits, SupportStationTest::cell,
                    p -> false, p -> true, Function.identity()));
        }
    }

    @Test void dutiesHealthWeaponAndCommandVeto() {
        assertTrue(eligible(Role.RIFLEMAN, WeaponCategory.MID, true, true, true, 30, false));
        assertFalse(eligible(Role.MACHINE_GUNNER, WeaponCategory.MID, false, true, true, 75, false));
        assertFalse(eligible(Role.RIFLEMAN, WeaponCategory.MID, true, false, true, 30, false));
        assertFalse(eligible(Role.RIFLEMAN, WeaponCategory.MID, true, true, false, 30, false));
        assertFalse(eligible(Role.RIFLEMAN, WeaponCategory.MID, true, true, true, 0, false));
        assertFalse(eligible(Role.RIFLEMAN, WeaponCategory.MID, true, true, true, 30, true));
        assertFalse(eligible(Role.CAPTAIN, WeaponCategory.MID, true, true, true, 30, false));
        assertFalse(eligible(Role.ASSAULTER, WeaponCategory.CLOSE, true, true, true, 30, false));
        var flank = new CommandState(OrderType.FLANK, 0, 10, 500);
        assertFalse(authority(10, flank, Tempo.PRESSURE, true));
        assertTrue(authority(11, flank, Tempo.PRESSURE, true));
        assertFalse(authority(11, flank, Tempo.DEFENSIVE, true));
        assertFalse(authority(11, new CommandState(OrderType.HOLD, 0, 0, 500), Tempo.PRESSURE, false));
    }

    @Test void stationDoesNotReleaseReplacementMoveOrCqbExit() {
        var slots = new CoverOccupancy();
        var id = new UUID(2, 1);
        var f = new Foot(3, 56, 68);
        assertTrue(slots.claim(CAPTAIN, id, CoverOccupancy.STATION, f, 0));
        assertFalse(slots.claim(CAPTAIN, new UUID(2, 2), CoverOccupancy.STATION, new Foot(20, 56, 70), 0));
        assertTrue(slots.claim(CAPTAIN, id, "formal", f, 1));
        slots.releaseStation(CAPTAIN, id, f);
        assertTrue(slots.owns(CAPTAIN, id, f, false, 2));
        assertTrue(slots.claim(CAPTAIN, id, null, f, 3));
        slots.releaseStation(CAPTAIN, id, f);
        assertTrue(slots.owns(CAPTAIN, id, f, true, 4));
    }
}
