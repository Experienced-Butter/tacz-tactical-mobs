package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.cover.PeekCycle;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.TeamPhasePlan;
import com.example.tacztactical.core.team.TeamSnapshot;
import com.example.tacztactical.runtime.TeamExposureDirector.Burst;
import com.example.tacztactical.runtime.TeamExposureDirector.Observation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.example.tacztactical.core.team.TeamPhasePlan.Duty.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.Phase.*;
import static com.example.tacztactical.runtime.FireControl.Outcome.*;
import static com.example.tacztactical.runtime.TeamExposureDirector.*;
import static org.junit.jupiter.api.Assertions.*;

class TeamExposureRuntimeTest {
    private static final UUID FOCUS = new UUID(0, 19);
    private static final Vec3 POINT = new Vec3(15, 65, 2);
    private static final EngagementBand BAND = new EngagementBand(20, 35);

    private static TeamPhasePlan.Assignment order(TeamPhasePlan.Duty duty) {
        return new TeamPhasePlan.Assignment(duty, TeamPhasePlan.Profile.STATIONARY, Optional.empty(), "sector", 0);
    }

    private static TeamPhasePlan draft(TeamPhasePlan.Phase phase) {
        return new TeamPhasePlan(phase, 100, 48, 1, Map.of("hold", order(AIMED_FIRE),
                "spare", order(OVERWATCH), "load", order(RELOAD)));
    }

    private static TeamSnapshot.Member spare(Role role, int count, boolean ready, boolean hard, double distance) {
        return new TeamSnapshot.Member("spare", role, 1,
                new TeamSnapshot.Gun(BAND, count, 30, ready, false, false, false),
                new TeamSnapshot.Contact("sector", distance, false, false, false, false, 0), hard, 0, Map.of());
    }

    @Test void onlyOneSpareChangesAtPublicationAndNoLaneIsInvented() {
        var base = draft(HOLD_FIRE);
        var member = spare(Role.RIFLEMAN, 6, true, true, 18);
        assertTrue(eligible(base, member));
        var plan = publish(base, member.id());
        assertEquals(OVERWATCH, base.assignments().get("spare").duty());
        assertFalse(member.contact().suppressionLane());
        assertEquals(SUPPRESS, plan.assignments().get("spare").duty());
        assertEquals(6, plan.assignments().get("spare").minimumRounds());
        assertEquals(base.minimumFire(), plan.minimumFire());
        assertEquals(base.issuedAt(), plan.issuedAt());
        assertEquals(base.leaseTicks(), plan.leaseTicks());
        assertSame(base.assignments().get("hold"), plan.assignments().get("hold"));
        assertSame(base.assignments().get("load"), plan.assignments().get("load"));
        assertSame(base, publish(base, "hold"));
        assertSame(base, publish(base, "load"));
        assertSame(plan, publish(plan, "spare"));
    }

    @Test void cannotAttachToMovementEmergencyOrBrokenFireFloor() {
        for (var phase : TeamPhasePlan.Phase.values()) if (phase != HOLD_FIRE) {
            var base = draft(phase);
            assertFalse(eligible(base, spare(Role.CAPTAIN, 30, true, true, 20)));
            assertSame(base, publish(base, "spare"));
        }
        assertThrows(IllegalArgumentException.class, () -> new TeamPhasePlan(HOLD_FIRE, 1, 48, 1,
                Map.of("spare", order(OVERWATCH))));
    }

    @Test void unreadySingleShotLowAmmoExposedAndCloseMembersCannotLeave() {
        var plan = draft(HOLD_FIRE);
        assertFalse(eligible(plan, spare(Role.RIFLEMAN, 5, true, true, 18)));
        assertFalse(eligible(plan, spare(Role.RIFLEMAN, 30, false, true, 18)));
        assertFalse(eligible(plan, spare(Role.RIFLEMAN, 30, true, false, 18)));
        assertFalse(eligible(plan, spare(Role.RIFLEMAN, 30, true, true, 6)));
        for (var role : new Role[]{Role.SNIPER, Role.BOUNTY_HUNTER, Role.SHOTGUNNER})
            assertFalse(eligible(plan, spare(role, 10, true, true, 9)));
    }

    @Test void onlyStandingSingleCardinalStepAtSameHeight() {
        var hide = new Foot(5, 64, 3);
        assertTrue(singleStep(hide, new Peek(new Foot(5, 64, 4), Side.LEFT, Stance.STANDING, 1, Tradeoff.PRECISION)));
        for (var f : new Foot[]{hide, new Foot(6, 64, 4), new Foot(5, 65, 4), new Foot(5, 64, 5)})
            assertFalse(singleStep(hide, new Peek(f, Side.LEFT, Stance.STANDING, 1, Tradeoff.PRECISION)));
        assertFalse(singleStep(hide, new Peek(new Foot(5, 64, 4), Side.LEFT, Stance.PRONE, 1, Tradeoff.LOW_PROFILE_ACCEPT_SPREAD)));
    }

    @Test void firstTriggerUsesPressureEvenWithPerfectSightThenRequiresSettle() {
        var burst = new Burst();
        burst.seen(new Observation(FOCUS, POINT, 20));
        assertEquals(Intent.SUPPRESSIVE_ENTRY, burst.intent(true, true, FOCUS, 20));
        assertTrue(burst.record(Intent.SUPPRESSIVE_ENTRY, SHOT, 20));
        assertEquals(Intent.SUPPRESSIVE_BURST, burst.intent(true, false, FOCUS, 22));
        assertEquals(Intent.AIMED_FIRE, burst.intent(true, true, FOCUS, 23));
        assertTrue(burst.record(Intent.AIMED_FIRE, LAST_SHOT, 23));
        assertEquals(2, burst.shots);
    }

    @Test void warningFailureCooldownAndDoubleReceiptGiveNoExtraShot() {
        var burst = new Burst();
        for (var outcome : new FireControl.Outcome[]{WAIT, WARNING, END})
            assertFalse(burst.record(Intent.SUPPRESSIVE_ENTRY, outcome, 1));
        assertEquals(0, burst.shots);
        assertTrue(burst.record(Intent.SUPPRESSIVE_ENTRY, SHOT, 2));
        assertFalse(burst.record(Intent.SUPPRESSIVE_ENTRY, LAST_SHOT, 2));
        assertEquals(1, burst.shots);
        assertFalse(burst.canContinue(FOCUS, 3));
    }

    @Test void lostSightContinuationIsPersonalBoundedAndNotRenewedByBlindShots() {
        var burst = new Burst();
        var own = new Observation(FOCUS, POINT, 30);
        burst.seen(own);
        assertFalse(burst.canContinue(FOCUS, 30));
        burst.record(Intent.AIMED_FIRE, SHOT, 30);
        assertFalse(burst.canContinue(new UUID(0, 20), 31));
        assertFalse(burst.canContinue(FOCUS, 29));
        assertTrue(burst.canContinue(FOCUS, 36));
        assertFalse(burst.canContinue(FOCUS, 37));
        assertEquals(Intent.SUPPRESSIVE_CONTINUE, burst.intent(false, true, FOCUS, 32));
        assertTrue(burst.record(Intent.SUPPRESSIVE_CONTINUE, SHOT, 32));
        assertFalse(burst.record(Intent.SUPPRESSIVE_CONTINUE, WAIT, 33));
        assertTrue(burst.canContinue(FOCUS, 34));
        assertTrue(burst.record(Intent.SUPPRESSIVE_CONTINUE, LAST_SHOT, 34));
        assertNull(burst.intent(false, false, FOCUS, 35));
        assertSame(own, burst.lastVisible);
        assertTrue(own.fresh(FOCUS, 42, 12));
        assertFalse(own.fresh(FOCUS, 43, 12));
    }

    @Test void clocksAndShotCapDoNotSlideOnRepeatedTriggers() {
        var burst = new Burst();
        burst.record(Intent.SUPPRESSIVE_ENTRY, SHOT, 2);
        assertFalse(burst.expired(2, 8));
        assertTrue(burst.expired(2, 9));
        burst.record(Intent.SUPPRESSIVE_BURST, SHOT, 18);
        assertTrue(burst.expired(2, 20));
        for (int i = 0; i < 4; i++) burst.record(Intent.SUPPRESSIVE_BURST, SHOT, 19 + i);
        assertTrue(burst.expired(17, 23));
    }

    private static final PeekCycle.State OUT = new PeekCycle.State(PeekCycle.Phase.EXPOSED, 10, 6,
            -1, -1, PeekCycle.DEFAULT, 0);
    private static final PeekCycle.Input INPUT = new PeekCycle.Input(false, true, false, true, true, false, false, Status.SAFE);

    @Test void legacyQuickPermitIsForBlindPressureOnlyAndNotOnTheConfirmationTick() {
        assertEquals(PeekCycle.Action.HOLD, PeekController.advance(OUT, 10, INPUT, PeekCycle.Signal.TICK, true, true).action());
        assertEquals(PeekCycle.Action.HOLD, PeekController.advance(OUT, 11, INPUT, PeekCycle.Signal.TICK, true, false).action());
        assertEquals(PeekCycle.Action.FIRE, PeekController.advance(OUT, 11, INPUT, PeekCycle.Signal.TICK, true, true).action());
    }

    @Test void legacySuppressionAndInjurySignalsBeatEvenAQuickPermit() {
        for (var signal : new PeekCycle.Signal[]{PeekCycle.Signal.SUPPRESSED, PeekCycle.Signal.INJURED,
                PeekCycle.Signal.CANCEL, PeekCycle.Signal.BURST_END, PeekCycle.Signal.TARGET_LOST}) {
            var step = PeekController.advance(OUT, 11, INPUT, signal, true, true);
            assertEquals(PeekCycle.Action.MOVE_BACK, step.action());
            assertEquals(PeekCycle.Phase.WITHDRAW, step.state().phase());
            assertEquals(0, step.state().shots());
        }
    }
}
