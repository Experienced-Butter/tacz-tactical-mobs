package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.runtime.SniperTargeting.Lane;
import com.example.tacztactical.runtime.SniperTargeting.Row;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static com.example.tacztactical.runtime.SniperTargeting.*;
import static org.junit.jupiter.api.Assertions.*;

class MultiSniperTargetingTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);
    private static final UUID MAIN = new UUID(1, 1), SIDE = new UUID(1, 2), FAR = new UUID(1, 3);
    private static final Vec3 FRONT = new Vec3(0, 0, 1);

    private static Row row(UUID id, UUID... ids) {
        return new Row(id, List.of(ids).stream().map(enemy -> new Lane(enemy, 0)).toList());
    }

    private static Encounter team() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 3);
        e.target = MAIN;
        e.rival = new UUID(9, 1);
        return e;
    }

    @Test void stablePairKeepsPrimaryAndTakesFlank() {
        var expected = Map.of(A, MAIN, B, SIDE);
        assertEquals(expected, allocate(MAIN, List.of(row(B, MAIN, SIDE), row(A, SIDE, MAIN))));
        assertEquals(expected, allocate(MAIN, List.of(row(A, MAIN, SIDE), row(B, SIDE, MAIN))));
    }

    @Test void constrainedThirdShooterRehomesTwoEarlierClaims() {
        var plan = allocate(MAIN, List.of(row(A, MAIN, SIDE), row(B, SIDE, FAR), row(C, MAIN)));
        assertEquals(Map.of(A, SIDE, B, FAR, C, MAIN), plan);
    }

    @Test void allThreeByThreeVisibilityGraphsOnlySpendOwnedLanesAndMaximiseCoverage() {
        List<UUID> shooters = List.of(A, B, C), enemies = List.of(MAIN, SIDE, FAR);
        for (int mask = 0; mask < 512; mask++) {
            var rows = new ArrayList<Row>();
            for (int i = 0; i < 3; i++) {
                var lanes = new ArrayList<Lane>();
                for (int j = 0; j < 3; j++) if ((mask & 1 << (i * 3 + j)) != 0) lanes.add(new Lane(enemies.get(j), j));
                rows.add(new Row(shooters.get(i), lanes));
            }
            var plan = allocate(MAIN, rows);
            assertEquals(plan.size(), Set.copyOf(plan.values()).size());
            for (var r : rows) if (plan.containsKey(r.shooter()))
                assertTrue(r.lanes().stream().anyMatch(l -> l.target().equals(plan.get(r.shooter()))));
            int best = 0;
            // Enumerate the six full permutations, counting only edges that actually exist.
            for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) if (a != b) {
                int c = 3 - a - b;
                best = Math.max(best, Integer.bitCount(mask & (1 << a | 1 << (3+b) | 1 << (6+c))));
            }
            assertEquals(best < 2 ? 0 : best, plan.size(), "mask " + mask);
        }
    }

    @Test void noOrdersForSingleShooterSingleContactOrAbsentTeamLock() {
        assertTrue(allocate(MAIN, List.of()).isEmpty());
        assertTrue(allocate(MAIN, List.of(row(A, MAIN, SIDE))).isEmpty());
        assertTrue(allocate(MAIN, List.of(row(A, MAIN), row(B, MAIN))).isEmpty());
        assertTrue(allocate(MAIN, List.of(row(A, SIDE), row(B, SIDE))).isEmpty());
        assertTrue(allocate(null, List.of(row(A, MAIN), row(B, SIDE))).isEmpty());
    }

    @Test void freshTargetReplacesLostOneWithoutBorrowingPeerVisibility() {
        assertEquals(SIDE, allocate(MAIN, List.of(row(A, MAIN), row(B, SIDE))).get(B));
        assertTrue(allocate(MAIN, List.of(row(A, MAIN, SIDE), row(B))).isEmpty());
        assertEquals(Map.of(A, FAR, B, MAIN), allocate(MAIN, List.of(row(A, FAR), row(B, MAIN))));
        assertEquals(Map.of(A, SIDE, B, FAR), allocate(MAIN, List.of(row(A, SIDE), row(B, FAR))));
    }

    @Test void fourShootersCoverDistinctLanesAndDoNotReserveSurplus() {
        UUID other = new UUID(1, 4), fourth = new UUID(0, 4);
        var rows = List.of(row(C, MAIN, FAR), row(A, MAIN), row(B, MAIN, SIDE), row(fourth, MAIN, other));
        assertEquals(Map.of(A, MAIN, B, SIDE, C, FAR, fourth, other), allocate(MAIN, rows));
        assertEquals(2, allocate(MAIN, List.of(row(C, MAIN), row(B, SIDE), row(A, MAIN))).size());
    }

    @Test void observableRoleAngleDistanceAndContinuityAffectPreference() {
        double angle = angle(Vec3.ZERO, FRONT, new Vec3(1, 0, 1));
        assertEquals(45, angle, .001);
        assertEquals(0, angle(Vec3.ZERO, null, FRONT));
        double flank = value(Role.RIFLEMAN, 35, angle, false);
        assertTrue(flank > value(Role.RIFLEMAN, 35, 2, false));
        assertTrue(value(Role.CAPTAIN, 35, angle, false) > flank);
        assertTrue(value(Role.SNIPER, 25, 0, false) > value(Role.SNIPER, 50, 0, false));
        var mg = new Lane(FAR, value(Role.MACHINE_GUNNER, 30, 0, false));
        assertEquals(FAR, allocate(MAIN, List.of(row(A, MAIN), new Row(B, List.of(new Lane(SIDE, flank), mg)))).get(B));
        var held = new Lane(SIDE, value(Role.RIFLEMAN, 35, angle, true));
        assertEquals(SIDE, allocate(MAIN, List.of(row(A, MAIN), new Row(B, List.of(held, mg)))).get(B));
    }

    @Test void hiddenBehindAndOutOfRangeAreRejectedBeforeBodyProbe() {
        int range = FireControl.range(Role.SNIPER);
        assertNull(detectablePoint(FRONT, FRONT, 400, 0, range, () -> fail("invisible")));
        assertNull(detectablePoint(FRONT, FRONT.scale(-20), 400, 1, range, () -> fail("behind")));
        assertNull(detectablePoint(FRONT, FRONT, range * range + 1, 1, range, () -> fail("range")));
        assertNull(detectablePoint(FRONT, FRONT, 81 * 81, 1, 100, () -> fail("scan envelope")));
    }

    @Test void blockedAndFriendlyLanesCannotBecomeCandidates() {
        int range = FireControl.range(Role.SNIPER);
        var body = new AABB(-.3, -1, 19.7, .3, 1, 20.3);
        for (var reason : List.of(P0Diagnostics.Lane.ALLY, P0Diagnostics.Lane.BLOCK,
                P0Diagnostics.Lane.UNLOADED, P0Diagnostics.Lane.NOLOS)) {
            assertNull(detectablePoint(FRONT, FRONT.scale(20), 400, 1, range,
                    () -> FireControl.selectVisiblePoint(Vec3.ZERO, body, range, true, x -> reason, null)));
        }
        assertEquals(body.getCenter(), detectablePoint(FRONT, FRONT.scale(20), 400, 1, range,
                () -> FireControl.selectVisiblePoint(Vec3.ZERO, body, range, true, x -> P0Diagnostics.Lane.PASS, null)));
    }

    @Test void movingEmptyReloadingHurtMissingAndNonSniperCannotClaim() {
        var e = team();
        var m = e.add(A, Role.SNIPER);
        m.needsDraw = false;
        assertTrue(available(m, true, false, 30));
        assertFalse(available(m, false, false, 30));
        assertFalse(available(m, true, true, 30));
        m.reloadStarted = 10;
        assertFalse(available(m, true, false, 30));
        m.reloadStarted = -1;
        m.hurtUntil = 31;
        assertFalse(available(m, true, false, 30));
        m.missingSince = 32;
        assertFalse(available(m, true, false, 33));
        assertFalse(available(e.add(B, Role.RIFLEMAN), true, false, 30));
    }

    @Test void actualFriendlyBearingProtectsDifferentSectorAtCandidatePerch() {
        var peer = new SniperCoordinator.Peer(Vec3.ZERO, null, 0, false);
        var crossing = new Vec3(5, 0, 0);
        var target = new Vec3(5, 1.5, 30);
        assertFalse(new SniperCoordinator(List.of(peer)).conflicts(crossing, target, 1.5));
        var guarded = new SniperCoordinator(List.of(peer.guarding(new Vec3(30, 0, 0))));
        assertTrue(guarded.conflicts(crossing, target, 1.5));
        assertFalse(guarded.conflicts(new Vec3(5, 0, 5), target, 1.5));
        assertEquals(0, guarded.sector(new Vec3(0, 1.5, 0), new Vec3(30, 1.5, 0), 1.5));
        assertTrue(guarded.sector(new Vec3(5, 1.5, 0), target, 1.5) > 0);
    }

    @Test void onlyActualSameVictimSuccessStaggersThePartner() {
        var e = team();
        var a = e.add(A, Role.SNIPER);
        var b = e.add(B, Role.SNIPER);
        a.sniper.volley.afterAttempt(SIDE, 10, false, 1, 1);
        assertFalse(b.sniper.volley.defer(e, b, SIDE, 11, false, id -> true));
        a.sniper.volley.afterAttempt(SIDE, 11, false, 1, 2);
        assertFalse(b.sniper.volley.defer(e, b, 12, false, id -> true));
        assertTrue(b.sniper.volley.defer(e, b, SIDE, 12, false, id -> true));
        assertFalse(b.sniper.volley.defer(e, b, SIDE, 17, false, id -> true));
        assertEquals(MAIN, e.target);
    }

    @Test void adviceIsEphemeralPrivateAndNotAnObservationOrReceipt() {
        var e = team();
        var other = team();
        var m = e.add(A, Role.SNIPER);
        var slot = m.sniper.targeting;
        slot.remember(e, 7, SIDE);
        assertEquals(SIDE, slot.recommendation(e, 7));
        assertNull(slot.recommendation(e, 8));
        assertNull(other.add(A, Role.SNIPER).sniper.targeting.recommendation(other, 7));
        assertEquals(MAIN, e.target);
        assertNull(m.sight);
        assertEquals(0, m.shots);
        assertFalse(e.cover.knows(SIDE, 7));
        assertFalse(m.defence.owns(SIDE, 7));
        e.target = FAR;
        assertNull(slot.recommendation(e, 7));
        e.target = MAIN;
        e.rival = new UUID(9, 2);
        assertNull(slot.recommendation(e, 7));
    }

    @Test void privateAimRequiresContinuousSightAndFreshRaiseAfterSwitch() {
        var defence = team().add(A, Role.SNIPER).defence;
        defence.trackClose(SIDE, FRONT, 10);
        assertFalse(defence.owns(SIDE, 10));
        defence.raised(10);
        assertTrue(defence.owns(SIDE, 10));
        assertEquals(1, defence.trackClose(SIDE, FRONT.scale(2), 11), .001);
        assertTrue(defence.owns(SIDE, 11));
        defence.trackClose(FAR, FRONT, 12);
        assertFalse(defence.owns(FAR, 12));
        defence.raised(12);
        defence.trackClose(FAR, FRONT, 14);
        assertFalse(defence.owns(FAR, 14));
    }
}
