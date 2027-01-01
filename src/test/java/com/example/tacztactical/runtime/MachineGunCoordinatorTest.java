package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.example.tacztactical.runtime.MachineGunCoordinator.*;
import static org.junit.jupiter.api.Assertions.*;

class MachineGunCoordinatorTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);
    private static final UUID TARGET = new UUID(1, 1);
    private static final Vec3 FEET = new Vec3(8.5, 56, 48.5), EYE = new Vec3(0, 1.6, 0);
    private static final Vec3 REPORT = new Vec3(8.5, 56, 107.5).add(EYE);
    private static final Peer READY = new Peer(B, new Vec3(8.5, 56, 66.5), false, true);
    private static final Peer EMPTY = new Peer(B, READY.feet(), true, false);
    private static final Peer MOVING = new Peer(B, READY.feet(), false, false);
    private final MachineGunCoordinator board = new MachineGunCoordinator();

    @Test void twelveMembersAreNotCollapsedByRoleAndCasualtiesDropImmediately() {
        UUID team = new UUID(8, 9);
        var e = new Encounter(team, Vec3.ZERO, 12, team, TacticalDoctrine.defaultDoctrine(), true);
        e.rival = TARGET;
        var captain = e.add(new UUID(1, 0), Role.CAPTAIN);
        for (int i = 1; i <= 8; i++) e.add(new UUID(2, i), i < 3 ? Role.SNIPER : Role.RIFLEMAN);
        assertFalse(paired(e, captain));
        var a = e.add(A, Role.MACHINE_GUNNER);
        assertFalse(paired(e, a));
        var b = e.add(B, Role.MACHINE_GUNNER);
        assertTrue(paired(e, a));
        assertTrue(paired(e, b));
        var c = e.add(C, Role.MACHINE_GUNNER);
        assertEquals(12, e.members.size());
        assertEquals(2, e.members.values().stream().filter(m -> partner(A, m)).count());
        assertTrue(e.maneuverRoster().containsAll(List.of(A, B, C)));
        assertFalse(paired(e, captain));
        e.members.remove(B);
        assertFalse(paired(e, b));
        assertTrue(paired(e, a));
        c.missingSince = 100;
        assertFalse(paired(e, c));
        assertFalse(paired(e, a));
        assertEquals(0, a.shots);
    }

    @Test void idleOrUnloadedPartnerCannotSuppressTheRemainingGun() {
        board.fired(B, TARGET, 6);
        for (List<Peer> peers : List.of(List.of(EMPTY), List.of(MOVING), List.<Peer>of())) {
            assertEquals(-.72, sweep(A, -.72, peers));
            assertFalse(board.stagger(A, TARGET, 6, peers));
        }
        assertFalse(hold(4, true, List.of()));
    }

    @Test void UUIDOrderDividesTwoAndThreeSectorsWithinTheExistingEnvelope() {
        var first = new Peer(A, FEET, false, true);
        var last = new Peer(C, FEET, false, true);
        assertEquals(-.7, sweep(A, 0, List.of(READY)), 1e-9);
        assertEquals(.7, sweep(B, 0, List.of(first)), 1e-9);
        for (double sample : new double[]{-1.4, -.75, 0, .7, 1.4}) {
            double a = sweep(A, sample, List.of(READY, last));
            double b = sweep(B, sample, List.of(last, first));
            double c = sweep(C, sample, List.of(first, READY));
            assertTrue(a >= -1.40001 && a < b && b < c && c <= 1.40001);
            assertEquals(b, sweep(B, sample, List.of(first, last)));
        }
    }

    @Test void onlySameTickSameTargetSuccessCanStaggerAndEachGunHasABoundedWait() {
        var peers = List.of(READY);
        assertFalse(board.stagger(A, TARGET, 100, peers));
        board.fired(B, TARGET, 100);
        assertFalse(board.stagger(A, C, 100, peers));
        assertFalse(board.stagger(B, TARGET, 100, peers));
        assertTrue(board.stagger(A, TARGET, 100, peers));
        assertTrue(board.stagger(C, TARGET, 100, peers));
        for (long t = 101; t < 108; t++) {
            board.fired(B, TARGET, t);
            assertFalse(board.stagger(A, TARGET, t, peers));
        }
        assertFalse(board.stagger(A, TARGET, 108, peers));
        board.fired(B, TARGET, 108);
        assertTrue(board.stagger(A, TARGET, 108, peers));
    }

    @Test void secondaryTargetPressureExpiresAndIsScopedToShooterAndEncounter() {
        board.fired(A, TARGET, 33);
        board.fired(B, C, 34);
        assertTrue(board.recent(A, TARGET, 39, 6));
        assertFalse(board.recent(A, TARGET, 40, 6));
        assertFalse(board.recent(A, TARGET, 32, 6));
        assertFalse(board.recent(B, TARGET, 34, 6));
        assertFalse(new MachineGunCoordinator().recent(A, TARGET, 33, 6));
        board.fired(A, C, 35);
        assertFalse(board.recent(A, TARGET, 35, 6));
    }

    @Test void staggerOptionalServiceButNeverBlockAnEmptyMagazine() {
        assertFalse(hold(5, true, List.of(READY)));
        assertTrue(hold(5, true, List.of(EMPTY)));
        assertTrue(hold(1, false, List.of(EMPTY)));
        assertFalse(hold(0, true, List.of(EMPTY)));
        assertFalse(hold(0, false, List.of(EMPTY)));
        assertFalse(hold(4, true, List.of(EMPTY, new Peer(C, FEET, false, true))));
        assertFalse(hold(4, false, List.of(MOVING)));
    }

    @Test void serviceDeferralHasAnAbsoluteDeadlineEvenIfTheOtherGunNeverReturns() {
        var peers = List.of(EMPTY);
        for (int tick = 0; tick < 12; tick++) assertTrue(board.delayService(A, tick, 5, true, peers));
        assertFalse(board.delayService(A, 12, 4, true, peers));
        assertFalse(board.delayService(A, 80, 4, true, peers));
        assertTrue(board.delayService(C, 80, 4, true, peers));
        board.reloadStarted(A);
        assertTrue(board.delayService(A, 81, 4, true, peers));
        assertFalse(board.delayService(A, 82, 0, true, peers));
        assertFalse(board.delayService(A, 82, 3, true, List.of(READY)));
    }

    @Test void breakerEligibleMoverDoesNotCountAsCoverOrBlockNormalPartnerFire() {
        var e = new Encounter(new UUID(1, 4), Vec3.ZERO, 7);
        var mover = e.add(B, Role.MACHINE_GUNNER);
        var anchor = e.add(A, Role.MACHINE_GUNNER);
        mover.needsDraw = anchor.needsDraw = false;
        assertTrue(StalemateBreaker.available(mover, true, false, 8));
        assertFalse(StalemateBreaker.available(mover, true, false, 0));
        assertTrue(hold(3, true, List.of(MOVING)));
        assertTrue(free(e, anchor));
        board.fired(B, TARGET, 201);
        assertFalse(board.stagger(A, TARGET, 201, List.of(MOVING)));
        assertEquals(0, anchor.shots);
        mover.reloadStarted = 202;
        assertFalse(free(e, mover));
        assertTrue(free(e, anchor));
    }

    @Test void stationRejectsSameCellAndBothOrdersOfNarrowColumn() {
        for (int z : new int[]{55, 66, 80})
            assertFalse(Double.isFinite(spacing(new Vec3(8.5, 56, z + .5), REPORT, List.of(READY))));
        assertEquals(0, spacing(READY.feet(), REPORT, List.of()));
        assertTrue(spacing(READY.feet().add(2, 0, 0), REPORT, List.of(READY))
                > spacing(READY.feet().add(6, 0, 0), REPORT, List.of(READY)));
    }

    @Test void separateFloorsDoNotConflictButASlopingLaneMayStillCrossTheNearGun() {
        assertEquals(0, spacing(READY.feet().add(0, 4, 0), REPORT, List.of(READY)));
        assertEquals(0, spacing(FEET.add(0, 6, 0), REPORT, List.of(READY)));
        var raised = new Peer(B, READY.feet().add(0, 4, 0), false, true);
        assertFalse(Double.isFinite(spacing(FEET.add(0, 6, 0), REPORT, List.of(raised))));
    }

    private static SupportStation.Route<Vec3> route(List<Peer> peers, Predicate<Vec3> lane, Function<Vec3, Vec3> path) {
        var limits = LongGunStandoff.limits(FEET, REPORT, 42, new Vec3(11, 56, 50), List.of(), List.of());
        return SupportStation.find(SupportStation.Mode.STALEMATE, FEET, FEET.add(EYE), REPORT, 42, limits,
                g -> new Vec3(Math.floor(g.x) + .5, 56, Math.floor(g.z) + .5),
                goal -> goal.x == 8.5 || goal.x == 12.5, lane, path, null, peers);
    }

    @Test void chooseAnotherCoveredShoulderButNeverInventALaneOrPath() {
        var old = route(List.of(), eye -> true, Function.identity());
        var split = route(List.of(READY), eye -> true, Function.identity());
        assertNotNull(old);
        assertNotNull(split);
        assertEquals(8.5, old.goal().x);
        assertEquals(12.5, split.goal().x);
        assertEquals(split.goal(), split.path());
        assertNull(route(List.of(READY), eye -> eye.x == 8.5, Function.identity()));
        assertNull(route(List.of(READY), eye -> false, goal -> fail("no path without LOS")));
        var calls = new AtomicInteger();
        assertNull(route(List.of(READY), eye -> true, goal -> { calls.incrementAndGet(); return null; }));
        assertTrue(calls.get() > 0 && calls.get() <= SupportStation.MAX_PATHS);
    }

    @Test void threeCollidingSlotsRotateAcrossRealRetryAndLeaseWindows() {
        var turns = new Turns();
        var winners = new ArrayList<UUID>();
        int retry = 0;
        for (int t = 0; t <= 100; t++) {
            for (var id : List.of(A, B, C)) {
                boolean due = SupportStation.probeSlot(t < 12, t, (int) id.getLeastSignificantBits() * 4, retry, 0);
                if (turns.probe(id, t, due)) {
                    winners.add(id);
                    retry = t + 16;
                }
            }
        }
        assertEquals(List.of(A, B, C, A, B, C), winners);
    }

    @Test void intermittentCollisionsAndDistinctSlotsBothRotate() {
        var sparse = new Turns();
        var mixed = new Turns();
        var winners = new ArrayList<UUID>();
        var other = new ArrayList<UUID>();
        for (int tick = 0; tick < 24; tick++) {
            for (var id : List.of(A, B, C)) {
                if (tick % 4 == 0 && sparse.probe(id, tick, true)) winners.add(id);
                if (mixed.probe(id, tick, SupportStation.probeSlot(false, tick, (int) id.getLeastSignificantBits(), 0, 0)))
                    other.add(id);
            }
        }
        assertEquals(List.of(A, B, C, A, B, C), winners);
        assertEquals(List.of(A, B, C, A, B, C), other.subList(0, 6));
    }

    @Test void absentRequesterCannotPermanentlyBlockAnotherGun() {
        var turns = new Turns();
        assertFalse(turns.probe(A, 40, false));
        assertFalse(turns.probe(B, 40, true));
        assertTrue(turns.probe(B, 44, true));
        assertFalse(turns.probe(C, 48, SupportStation.probeSlot(true, 48, 0, 0, 0)));
    }
}
