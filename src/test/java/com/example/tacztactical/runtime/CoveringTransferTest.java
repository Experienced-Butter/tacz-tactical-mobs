package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.example.tacztactical.core.MovementState.RUN;
import static com.example.tacztactical.core.MovementState.WALK;
import static org.junit.jupiter.api.Assertions.*;

class CoveringTransferTest {
    private static final UUID A = new UUID(1, 0), B = new UUID(2, 0), MOVER = new UUID(3, 0);
    private static final UUID PRIMARY = new UUID(4, 0), ENEMY = new UUID(5, 0);
    private static final Vec3 POINT = new Vec3(0, 0, 40);
    private final CoveringFire lane = new CoveringFire();

    private static CoveringFire.Gun gun(UUID id, int rounds, boolean stationary, boolean fit, boolean ready, boolean reload) {
        return new CoveringFire.Gun(id, Role.RIFLEMAN, Role.RIFLEMAN.defaultWeapon(), rounds, 30,
                true, stationary, fit, ready, reload);
    }

    private static CoveringFire.Gun rifle(UUID id, int rounds) { return gun(id, rounds, true, true, true, false); }

    private static TaczGunAdapter.State feed(int rounds) {
        return new TaczGunAdapter.State(ResourceLocation.parse("tacz:m4a1"), rounds, 30, false,
                false, false, 0, 75, 0, false, false, false, false, false, 3, .2, .2, .2, false);
    }

    @Test void lateralNeedsLiveOwnerAndActualStrideNotRetreatPoseOrTeleport() {
        for (var gait : List.of(WALK, RUN)) {
            var side = new CoveringFire.Stride(gait, gait == RUN, true, Vec3.ZERO, new Vec3(.15, 0, 0));
            assertFalse(CoveringFire.transferring(side, POINT, false));
            assertTrue(CoveringFire.transferring(side, POINT, true));
            assertFalse(CoveringFire.transferring(new CoveringFire.Stride(gait, false, false, Vec3.ZERO, side.feet()), POINT, true));
            for (var end : List.of(Vec3.ZERO, new Vec3(0, 0, -.3), new Vec3(2, 0, 0)))
                assertFalse(CoveringFire.transferring(new CoveringFire.Stride(gait, false, true, Vec3.ZERO, end), POINT, true));
        }
    }

    @Test void twoHealthiesCoverCrossingOnlyWhileMovingAndCountOnlyPhysicalRounds() {
        int[] loaded = {28, 28};
        var times = new ArrayList<Integer>();
        for (int tick = 100; tick <= 175; tick++) {
            var from = new Vec3(.05 * (tick - 100), 0, 0);
            var step = new CoveringFire.Stride(RUN, true, true, from, tick < 140 ? from.add(.05, 0, 0) : from);
            for (int i = 0; i < 2; i++) {
                var gun = rifle(i == 0 ? A : B, loaded[i]);
                var report = new CoveringFire.Report(PRIMARY, POINT, tick);
                var offer = lane.offer(gun, Vec3.ZERO, 52, PRIMARY, report, tick,
                        () -> CoveringFire.transferring(step, POINT, true) ? MOVER : null, POINT::equals, true);
                if (offer == null) continue;
                assertEquals("COVERING_FIRE", offer.source());
                assertEquals(MOVER, offer.mover());
                assertFalse(lane.record(offer, FireControl.walkingOutcome(offer, TaczGunAdapter.Shot.SUCCESS,
                        "tacz:m4a1", feed(loaded[i]), 1, 9)));
                assertTrue(lane.record(offer, FireControl.walkingOutcome(offer, TaczGunAdapter.Shot.SUCCESS,
                        "tacz:m4a1", feed(--loaded[i]), 1, 9)));
                times.add(tick);
            }
        }
        assertEquals(List.of(100, 105, 110, 126, 131, 136), times);
        assertArrayEquals(new int[]{25, 25}, loaded);
    }

    private void see(int at, double x) { lane.observe(new CoveringFire.Report(ENEMY, POINT.add(x, 0, 0), at), at); }

    private CoveringFire.Offer counter(long now) { return lane.counter(rifle(A, 28), Vec3.ZERO, 52, PRIMARY, now, v -> true); }

    @Test void counterUsesTwoRealEyesOnSameMoverNotCommandTargetAndSharesBudget() {
        see(100, 0);
        see(104, .6);
        var offer = counter(104);
        assertNotNull(offer);
        assertEquals("COUNTER_TRANSFER", offer.source());
        assertEquals("SUPPRESSIVE", offer.intent());
        assertEquals(ENEMY, offer.mover());
        assertEquals(POINT.add(.6, 0, 0), offer.report().point());
        assertTrue(offer.current(PRIMARY, 104));
        assertFalse(offer.current(ENEMY, 104));
        assertFalse(offer.current(PRIMARY, 105));
        assertFalse(lane.record(offer, FireControl.Outcome.WAIT));
        assertTrue(lane.record(offer, FireControl.Outcome.SHOT));
        assertNull(lane.offer(rifle(B, 28), Vec3.ZERO, 52, PRIMARY, new CoveringFire.Report(PRIMARY, POINT, 105),
                105, () -> MOVER, v -> true, true));
    }

    @Test void noVisualOrStationaryOrVerticalOrOldOrWarpCannotMintCounter() {
        assertNull(counter(100));
        see(100, 0);
        see(100, 1);
        lane.observe(new CoveringFire.Report(PRIMARY, POINT.add(1, 0, 0), 101), 101);
        assertNull(counter(101));
        see(104, 0);
        assertNull(counter(104));
        lane.observe(new CoveringFire.Report(ENEMY, POINT.add(0, 2, 0), 105), 105);
        assertNull(counter(105));
        see(106, 6);
        assertNull(counter(106));
        see(110, 7);
        assertNotNull(counter(110));
        assertNull(counter(117));
        see(140, 8);
        assertNull(counter(140));
    }

    @Test void bothModesRejectBusyGunsBadLanesAndRange() {
        see(100, 0);
        see(104, .5);
        for (var g : List.of(rifle(A, 0), gun(A, 28, false, true, true, false), gun(A, 28, true, false, true, false),
                gun(A, 28, true, true, false, false), gun(A, 28, true, true, true, true))) {
            assertNull(lane.counter(g, Vec3.ZERO, 52, PRIMARY, 104, v -> true));
            assertNull(lane.offer(g, Vec3.ZERO, 52, PRIMARY, new CoveringFire.Report(PRIMARY, POINT, 104),
                    104, () -> MOVER, v -> true, true));
        }
        assertNull(lane.counter(rifle(A, 28), Vec3.ZERO, 52, PRIMARY, 104, v -> false));
        assertNull(lane.counter(rifle(A, 28), new Vec3(0, 0, -40), 52, PRIMARY, 104, v -> true));
        assertNull(lane.counter(rifle(A, 28), new Vec3(0, 0, 23), 52, PRIMARY, 104, v -> true));
        assertNull(lane.offer(rifle(A, 28), Vec3.ZERO, 52, PRIMARY, new CoveringFire.Report(PRIMARY, POINT, 104),
                104, () -> MOVER, v -> true, false));
    }

    @Test void reserveNeedsFreshThreatClearLaneAndNoHealthySubstitute() {
        var r = new WoundedReserve();
        assertTrue(r.permits(100, false, true, 112, 60, 52, 30, 30, () -> true, () -> false));
        assertTrue(r.permits(100, true, false, 0, 28, 52, 30, 30, () -> true, () -> false));
        assertFalse(r.permits(100, false, false, 112, 60, 52, 30, 30, () -> true, () -> false));
        assertFalse(r.permits(100, true, true, 100, 61.31, 52, 30, 30, () -> true, () -> false));
        assertFalse(r.permits(100, true, false, 112, 71, 52, 30, 30, () -> true, () -> false));
        assertFalse(r.permits(100, true, false, 112, 50, 52, 30, 30, () -> false, () -> fail("blocked lane")));
        assertFalse(r.permits(100, true, false, 112, 50, 52, 30, 30, () -> true, () -> true));
        assertFalse(r.permits(100, true, false, 112, 50, 52, 6, 30, () -> true, () -> false));
    }

    @Test void sameFocusOnlyFreshEyesBridgeScanGapAndConfirmedCoverBacksThroughCooldown() {
        see(100, 0);
        var latest = lane.primary(ENEMY, null, 104);
        assertNotNull(latest);
        assertNull(lane.primary(PRIMARY, latest, 104));
        assertNull(lane.primary(ENEMY, null, 107));
        var newer = new CoveringFire.Report(ENEMY, POINT.add(1, 0, 0), 103);
        assertEquals(newer, lane.primary(ENEMY, newer, 104));
        var cover = lane.offer(rifle(A, 28), Vec3.ZERO, 52, ENEMY, newer, 104, () -> MOVER, v -> true, true);
        assertFalse(lane.record(cover, FireControl.Outcome.WAIT));
        assertFalse(lane.backing(A, ENEMY, 104));
        assertTrue(lane.record(cover, FireControl.Outcome.SHOT));
        assertTrue(lane.backing(A, ENEMY, 120));
        assertFalse(lane.backing(B, ENEMY, 110));
        assertFalse(lane.backing(A, PRIMARY, 110));
        assertFalse(lane.backing(A, ENEMY, 121));
    }

    @Test void reserveLimitsEvenAnEntireReplayOfContinuousThreatAndFullMagazines() {
        var reserve = new WoundedReserve();
        var times = new ArrayList<Integer>();
        for (int i = 0; i <= 1426; i++) {
            if (!reserve.available(i, true, 30, 30)) continue;
            reserve.receipt(i, true, FireControl.consumed(30, "tacz:m4a1", feed(29)));
            times.add(i);
        }
        assertEquals(List.of(0, 8, 88, 96, 176, 184), times);
    }

    @Test void reserveRejectsLowAmmoNoThreatAndAmbiguousReceipt() {
        var reserve = new WoundedReserve();
        assertFalse(reserve.available(100, false, 30, 30));
        assertFalse(reserve.available(100, true, 6, 30));
        assertFalse(reserve.available(100, true, 32, 30));
        reserve.receipt(100, false, false);
        assertTrue(reserve.available(101, true, 26, 30));
        assertFalse(FireControl.consumed(26, "tacz:m4a1", feed(24)));
        reserve.receipt(101, true, false);
        assertFalse(reserve.available(2000, true, 30, 30));
    }
}
