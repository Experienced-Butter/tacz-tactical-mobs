package com.example.tacztactical.runtime;

import com.example.tacztactical.core.CombatState;
import com.example.tacztactical.core.CommandState;
import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.OrderType;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WeaponObservation;
import com.example.tacztactical.core.cover.CoverTactics;
import com.example.tacztactical.core.cover.CoverTactics.*;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import com.example.tacztactical.core.strategy.EnvironmentTactics;
import com.example.tacztactical.core.strategy.StrategicAdvisor;
import com.example.tacztactical.core.strategy.StrategicAdvisor.Tempo;
import com.example.tacztactical.core.strategy.TacticalRoster;
import com.example.tacztactical.integration.tacz.TaczGunAdapter.Shot;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

import static com.example.tacztactical.core.OrderType.*;
import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.cover.CoverTactics.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;

/** The actual runtime data path up to the world, entity and gun boundaries. */
class JungleStrategyRuntimeTest {
    private static final BattleEnvironment CLOSE = BattleEnvironment.of(EnvironmentKind.CLOSE);
    private static final BattleEnvironment BROKEN = BattleEnvironment.of(EnvironmentKind.BROKEN);
    private static final BattleEnvironment OPEN = BattleEnvironment.of(EnvironmentKind.OPEN);
    private static final UUID ID = new UUID(0, 10), TARGET = new UUID(0, 99);
    private static final Vec3 CONTACT = new Vec3(40, 0, 0);
    private static final Foot HIDE = new Foot(0, 64, 0);
    private static final Point EAST = new Point(12.5, 65.62, .5);
    private static final Field TRUNK = new Field() {
        public boolean hard(int x, int y, int z) { return x == 1 && z == 0 && (y == 64 || y == 65); }
        public boolean walkable(Foot f) { return f.y() == 64 && !hard(f.x(), f.y(), f.z()); }
    };

    private static Encounter team(TacticalDoctrine doctrine, boolean arena) {
        var e = new Encounter(ID, Vec3.ZERO, 5, ID, doctrine, arena);
        if (arena) e.environment = CLOSE;
        for (var role : List.of(RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER)) {
            e.add(new UUID(1, e.members.size()), role);
        }
        return e;
    }

    private static Encounter contact() {
        var e = team(TacticalDoctrine.LINE_INFANTRY, true);
        e.engage(TARGET, 100);
        e.lastSeen = CONTACT;
        e.seenAt = 100;
        e.trackProgress(100);
        return e;
    }

    private static Encounter.Member member(Encounter e, Role role) {
        return e.members.values().stream().filter(m -> m.role == role).findFirst().orElseThrow();
    }

    private static StrategicAdvisor.Snapshot healthy(Encounter e, long now) {
        return SquadTactics.snapshot(e, now, true, m -> 1);
    }

    private static Encounter phase(OrderType order) {
        var e = contact();
        assertTrue(SquadTactics.rotate(e, 100, healthy(e, 100)));
        if (order == FLANK) assertTrue(SquadTactics.rotate(e, 136, healthy(e, 136)));
        assertEquals(order, e.command.type());
        return e;
    }

    private static PeekController peek(Role role, Purpose purpose, BattleEnvironment env) {
        var actor = new Member("s", role, HIDE, purpose);
        Optional<Peek> window = purpose == RELAY ? Optional.empty()
                : Optional.of(CoverTactics.peeks(TRUNK, HIDE, List.of(EAST), role).getFirst());
        var a = new Assignment(actor, new Candidate("trunk", HIDE), Status.SAFE, window,
                purpose == RELAY ? Event.RELAY : Event.COVER_SELECT);
        return new PeekController(a, TARGET, EAST, 100, HOLD, env);
    }

    @Test void deploymentAndRosterLockDoNotInventAnOldFirefight() {
        var e = team(TacticalDoctrine.ASSAULT, true);
        e.rival = new UUID(2, 1);
        assertFalse(CombatTarget.canRefreshRoster(e));
        assertEquals(0, e.sinceContact(30000, -1));
        e.engage(TARGET, 30000);
        e.lastSeen = CONTACT;
        e.seenAt = 30000;
        e.trackProgress(30000);
        assertEquals(30000, e.engagedSince);
        assertEquals(0, healthy(e, 30000).ticksSinceHit());
        assertEquals(Tempo.CLOSE_BOUNDING, StrategicAdvisor.advise(CLOSE, e.profile, healthy(e, 30000)).tempo());
    }

    @Test void firstTickImpactAndSubsequentIncrementsAloneResetProgress() {
        var e = team(TacticalDoctrine.ASSAULT, true);
        e.confirmedHits = 1;
        e.engage(TARGET, 100);
        assertEquals(100, e.lastHitAt);
        member(e, ASSAULTER).shots = 40;
        e.trackProgress(115);
        assertEquals(15, healthy(e, 115).ticksSinceHit());
        e.confirmedHits += 2;
        e.trackProgress(117);
        e.trackProgress(117);
        e.confirmedHits++;
        e.trackProgress(118);
        e.trackProgress(379);
        assertEquals(4, e.progressHits);
        assertEquals(118, e.lastHitAt);
        assertEquals(261, healthy(e, 379).ticksSinceHit());
    }

    @Test void patrolAndReengagementBaselineLifetimeHitsWithoutResettingScore() {
        var e = phase(FLANK);
        e.confirmedHits = 7;
        e.trackProgress(150);
        e.patrol();
        assertNull(e.directive);
        assertNull(e.command);
        assertEquals(-1, e.lastVisualAt);
        assertEquals(-1, e.engagedSince);
        assertEquals(0, e.orderIndex);
        e.engage(TARGET, 500);
        assertEquals(7, e.confirmedHits);
        assertEquals(-1, e.lastHitAt);
        assertEquals(35, healthy(e, 535).ticksSinceHit());
    }

    @Test void ordinarySavedTotalsAreNotNewImpactsAndNoArenaEnvironmentLeaks() {
        var e = team(TacticalDoctrine.ASSAULT, false);
        e.engage(TARGET, 30);
        e.confirmedHits = 4;
        var restored = EncounterCodec.read(EncounterCodec.write(e));
        assertNotNull(restored);
        assertEquals(OPEN, restored.environment);
        assertNull(restored.directive);
        restored.trackProgress(900);
        assertEquals(-1, restored.lastHitAt);
        restored.confirmedHits++;
        restored.trackProgress(900);
        assertEquals(900, restored.lastHitAt);
        assertEquals(10, restored.sinceContact(910, restored.lastHitAt));
    }

    @Test void offlineTimeDoesNotAgeStrategyOrFreshenSightForActualFire() {
        var e = team(TacticalDoctrine.LINE_INFANTRY, false);
        e.engage(TARGET, 100);
        e.confirmedHits++;
        e.lastSeen = CONTACT;
        e.seenAt = 112;
        e.trackProgress(115);
        e.suspend(120);
        e.resume(1120);
        e.trackProgress(1122);
        assertEquals(7, healthy(e, 1122).ticksSinceHit());
        assertEquals(10, healthy(e, 1122).ticksSinceSeen());
        assertEquals(112, e.seenAt);
        assertEquals(1100, e.engagedSince);
        var arena = contact();
        arena.suspend(115);
        arena.resume(1115);
        assertEquals(1015, healthy(arena, 1115).ticksSinceHit());
    }

    @Test void incomingSectorAndFutureTimestampNeverCreateVisualProgress() {
        var e = contact();
        e.lastSeen = null;
        e.clue = CONTACT;
        e.seenAt = 125;
        e.trackProgress(125);
        assertEquals(100, e.lastVisualAt);
        assertTrue(healthy(e, 125).searching());
        e.lastSeen = CONTACT;
        e.seenAt = 130;
        e.trackProgress(129);
        assertEquals(29, healthy(e, 129).ticksSinceSeen());
        e.trackProgress(130);
        assertEquals(0, healthy(e, 130).ticksSinceSeen());
    }

    @Test void replacementTargetInheritsTeamProgressButNotOldVisualOrOrders() {
        var e = phase(FLANK);
        e.confirmedHits++;
        e.trackProgress(145);
        e.engage(new UUID(0, 98), 150);
        assertEquals(100, e.engagedSince);
        assertEquals(5, healthy(e, 150).ticksSinceHit());
        assertTrue(healthy(e, 150).searching());
        assertEquals(-1, e.lastVisualAt);
        assertNull(e.lastSeen);
        assertNull(e.directive);
        assertNull(e.command);
    }

    @Test void snapshotUsesOwnRosterCriticalHealthAndThreatBoundary() {
        var e = contact();
        e.members.remove(member(e, SHOTGUNNER).id);
        e.threatUntil = 120;
        var s = SquadTactics.snapshot(e, 119, true, m -> m.role == RIFLEMAN ? .1 : .9);
        assertEquals(5, s.initialSize());
        assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN, ASSAULTER), s.aliveRoles());
        assertEquals(.7, s.meanHealth(), 1e-9);
        assertEquals(.1, s.minHealth());
        assertEquals(1, s.critical());
        assertTrue(s.underFire());
        assertFalse(healthy(e, 120).underFire());
        assertNull(SquadTactics.snapshot(e, 120, true, m -> m.role == RIFLEMAN ? -1 : 1));
    }

    @Test void fourDoctrinesRetainSizeAndActuallyAlternateDeliveredOrders() {
        for (var d : TacticalDoctrine.values()) {
            var template = SquadDeployment.roles(d, 8, 5, null, new Random(17));
            var roles = TacticalRoster.adapt(template, CLOSE);
            assertEquals(5, template.size());
            assertEquals(template.size(), roles.size());
            assertEquals(1, roles.stream().filter(r -> r == CAPTAIN).count());
            assertTrue(roles.stream().filter(r -> r.defaultWeapon() == WeaponCategory.CLOSE).count() >= 3);
            var e = new Encounter(ID, Vec3.ZERO, roles.size(), ID, d, true);
            e.environment = CLOSE;
            for (Role r : roles) e.add(new UUID(3, e.members.size()), r);
            e.engage(TARGET, 100);
            e.lastSeen = CONTACT;
            long now = 100;
            for (int i = 0; i < 4; i++) {
                e.seenAt = now;
                e.trackProgress(now);
                assertTrue(SquadTactics.reviewDue(e, now));
                var s = healthy(e, now);
                assertEquals(i, s.orderIndex());
                assertEquals(i == 0 ? null : i % 2 == 1 ? SUPPRESS : FLANK, s.currentOrder());
                assertTrue(SquadTactics.rotate(e, now, s));
                assertEquals(i % 2 == 0 ? SUPPRESS : FLANK, e.command.type());
                assertEquals(now + (d == TacticalDoctrine.ASSAULT ? 30 : 36), e.nextOrder);
                assertFalse(SquadTactics.rotate(e, now + 1, healthy(e, now + 1)));
                assertEquals(i + 1, e.orderIndex);
                now = e.nextOrder;
            }
        }
    }

    @Test void reviewGateAllowsRouteChecksButHonoursHoldAndAbsentLeader() {
        var e = phase(SUPPRESS);
        assertFalse(SquadTactics.reviewDue(e, 135));
        assertTrue(SquadTactics.reviewDue(e, 136));
        e.proposedRear = Vec3.ZERO;
        assertTrue(SquadTactics.reviewDue(e, 135));
        e.holdUntil = 140;
        assertFalse(SquadTactics.reviewDue(e, 136));
        assertFalse(SquadTactics.rotate(e, 136, healthy(e, 136)));
        e.captain = null;
        assertFalse(SquadTactics.reviewDue(e, 140));
        assertFalse(SquadTactics.update(null, e, 140));
    }

    @Test void radioWindowIsHalfOpenAndCannotSubstituteADifferentOrder() {
        var e = phase(FLANK);
        assertFalse(e.awaitingDirective(135, true));
        assertTrue(e.awaitingDirective(140, true));
        assertFalse(e.awaitingDirective(140, false));
        assertNull(e.directiveFor(140, true));
        assertFalse(e.awaitingDirective(141, true));
        assertSame(e.directive, e.directiveFor(141, true));
        assertNull(e.directiveFor(141, false));
        assertSame(e.directive, e.directiveFor(176, true));
        assertNull(e.directiveFor(177, true));
        e.command = new CommandState(SUPPRESS, 136, 141, 177);
        assertFalse(e.awaitingDirective(140, true));
        assertNull(e.directiveFor(142, true));
    }

    @Test void clueOnlySearchAlternatesSweepAndConsolidationWithoutFakeSight() {
        var e = contact();
        e.lastSeen = null;
        e.clue = CONTACT;
        e.state = CombatState.SEARCH;
        assertTrue(SquadTactics.rotate(e, 100, healthy(e, 100)));
        assertEquals("sweep_contact", e.directive.reason());
        assertTrue(CoverCoordinator.sweeping(e, ASSAULTER, e.directiveFor(105, true)));
        assertFalse(CoverCoordinator.sweeping(e, RIFLEMAN, e.directiveFor(105, true)));
        assertTrue(SquadTactics.rotate(e, 136, healthy(e, 136)));
        assertEquals(OVERWATCH, e.command.type());
        assertFalse(CoverCoordinator.sweeping(e, SHOTGUNNER, e.directiveFor(141, true)));
        assertNull(e.lastSeen);
    }

    @Test void noHitPressureStartsAfterNotAt160AndAConfirmedHitEndsIt() {
        var e = contact();
        e.seenAt = 260;
        e.trackProgress(260);
        assertEquals(Tempo.CLOSE_BOUNDING, StrategicAdvisor.advise(CLOSE, e.profile, healthy(e, 260)).tempo());
        assertTrue(SquadTactics.rotate(e, 261, healthy(e, 261)));
        assertEquals("stalled_bound", e.directive.reason());
        assertTrue(e.directive.advance());
        e.confirmedHits++;
        e.trackProgress(290);
        assertTrue(SquadTactics.rotate(e, 297, healthy(e, 297)));
        assertEquals(Tempo.CLOSE_BOUNDING, e.directive.tempo());
        assertEquals(SUPPRESS, e.command.type());
    }

    @Test void fragileTeamHoldsAndActiveWithdrawalIsNeverRenewedByRotation() {
        var e = contact();
        var s = SquadTactics.snapshot(e, 100, true, m -> .35);
        assertTrue(SquadTactics.rotate(e, 100, s));
        assertEquals(HOLD, e.command.type());
        assertEquals(Tempo.DEFENSIVE, e.directive.tempo());
        assertFalse(CoverCoordinator.maneuver(ASSAULTER, e.directiveFor(105, true)));
        e.state = CombatState.WITHDRAWING;
        e.clearCommand();
        e.command = new CommandState(WITHDRAW_TEAM, 110, 110, 430);
        var original = e.command;
        assertFalse(SquadTactics.rotate(e, 160, healthy(e, 160)));
        assertSame(original, e.command);
        assertNull(e.directive);
        assertEquals(1, e.orderIndex);
    }

    @Test void noTeamDisarmsInsteadOfErasingThreatOrRetryingEachTick() {
        var e = phase(FLANK);
        e.members.values().removeIf(m -> m.role != CAPTAIN);
        e.threatUntil = 200;
        assertFalse(SquadTactics.rotate(e, 172, healthy(e, 172)));
        assertEquals(212, e.nextOrder);
        assertEquals(200, e.threatUntil);
        assertNull(e.command);
        assertNull(e.directive);
        assertFalse(SquadTactics.rotate(e, 173, healthy(e, 173)));
        assertEquals(212, e.nextOrder);
        assertEquals(2, e.orderIndex);
    }

    @Test void deadOrMissingCaptainCannotAuthorizeEvenAPreviouslyDeliveredBound() {
        var e = phase(FLANK);
        var dead = SquadTactics.snapshot(e, 172, false, m -> 1);
        assertFalse(dead.captainAlive());
        assertEquals(Tempo.INDEPENDENT, StrategicAdvisor.advise(CLOSE, e.profile, dead).tempo());
        assertFalse(SquadTactics.rotate(e, 172, dead));
        assertNull(e.command);
        e.members.remove(e.captain);
        e.captain = null;
        assertFalse(healthy(e, 212).captainAlive());
        assertNull(e.directiveFor(212, true));
        assertFalse(SquadTactics.update(null, e, 212));
    }

    @Test void onlyMobileRolesAdvanceAndOnlyOnTheDeliveredBound() {
        for (OrderType order : List.of(SUPPRESS, FLANK)) {
            var e = phase(order);
            var directive = e.directiveFor(e.command.deliveryTick(), true);
            for (Role role : List.of(ASSAULTER, SHOTGUNNER, RIFLEMAN, CAPTAIN, MACHINE_GUNNER)) {
                Purpose expected = order == SUPPRESS ? STATION : role == ASSAULTER ? RELAY : role == SHOTGUNNER ? ADVANCE : STATION;
                assertEquals(expected, CoverCoordinator.purpose(role, order, 22, true, CLOSE, directive));
                assertEquals(expected != STATION, CoverCoordinator.maneuver(role, directive));
            }
        }
        assertEquals(STATION, CoverCoordinator.purpose(ASSAULTER, HOLD, 20, true, CLOSE, phase(FLANK).directive));
        assertNull(CoverCoordinator.purpose(ASSAULTER, WITHDRAW_TEAM, 30, true, CLOSE, null));
    }

    @Test void unlinkedCloseQuartersMembersKeepPersonalPushButNotCommandAuthority() {
        var e = phase(SUPPRESS);
        var advice = TacticAdvisor.advise(e.reports.primary(105));
        for (Role r : List.of(ASSAULTER, SHOTGUNNER)) {
            assertTrue(CoverCoordinator.pushes(e, r, advice, false));
            assertFalse(CoverCoordinator.maneuver(r, e.directiveFor(105, false)));
            assertEquals(r == ASSAULTER ? RELAY : ADVANCE, CoverCoordinator.purpose(r, HOLD, 15, true, CLOSE, null));
            assertEquals(STATION, CoverCoordinator.purpose(r, HOLD, 5, true, CLOSE, null));
        }
        assertFalse(CoverCoordinator.pushes(e, CAPTAIN, advice, false));
    }

    @Test void openGroundPreservesAllLegacyCoverAndFireBranches() {
        var d = phase(FLANK).directive;
        var e = team(TacticalDoctrine.FIRE_SUPPORT, false);
        e.engage(TARGET, 10);
        var advice = TacticAdvisor.advise(e.reports.primary(10));
        assertEquals(GunnerBrain.preferredRange(e.profile, advice), EnvironmentTactics.preferredRange(e.profile, RIFLEMAN, OPEN, advice));
        for (Role role : Role.values()) {
            assertEquals(FireControl.range(role), FireControl.range(role, OPEN));
            for (boolean push : List.of(true, false)) {
                assertEquals(FireControl.burstLimit(role, push, 20), FireControl.burstLimit(role, push, 20, OPEN));
                for (OrderType type : OrderType.values()) for (int distance : List.of(6, 9, 18)) {
                    assertEquals(CoverCoordinator.purpose(role, type, distance, push),
                            CoverCoordinator.purpose(role, type, distance, push, OPEN, d));
                }
            }
        }
        assertTrue(FireControl.suppressing(e, member(e, RIFLEMAN), HOLD));
        assertTrue(FireControl.suppressing(e, member(e, ASSAULTER), SUPPRESS));
    }

    @Test void openSniperAdviceUsesOnlyFreshReportsAndNeverOverridesSearchOrDefense() {
        var e = team(TacticalDoctrine.ASSAULT, false);
        e.engage(TARGET, 100);
        e.lastSeen = CONTACT;
        e.reports.observe(new WeaponObservation(TARGET, WeaponCategory.SNIPER, 100, 1));
        assertTrue(SquadTactics.rotate(e, 100, healthy(e, 100)));
        assertEquals("weapon_advice", e.directive.reason());
        assertEquals(SUPPRESS, e.command.type());
        assertFalse(e.directive.advance());
        e.state = CombatState.SEARCH;
        assertTrue(SquadTactics.rotate(e, 140, healthy(e, 140)));
        assertEquals(SCOUT, e.command.type());
        e.state = CombatState.ENGAGED;
        assertTrue(SquadTactics.rotate(e, 180, SquadTactics.snapshot(e, 180, true, m -> .3)));
        assertEquals(HOLD, e.command.type());
        assertTrue(SquadTactics.rotate(e, 300, healthy(e, 300)));
        assertEquals(FLANK, e.command.type());
        assertEquals("doctrine_rotation", e.directive.reason());
    }

    @Test void stationTravelIsLocalButRelaysMayStageBeyondFiringRange() {
        var station = new Member("r", RIFLEMAN, HIDE, STATION);
        assertEquals(5, CoverCoordinator.travel(station, HIDE, EAST, 5, CLOSE));
        assertEquals(-1, CoverCoordinator.travel(station, HIDE, EAST, 5.01, CLOSE));
        assertEquals(8, CoverCoordinator.travel(station, HIDE, EAST, 8, BROKEN));
        assertEquals(-1, CoverCoordinator.travel(station, HIDE, EAST, 9, BROKEN));
        var far = new Point(40.5, 65.62, .5);
        assertEquals(-1, CoverCoordinator.travel(station, HIDE, far, 1, CLOSE));
        var relay = new Member("a", ASSAULTER, HIDE, RELAY);
        assertEquals(6, CoverCoordinator.travel(relay, new Foot(6, 64, 0), far, 6, CLOSE));
        assertEquals(-1, CoverCoordinator.travel(relay, new Foot(1, 64, 0), far, 1, CLOSE));
    }

    @Test void strandedSupportHasOneLocalAdjustmentNotAContinuousCharge() {
        var e = phase(SUPPRESS);
        var m = member(e, RIFLEMAN);
        assertNull(GunnerBrain.supportStep(e, m, Vec3.ZERO, false, true, 104, 13));
        var step = GunnerBrain.supportStep(e, m, Vec3.ZERO, false, true, 105, 13);
        assertEquals(new Vec3(4, 0, 0), step);
        assertNull(GunnerBrain.supportStep(e, m, step, false, true, 106, 13));
        assertNull(GunnerBrain.supportStep(e, m, Vec3.ZERO, false, false, 105, 13));
        assertNull(GunnerBrain.supportStep(e, member(e, ASSAULTER), Vec3.ZERO, false, true, 105, 7));
        var bound = phase(FLANK);
        assertNull(GunnerBrain.supportStep(bound, member(bound, CAPTAIN), Vec3.ZERO, false, true, 141, 13));
    }

    @Test void supportCannotChaseCluesStaleReportsOrLeaveAnEffectiveLane() {
        var e = phase(SUPPRESS);
        var m = member(e, CAPTAIN);
        m.sight = new Vec3(26, 0, 0);
        assertNull(GunnerBrain.supportStep(e, m, Vec3.ZERO, true, true, 105, 13));
        m.sight = CONTACT;
        assertNotNull(GunnerBrain.supportStep(e, m, Vec3.ZERO, true, true, 105, 13));
        m.hurtUntil = 106;
        assertNull(GunnerBrain.supportStep(e, m, Vec3.ZERO, false, true, 105, 13));
        m.hurtUntil = 0;
        e.seenAt = 24;
        assertNull(GunnerBrain.supportStep(e, m, Vec3.ZERO, false, true, 105, 13));
        e.seenAt = 105;
        e.clue = e.lastSeen;
        e.lastSeen = null;
        assertNull(GunnerBrain.supportStep(e, m, Vec3.ZERO, false, true, 105, 13));
    }

    @Test void sameAssignmentSurvivesTransmissionButYieldsToNewDeliveredPurpose() {
        var station = peek(ASSAULTER, STATION, CLOSE);
        var relay = peek(ASSAULTER, RELAY, CLOSE);
        var e = phase(FLANK);
        assertFalse(station.orderConflict(e, HOLD, true, 140, true));
        assertTrue(station.orderConflict(e, FLANK, true, 141, true));
        assertFalse(relay.orderConflict(e, FLANK, true, 141, true));
        assertTrue(SquadTactics.rotate(e, 172, healthy(e, 172)));
        assertFalse(relay.orderConflict(e, HOLD, true, 176, true));
        assertTrue(relay.orderConflict(e, SUPPRESS, true, 177, true));
        assertFalse(station.orderConflict(e, SUPPRESS, true, 177, true));
        assertNull(relay.hiddenPeek(TRUNK, CoverField.center(HIDE), List.of(EAST), false));
        assertFalse(CoverTactics.allows(ASSAULTER, Status.INVALID, STATION));
    }

    @Test void allocatorHiddenWindowAndActualFeetUseTheSameEnvironmentRange() {
        var far = List.of(new Point(38.5, 65.62, .5));
        var open = peek(RIFLEMAN, STATION, OPEN);
        var close = peek(RIFLEMAN, STATION, CLOSE);
        var window = open.hiddenPeek(TRUNK, CoverField.center(HIDE), far, false);
        assertNotNull(window);
        var pos = CoverField.center(window.feet());
        assertTrue(CoverCoordinator.usablePeek(TRUNK, open.assignment.member(), HIDE, far, OPEN));
        assertTrue(PeekController.atFiringPoint(TRUNK, pos, window, RIFLEMAN, far, OPEN));
        assertFalse(CoverCoordinator.usablePeek(TRUNK, close.assignment.member(), HIDE, far, CLOSE));
        assertNull(close.hiddenPeek(TRUNK, CoverField.center(HIDE), far, false));
        assertFalse(PeekController.atFiringPoint(TRUNK, pos, window, RIFLEMAN, far, CLOSE));
        assertFalse(PeekController.atFiringPoint(TRUNK, CoverField.center(HIDE), window, RIFLEMAN, far, OPEN));
    }

    @Test void suppressAndFlankReserveLongBurstsForTheBaseOfFire() {
        for (OrderType order : List.of(SUPPRESS, FLANK)) {
            var e = phase(order);
            for (var m : e.members.values()) {
                assertEquals(m.role == RIFLEMAN || m.role == CAPTAIN, FireControl.suppressing(e, m, order));
            }
            assertFalse(MovementState.RUN.canShoot());
            assertTrue(FireControl.suppressing(e, new Encounter.Member(ID, MACHINE_GUNNER, 7), order));
        }
        assertEquals(32, FireControl.range(CAPTAIN, CLOSE));
        assertEquals(36, FireControl.range(MACHINE_GUNNER, CLOSE));
        assertEquals(44, FireControl.range(SNIPER, CLOSE));
        assertEquals(42, FireControl.range(RIFLEMAN, BROKEN));
        assertEquals(12, FireControl.range(SHOTGUNNER, CLOSE));
        assertEquals(21, FireControl.range(ASSAULTER, CLOSE));
    }

    @Test void closeBurstCapRespectsPeekLimitAndRealGunOutcomes() {
        int limit = FireControl.burstLimit(ASSAULTER, false, 20, CLOSE);
        assertEquals(3, limit);
        assertEquals(2, FireControl.burstLimit(ASSAULTER, false, 2, CLOSE));
        assertEquals(5, FireControl.burstLimit(ASSAULTER, false, 20, OPEN));
        assertEquals(9, FireControl.burstLimit(RIFLEMAN, true, 20, CLOSE));
        assertEquals(FireControl.Outcome.SHOT, FireControl.outcome(Shot.SUCCESS, 2, limit));
        assertEquals(FireControl.Outcome.LAST_SHOT, FireControl.outcome(Shot.SUCCESS, 3, limit));
        assertEquals(FireControl.Outcome.WAIT, FireControl.outcome(Shot.COOL_DOWN, 3, limit));
        assertEquals(FireControl.Outcome.END, FireControl.outcome(Shot.NO_AMMO, 3, limit));
        assertTrue(FireControl.crossesAlly(Vec3.ZERO, CONTACT, new AABB(2, -1, -1, 3, 1, 1)));
    }

    @Test void idleArenaHasNoSharedEnvironmentAndTraceEscapesNestedValues() {
        var manager = new SquadManager();
        assertFalse(manager.arena.stop(null, manager));
        assertNull(manager.arena.environment());
        var e = phase(FLANK);
        var line = TacticalTrace.line(136, 136, "ORDER", e, member(e, CAPTAIN), "tempo", e.directive.tempo(),
                "advance", e.directive.advance(), "reason", e.directive.reason(), "summary", e.environment.summary());
        assertTrue(line.contains("event=ORDER"));
        assertTrue(line.contains("tempo=CLOSE_BOUNDING advance=true reason=close_bound"));
        assertTrue(line.contains("summary=CLOSE,cells_0,"));
    }
}
