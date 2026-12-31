package com.example.tacztactical.core.team;

import com.example.tacztactical.core.WeaponCategory;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.team.OpenReloadPolicy.*;
import static com.example.tacztactical.core.team.OpenReloadPolicy.Decision.*;
import static com.example.tacztactical.core.team.TeamPhasePlan.*;
import static org.junit.jupiter.api.Assertions.*;

class OpenReloadPolicyTest {
    private static final UUID COMMAND = new UUID(0, 1), TARGET = new UUID(0, 2), MOVER = new UUID(0, 3),
            MG = new UUID(0, 4), RIFLE = new UUID(0, 5);
    private static final XZ START = new XZ(12, 16), THREAT = new XZ(0, 0);
    private static final Gun LOW = gun(9, false), LOADING = gun(9, true);

    private final OpenReloadPolicy policy = new OpenReloadPolicy();
    private long now = 104;
    private Gate gate = gate(plan(100, 48, 1));
    private Condition mover = fit(LOW);
    private boolean canMove = true, reloadReady = true, routeSafe = true;
    private HardCover cover = HardCover.UNAVAILABLE;
    private XZ position = START, threat = THREAT;
    private Map<UUID, Support> team = Map.of(MG, support(22, 103L), RIFLE, support(27, 102L));

    private static Gun gun(int magazine, boolean reloading) {
        return new Gun("rifle", WeaponCategory.MID, magazine, 30, false, reloading, true);
    }

    private static Condition fit(Gun gun) { return new Condition(true, .91, false, .1, gun); }

    private static Support support(int rounds, Long shot) {
        return new Support(fit(gun(rounds, false)), true, true, 0, shot);
    }

    private static Assignment order(Duty duty) {
        return new Assignment(duty, Profile.STATIONARY, Optional.empty(), TARGET.toString(),
                duty == Duty.SUPPRESS ? 6 : 1);
    }

    private static TeamPhasePlan plan(long issued, int ticks, int floor) {
        return new TeamPhasePlan(Phase.HOLD_FIRE, issued, ticks, floor, Map.of(
                MOVER.toString(), order(Duty.OVERWATCH), MG.toString(), order(Duty.SUPPRESS),
                RIFLE.toString(), order(Duty.AIMED_FIRE)));
    }

    private static Gate gate(TeamPhasePlan plan) { return new Gate(COMMAND, TARGET, true, true, true, false, plan); }

    private Frame frame() {
        return new Frame(now, gate, MOVER, mover, canMove, reloadReady,
                new Route(cover, position, threat, routeSafe), team);
    }

    private long begin() {
        assertEquals(GRANTED, policy.request(frame()));
        long id = policy.active().requestId();
        mover = fit(LOADING);
        reloadReady = false; // an in-flight operation is not eligible for a second start
        assertEquals(MOVE, policy.tick(id, frame()));
        now++;
        return id;
    }

    @Test void reservesOnceButDoesNotClaimReloadOrMovementUntilAcknowledged() {
        gate = gate(plan(100, 48, 2));
        assertEquals(GRANTED, policy.request(frame()));
        Lease grant = policy.active();
        assertFalse(grant.started());
        assertFalse(grant.countsAsFire());
        assertTrue(policy.blocksFire(MOVER));
        assertFalse(policy.blocksFire(MG));
        assertEquals(Set.of(MG, RIFLE), grant.coverers());
        assertThrows(UnsupportedOperationException.class, () -> grant.coverers().add(MOVER));
        assertEquals(104, grant.start());
        assertEquals(144, grant.until());
        assertEquals(20, grant.startRange());
        assertEquals(26, grant.targetRange());
        assertEquals(15.6, grant.goal().x(), 1e-9);
        assertEquals(20.8, grant.goal().z(), 1e-9);
        assertEquals(BUSY, policy.request(frame()));
        assertSame(grant, policy.active());
        assertEquals(START_FAILED, policy.tick(grant.requestId(), frame()));
        assertNull(policy.active());
    }

    @Test void chamberCountsAndThresholdIsInclusiveForEveryKnownCategory() {
        for (var category : WeaponCategory.values()) {
            for (int capacity : new int[]{1, 5, 6, 20, 30, 100, Integer.MAX_VALUE}) {
                int third = capacity / 3;
                assertEquals(category != WeaponCategory.UNKNOWN,
                        new Gun("gun", category, third, capacity, false, false, true).low());
                assertFalse(new Gun("gun", category, third, capacity, true, false, true).low());
            }
        }
        mover = fit(gun(11, false));
        assertEquals(NOT_LOW, policy.request(frame()));
        mover = fit(gun(0, false));
        assertEquals(GRANTED, policy.request(frame()));
    }

    @Test void impossibleWeaponsAndBusyActionsCannotStart() {
        for (Gun invalid : new Gun[]{null, gun(-1, false), gun(31, false), LOADING,
                new Gun("", WeaponCategory.MID, 0, 30, false, false, true),
                new Gun("gun", WeaponCategory.UNKNOWN, 0, 30, false, false, true),
                new Gun("gun", WeaponCategory.MID, 0, 0, false, false, true),
                new Gun("gun", WeaponCategory.MID, 0, 20, false, false, false)}) {
            mover = fit(invalid);
            assertEquals(GUN_UNAVAILABLE, policy.request(frame()));
        }
        mover = fit(LOW);
        reloadReady = false;
        assertEquals(GUN_UNAVAILABLE, policy.request(frame()));
    }

    @Test void pressureHealthHitAndMobilityFailClosedOnBothSides() {
        for (var unfit : new Condition[]{new Condition(false, 1, false, 0, LOW),
                new Condition(true, .55, false, 0, LOW), new Condition(true, 1.1, false, 0, LOW),
                new Condition(true, Double.NaN, false, 0, LOW), new Condition(true, 1, true, 0, LOW),
                new Condition(true, 1, false, 1.5, LOW), new Condition(true, 1, false, -.1, LOW),
                new Condition(true, 1, false, Double.NaN, LOW)}) {
            mover = unfit;
            assertEquals(UNFIT, policy.request(frame()));
            mover = fit(LOW);
            team = Map.of(MG, new Support(new Condition(unfit.alive(), unfit.health(), unfit.recentlyHit(),
                    unfit.stress(), gun(20, false)), true, true, 0, 103L));
            assertEquals(NO_COVERAGE, policy.request(frame()));
        }
        canMove = false;
        assertEquals(UNFIT, policy.request(frame()));
    }

    @Test void onlyExplicitlyUnavailableHardCoverOpensTheSecondPath() {
        for (var result : new HardCover[]{HardCover.HERE, HardCover.REACHABLE, HardCover.UNCHECKED, null}) {
            cover = result;
            assertEquals(HARD_COVER_FIRST, policy.request(frame()));
        }
        cover = HardCover.UNAVAILABLE;
        long id = begin();
        cover = HardCover.REACHABLE;
        assertEquals(HARD_COVER_FIRST, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void knownEmptyTeamSuggestsWithdrawalEvenWithoutAPlanButNoCandidatesIsNotThatProof() {
        mover = fit(gun(0, false));
        team = Map.of();
        assertEquals(NO_COVERAGE, policy.request(frame()));
        assertFalse(NO_COVERAGE.suggestWithdraw());
        gate = new Gate(COMMAND, TARGET, true, true, true, true, null);
        assertEquals(TEAM_EMPTY, policy.request(frame()));
        assertTrue(TEAM_EMPTY.suggestWithdraw());
        assertNull(policy.active());
    }

    @Test void floorNeedsOtherDistinctFormalShootersAndRealSuppression() {
        team = Map.of(RIFLE, support(30, 103L));
        assertEquals(NO_COVERAGE, policy.request(frame()));
        team = Map.of(MG, support(18, 103L), MOVER, support(30, 103L), COMMAND, support(30, 103L));
        gate = gate(new TeamPhasePlan(Phase.HOLD_FIRE, 100, 48, 2, Map.of(
                MOVER.toString(), order(Duty.SUPPRESS), MG.toString(), order(Duty.SUPPRESS))));
        assertEquals(NO_COVERAGE, policy.request(frame()));
        gate = gate(plan(100, 48, 1));
        assertEquals(GRANTED, policy.request(frame()));
        assertEquals(Set.of(MG), policy.active().coverers());
    }

    @Test void realReceiptIsNecessaryButNeverReplacesPoseLaneAmmoOrCooldown() {
        for (Long tick : new Long[]{null, 99L, 104L, 105L, Long.MAX_VALUE}) {
            team = Map.of(MG, support(30, tick));
            assertEquals(NO_COVERAGE, policy.request(frame()));
        }
        var ready = fit(gun(30, false));
        for (var invalid : new Support[]{support(0, 103L), support(15, 103L),
                new Support(ready, false, true, 0, 103L), new Support(ready, true, false, 0, 103L),
                new Support(ready, true, true, -1, 103L), new Support(ready, true, true, 8, 103L),
                new Support(fit(gun(25, true)), true, true, 0, 103L)}) {
            team = Map.of(MG, invalid);
            assertEquals(NO_COVERAGE, policy.request(frame()));
        }
        team = Map.of(MG, new Support(fit(gun(16, false)), true, true, 3, 103L));
        assertEquals(GRANTED, policy.request(frame()));
    }

    @Test void shortHoldCannotBorrowFutureTicksOrReuseReceiptsFromAnotherPlan() {
        gate = gate(plan(100, 23, 1));
        assertEquals(NO_WINDOW, policy.request(frame()));
        gate = gate(plan(104, 48, 1));
        assertEquals(NO_COVERAGE, policy.request(frame()));
        gate = gate(plan(100, 24, 1));
        long id = begin();
        assertEquals(124, policy.active().until());
        gate = gate(plan(100, 48, 1));
        assertEquals(PLAN_CHANGED, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void immediateOrUnknownThreatAndUnsafeRouteDenyOrRevoke() {
        for (var invalid : new XZ[]{null, START, new XZ(0, 16), new XZ(Double.NaN, 0),
                new XZ(0, Double.POSITIVE_INFINITY)}) {
            threat = invalid;
            assertEquals(UNSAFE_ROUTE, policy.request(frame()));
        }
        threat = THREAT;
        routeSafe = false;
        assertEquals(UNSAFE_ROUTE, policy.request(frame()));
        routeSafe = true;
        long id = begin();
        threat = new XZ(24, 32); // the frozen goal would now move towards the threat
        assertEquals(UNSAFE_ROUTE, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void deadlineAndTravelCapAreHardStopsNotRefunds() {
        long id = begin();
        now = policy.active().until();
        assertEquals(TIMED_OUT, policy.tick(id, frame()));
        assertNull(policy.active());
        gate = gate(plan(now - 1, 48, 1));
        mover = fit(LOW);
        reloadReady = true;
        team = Map.of(MG, support(20, now - 1));
        assertEquals(ALREADY_MOVED, policy.request(frame()));
        policy.observeRearmed(MOVER, gun(30, false));
        id = begin();
        position = new XZ(16, 13); // lateral detour, five blocks each way
        assertEquals(MOVE, policy.tick(id, frame()));
        assertEquals(5, policy.active().travelled());
        now++;
        position = START;
        assertEquals(DISTANCE_LIMIT, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void movingThreatCannotDragTheGoalPastTheInitialRetreat() {
        long id = begin();
        position = policy.active().goal();
        threat = new XZ(3, 4);
        assertEquals(STANDOFF, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void completionNeedsSameGunObservedLoadingThenIdleWithMoreRounds() {
        long id = begin();
        mover = fit(gun(30, true)); // feeding complete; finishing is still not a free gun
        assertEquals(MOVE, policy.tick(id, frame()));
        assertTrue(policy.blocksFire(MOVER));
        mover = fit(gun(30, false));
        now++;
        assertEquals(COMPLETED, policy.tick(id, frame()));
        assertFalse(policy.blocksFire(MOVER));
        assertNull(policy.active());
        assertEquals(STALE_REQUEST, policy.tick(id, frame()));
    }

    @Test void interruptedReloadAndStaleCallbacksCannotClaimCompletion() {
        long id = begin();
        assertEquals(STALE_REQUEST, policy.tick(id + 1, frame()));
        assertTrue(policy.blocksFire(MOVER));
        mover = fit(LOW);
        assertEquals(INTERRUPTED, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void gunSwapCancelsRatherThanCreditingOtherAmmunition() {
        long id = begin();
        mover = fit(new Gun("different", WeaponCategory.MID, 30, 30, false, false, true));
        assertEquals(GUN_UNAVAILABLE, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void commandOrCaptainLossDoesNotWaitForTheNextLeaseBoundary() {
        for (var closed : new Gate[]{new Gate(COMMAND, TARGET, false, true, true, false, gate.plan()),
                new Gate(COMMAND, TARGET, true, false, true, false, gate.plan())}) {
            gate = closed;
            assertEquals(COMMAND_LOST, policy.request(frame()));
        }
        gate = gate(plan(100, 48, 1));
        long id = begin();
        gate = new Gate(COMMAND, TARGET, true, false, true, false, gate.plan());
        assertEquals(COMMAND_LOST, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void freshShotNeverExcusesALostLaneAndCoverageIsRechecked() {
        long id = begin();
        team = Map.of(MG, new Support(fit(gun(22, false)), true, false, 0, 104L));
        assertEquals(NO_COVERAGE, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void woundOverridesReloadAndStopsMovement() {
        long id = begin();
        mover = new Condition(true, .92, true, 0, LOADING);
        assertEquals(UNFIT, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void supportCannotBorrowTheFutureOrOutliveItsCompletedTickReceipt() {
        now = 112;
        for (long age = -1; age <= 10; age++) {
            for (long wait = -1; wait <= 9; wait++) {
                team = Map.of(MG, new Support(fit(gun(22, false)), true, true, wait, now - age));
                boolean valid = age > 0 && wait >= 0 && age + wait < 8;
                assertEquals(valid ? GRANTED : NO_COVERAGE, new OpenReloadPolicy().request(frame()),
                        "age=" + age + ", wait=" + wait);
            }
        }
    }

    @Test void supportBudgetUsesTheRemainingWindowAndEachDutyCadence() {
        gate = gate(plan(100, 48, 2));
        team = Map.of(MG, support(16, 103L), RIFLE, support(25, 103L));
        assertEquals(NO_COVERAGE, policy.request(frame())); // direct fire needs 6 + ceil(40/2)
        team = Map.of(MG, support(16, 103L), RIFLE, support(26, 103L));
        long id = begin();
        for (; now <= 108; now++) {
            team = Map.of(MG, now == 108 ? support(15, 107L) : support(16, 103L),
                    RIFLE, now == 108 ? support(24, 107L) : now >= 106 ? support(25, 105L) : support(26, 103L));
            assertEquals(MOVE, policy.tick(id, frame()));
        }
        team = Map.of(MG, support(15, 107L), RIFLE, support(23, 107L));
        assertEquals(NO_COVERAGE, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void receiptsCannotSurviveAPlanSectorOrDutyMismatch() {
        var otherTarget = new Assignment(Duty.SUPPRESS, Profile.STATIONARY, Optional.empty(), "other", 6);
        var expensive = new Assignment(Duty.SUPPRESS, Profile.STATIONARY, Optional.empty(), TARGET.toString(), 23);
        for (Assignment invalid : new Assignment[]{otherTarget, expensive}) {
            gate = gate(new TeamPhasePlan(Phase.HOLD_FIRE, 100, 48, 1, Map.of(
                    MOVER.toString(), order(Duty.OVERWATCH), MG.toString(), invalid)));
            assertEquals(NO_COVERAGE, policy.request(frame()));
        }
        gate = gate(new TeamPhasePlan(Phase.HOLD_FIRE, 100, 48, 1, Map.of(
                MOVER.toString(), order(Duty.OVERWATCH), MG.toString(), order(Duty.SUPPRESS),
                RIFLE.toString(), order(Duty.RELOAD))));
        assertEquals(BUSY, policy.request(frame()));
        gate = gate(new TeamPhasePlan(Phase.LIMITED_ADVANCE, 100, 48, 1, gate.plan().assignments()));
        assertEquals(NO_WINDOW, policy.request(frame()));
    }

    @Test void periodicRealFireCanSustainButNeverRenewTheFixedDeadline() {
        team = Map.of(MG, support(30, 103L));
        long id = begin();
        long until = policy.active().until();
        XZ goal = policy.active().goal();
        for (; now < until; now++) {
            long age = (now - 104) % 4 + 1;
            team = Map.of(MG, new Support(fit(gun(30 - (int) ((now - 104) / 4), false)),
                    true, true, 4 - age, now - age));
            position = new XZ(12 + .06 * (now - 104), 16 + .08 * (now - 104));
            assertEquals(MOVE, policy.tick(id, frame()));
            assertEquals(until, policy.active().until());
            assertEquals(goal, policy.active().goal());
            assertEquals(.1 * (now - 104), policy.active().travelled(), 1e-9);
            assertEquals(Set.of(MG), policy.active().coverers());
            assertTrue(policy.blocksFire(MOVER));
        }
        assertEquals(TIMED_OUT, policy.tick(id, frame()));
        assertNull(policy.active());
    }

    @Test void sameTickReplayTimeReversalAndMissingSamplesCannotKeepTheLeaseAlive() {
        for (long tick : new long[]{103, 104, 106, 110}) {
            var scenario = new OpenReloadPolicyTest();
            long id = scenario.begin();
            scenario.now = tick;
            assertEquals(SAMPLE_GAP, scenario.policy.tick(id, scenario.frame()));
            assertNull(scenario.policy.active());
        }
        assertEquals(GRANTED, policy.request(frame()));
        long id = policy.active().requestId();
        now++;
        mover = fit(LOADING);
        assertEquals(SAMPLE_GAP, policy.tick(id, frame())); // no immediate confirmation
    }

    @Test void cancelledMotionIsNotRefundedByPlanChangeGunSwapOrUnfinishedFeed() {
        begin();
        policy.cancel();
        policy.cancel();
        gate = gate(plan(104, 48, 1));
        mover = fit(LOW);
        reloadReady = true;
        team = Map.of(MG, support(21, 104L));
        for (Gun invalid : new Gun[]{null, LOW, gun(30, true),
                new Gun("other", WeaponCategory.MID, 29, 30, true, false, true)}) {
            policy.observeRearmed(MOVER, invalid);
            assertEquals(ALREADY_MOVED, policy.request(frame()));
        }
        assertEquals(GRANTED, new OpenReloadPolicy().request(frame())); // no history shared across squads
        policy.observeRearmed(MOVER, gun(30, false));
        assertEquals(GRANTED, policy.request(frame()));
        assertEquals(2, policy.active().requestId());
        assertEquals(STALE_REQUEST, policy.tick(1, frame()));
        assertEquals(2, policy.active().requestId());
    }

    @Test void remainingProtectionExcludesWrongCommandPressureAndUnsafeNavigation() {
        long id = begin();
        gate = new Gate(RIFLE, TARGET, true, true, true, false, gate.plan());
        assertEquals(PLAN_CHANGED, policy.tick(id, frame()));
        var pressure = new OpenReloadPolicyTest();
        id = pressure.begin();
        pressure.mover = new Condition(true, .95, false, 1.5, LOADING);
        assertEquals(UNFIT, pressure.policy.tick(id, pressure.frame()));
        var border = new OpenReloadPolicyTest();
        id = border.begin();
        border.routeSafe = false;
        assertEquals(UNSAFE_ROUTE, border.policy.tick(id, border.frame()));
    }

    @Test void arithmeticDoesNotWrapNearEndOfTickRange() {
        now = Long.MAX_VALUE - 39;
        gate = gate(plan(now - 1, 48, 1));
        team = Map.of(MG, support(18, now - 1));
        assertEquals(NO_WINDOW, policy.request(frame()));
        now--;
        gate = gate(plan(now - 1, 48, 1));
        team = Map.of(MG, support(18, now - 1));
        assertEquals(GRANTED, policy.request(frame()));
        assertEquals(Long.MAX_VALUE, policy.active().until());
    }
}
