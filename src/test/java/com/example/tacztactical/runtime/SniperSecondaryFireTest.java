package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponKnowledge;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.integration.tacz.TaczGunAdapter.State;
import com.example.tacztactical.runtime.FireControl.Outcome;
import com.example.tacztactical.runtime.SniperTargeting.Lane;
import com.example.tacztactical.runtime.SniperTargeting.Row;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static com.example.tacztactical.runtime.SniperTargeting.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise the runtime matching, personal track and trigger dispatch, not a simulated TaCZ success. */
class SniperSecondaryFireTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final UUID MAIN = new UUID(1, 1), SIDE = new UUID(1, 2), THIRD = new UUID(1, 3);
    private static final Vec3 BODY = new Vec3(0, 1, 50);
    private static final int SETTLE = 27; // observed M700 delay in r99/r100
    private static final State READY = gun(4, false, 0, false, true);
    private final Encounter e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 2, UUID.randomUUID(),
            TacticalDoctrine.defaultDoctrine(), true);
    private final Encounter.Member m = e.add(A, Role.SNIPER), peer = e.add(B, Role.SNIPER);

    private static State gun(int rounds, boolean reload, long cooldown, boolean bolt, boolean unlocked) {
        return new State(ResourceLocation.parse("tacz:m700"), rounds, 5, false, reload, false, 0,
                cooldown, 0, bolt, false, true, false, unlocked, 4, .5, .5, .5);
    }

    @BeforeEach void engagement() {
        e.target = MAIN;
        e.rival = new UUID(2, 1);
        m.weapon = "tacz:m700";
        m.needsDraw = false;
        m.warned = true;
        m.local = new WeaponKnowledge(MAIN);
        m.sight = new Vec3(1, 1, 25);
        m.sightAt = 93;
        peer.aimSince = 57;
    }

    private static Row row(UUID shooter, UUID... targets) {
        return new Row(shooter, List.of(targets).stream().map(t -> new Lane(t, 1)).toList());
    }

    private void track(UUID id, long tick) {
        m.sniper.targeting.remember(e, tick, id);
        m.defence.trackClose(id, BODY, tick);
        SniperPositioner.raiseSecondary(m, tick);
    }

    private void settle() {
        for (int t = 100; t <= 127; t++) track(SIDE, t);
        assertTrue(free(e, m, 127, READY));
    }

    private void denied(UUID id, long sample, State gun) {
        assertEquals(Outcome.WAIT, FireControl.dispatchSecondary(e, m, 127, id, sample, SETTLE,
                () -> gun, () -> fail("must not call the physical transaction")));
    }

    @Test void noRecoveryOrWatchNeededForContinuousPersonalDispatchAfterCooldown() {
        assertFalse(e.phase.localRecovery());
        var primarySight = m.sight;
        var reports = e.reports;
        m.aimSince = 40;
        m.nextShot = 102;
        assertFalse(free(e, m, 98, READY)); // four ticks left: no split yet
        int[] calls = {0};
        for (int t = 100; t <= 127; t++) {
            assertTrue(free(e, m, t, READY));
            // Initially forced to split. Partner goes busy, then both can see both lanes.
            var rows = t == 100 ? List.of(row(A, SIDE), row(B, MAIN))
                    : t < 120 ? List.of(row(A, SIDE, MAIN)) : List.of(row(A, MAIN, SIDE), row(B, MAIN, SIDE));
            var plan = assignments(e, rows, 2, 2, t);
            assertEquals(SIDE, plan.get(A));
            if (t >= 120) assertEquals(MAIN, plan.get(B));
            track(plan.get(A), t);
            assertTrue(m.defence.owns(SIDE, t));
            assertEquals(100, m.defence.aimSince);
            assertEquals(-1, m.aimSince);
            var result = FireControl.dispatchSecondary(e, m, t, SIDE, t, SETTLE, () -> READY, () -> {
                calls[0]++;
                assertEquals(SIDE, m.sniper.targeting.recommendation(e, 127));
                return Outcome.END; // honest stop at the engine boundary, not a shot
            });
            assertEquals(t == 127 ? Outcome.END : Outcome.WAIT, result);
        }
        assertEquals(1, calls[0]);
        assertEquals(MAIN, e.target);
        assertSame(reports, e.reports);
        assertFalse(e.cover.knows(SIDE, 127));
        assertSame(primarySight, m.sight);
        assertEquals(93, m.sightAt);
        assertEquals(0, m.shots);
        assertEquals(57, peer.aimSince);
        assertEquals(0, peer.shots);
        assertNull(peer.sniper.targeting.recommendation(e, 127));
        assertFalse(e.phase.needsFire(A));
    }

    @Test void interruptedPartnerNeverStartsNewAimOrExtendsExpiredOrMissingLane() {
        var row = List.of(row(A, SIDE));
        m.sniper.targeting.remember(e, 99, SIDE);
        m.defence.trackClose(SIDE, BODY, 99);
        assertTrue(assignments(e, row, 2, 2, 100).isEmpty()); // no raised aim
        for (int t = 100; t < 140; t++) track(SIDE, t);
        assertEquals(Map.of(A, SIDE), assignments(e, row, 2, 2, 140));
        assertTrue(assignments(e, List.of(row(A, MAIN)), 2, 2, 140).isEmpty());
        assertTrue(assignments(e, row, 1, 2, 140).isEmpty());
        assertTrue(assignments(e, row, 2, 1, 140).isEmpty());
        track(SIDE, 140);
        assertTrue(assignments(e, row, 2, 2, 141).isEmpty());
    }

    @Test void continuityCannotCostPrimaryOrDistinctCoverage() {
        track(SIDE, 100);
        assertEquals(Map.of(A, MAIN, B, SIDE), assignments(e,
                List.of(row(A, MAIN, SIDE), row(B, SIDE)), 2, 2, 101));
        assertTrue(assignments(e, List.of(row(A, MAIN), row(B, MAIN)), 2, 2, 101).isEmpty());
        assertEquals("split", SniperPositioner.targetReason(true, false));
        assertEquals("return", SniperPositioner.targetReason(false, true));
        assertEquals("primary", SniperPositioner.targetReason(false, false));
    }

    @Test void ownGapOrChangedVictimCostsEntireAim() {
        track(SIDE, 99);
        track(SIDE, 101);
        assertEquals(101, m.defence.aimSince);
        for (int t = 102; t <= 127; t++) track(SIDE, t);
        denied(SIDE, 127, READY);
        track(THIRD, 128);
        assertFalse(m.defence.owns(SIDE, 128));
        assertEquals(128, m.defence.aimSince);
    }

    @Test void rejectStaleRecommendationWrongOwnerPrimaryAndSquadmate() {
        settle();
        denied(SIDE, 126, READY);
        denied(SIDE, 128, READY);
        denied(MAIN, 127, READY);
        denied(B, 127, READY);
        m.sniper.targeting.remember(e, 127, THIRD);
        denied(THIRD, 127, READY);
        denied(SIDE, 127, READY);
        m.sniper.targeting.remember(e, 126, SIDE);
        denied(SIDE, 127, READY);
        m.sniper.targeting.remember(e, 127, SIDE);
        e.target = THIRD;
        denied(SIDE, 127, READY);
        e.target = MAIN;
        e.rival = UUID.randomUUID();
        denied(SIDE, 127, READY);
    }

    @Test void gunStateAmmunitionBoltCooldownDrawAndWeaponIdentityRechecked() {
        settle();
        denied(SIDE, 127, null);
        denied(SIDE, 127, gun(0, false, 0, false, true));
        denied(SIDE, 127, gun(3, true, 0, false, true));
        denied(SIDE, 127, gun(3, false, 1, false, true));
        denied(SIDE, 127, gun(3, false, 0, true, true));
        denied(SIDE, 127, gun(3, false, 0, false, false));
        m.nextShot = 128;
        denied(SIDE, 127, READY);
        m.nextShot = 127;
        m.needsDraw = true;
        denied(SIDE, 127, READY);
        m.needsDraw = false;
        m.weapon = "tacz:ak47";
        denied(SIDE, 127, READY);
    }

    @Test void hazardInjuryMovementWarningAndConflictBlockEvenSettledAim() throws Exception {
        settle();
        e.threatUntil = 128;
        denied(SIDE, 127, READY);
        e.threatUntil = 127;
        m.hurtUntil = 128;
        denied(SIDE, 127, READY);
        m.hurtUntil = 0;
        m.reloadStarted = 120;
        denied(SIDE, 127, READY);
        m.reloadStarted = -1;
        m.warned = false;
        denied(SIDE, 127, READY);
        m.warned = true;
        m.movement = MovementState.RUN;
        denied(SIDE, 127, READY);
        m.movement = MovementState.WALK;
        e.soloCaptain = true;
        denied(SIDE, 127, READY);
        e.soloCaptain = false;
        assertTrue(free(e, m, 127, READY));
        // Install a real phase conflict without a running world/navigation system.
        var field = TeamPhaseDirector.class.getDeclaredField("evading");
        field.setAccessible(true);
        @SuppressWarnings("unchecked") var evading = (Set<UUID>) field.get(e.phase);
        evading.add(A);
        assertTrue(e.phase.blocksTrigger(A, false));
        denied(SIDE, 127, READY);
    }

    @Test void lostLosBlockedFriendlyAndDistanceCannotRenewHeldLane() {
        settle();
        int range = FireControl.range(Role.SNIPER);
        var body = new AABB(-.3, 0, 49.7, .3, 2, 50.3);
        assertNull(detectablePoint(BODY, BODY, 2500, 0, range, () -> fail("hidden")));
        assertNull(detectablePoint(BODY, BODY, range * range + 1, 1, range, () -> fail("range")));
        assertNull(detectablePoint(BODY, BODY.scale(-1), 2500, 1, range, () -> fail("cone")));
        for (var blocked : List.of(P0Diagnostics.Lane.ALLY, P0Diagnostics.Lane.BLOCK, P0Diagnostics.Lane.NOLOS)) {
            var point = detectablePoint(BODY, BODY, 2500, 1, range,
                    () -> FireControl.selectVisiblePoint(Vec3.ZERO, body, range, true, x -> blocked, null));
            assertNull(point);
            var rows = List.of(row(B, MAIN), point == null ? row(A) : row(A, SIDE));
            assertTrue(assignments(e, rows, 2, 2, 128).isEmpty());
        }
    }
}
