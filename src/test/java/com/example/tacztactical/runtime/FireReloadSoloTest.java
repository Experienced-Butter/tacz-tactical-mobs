package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.RecoveryManeuverPolicy;
import com.example.tacztactical.core.team.ShortRangePolicy;
import com.example.tacztactical.core.team.TeamPhasePlan.Duty;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.core.team.ShortRangePolicy.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

class FireReloadSoloTest {
    @Test void recoveryCanCrossIdealWithoutExtendingAnExpiredChain() {
        var band = new EngagementBand(19, 30);
        var safe = RecoveryManeuverPolicy.Origin.SAFE;
        assertNotNull(RecoveryManeuverPolicy.routePurpose(safe, band, 18, 15, 0));
        assertNotNull(RecoveryManeuverPolicy.routePurpose(safe, band, 40, 35, 0));
        assertNull(RecoveryManeuverPolicy.routePurpose(safe, band, 18, 15, Integer.MAX_VALUE));
        assertNull(RecoveryManeuverPolicy.routePurpose(safe, band, 18, Double.NaN, 0));
    }

    @Test void emptyEvenWithFireOrderAndNoTacticalWindow() {
        assertTrue(FieldReload.required(0, 30, false, true, true));
        assertFalse(FieldReload.required(-1, 30, true, false, false));
        assertFalse(FieldReload.required(0, 0, true, false, false));
    }

    @Test void tacticalDoesNotTakeAwayALiveGun() {
        assertFalse(FieldReload.required(1, 30, true, true, false));
        assertFalse(FieldReload.required(1, 30, true, false, true));
        assertFalse(FieldReload.required(1, 30, false, false, false));
        assertFalse(FieldReload.required(10, 30, true, false, false));
        assertTrue(FieldReload.required(9, 30, true, false, false));
    }

    @Test void detourUsesWalkedLengthNotRadiusAndFailsClosed() {
        assertTrue(FieldReload.acceptable(3, 1, true, true, true));
        assertTrue(FieldReload.acceptable(2.9, -1, true, true, true));
        assertFalse(FieldReload.acceptable(3.001, 0, true, true, true));
        assertFalse(FieldReload.acceptable(Double.NaN, 0, true, true, true));
        assertFalse(FieldReload.acceptable(2, -2, true, true, true));
        assertFalse(FieldReload.acceptable(2, 0, false, true, true));
        assertFalse(FieldReload.acceptable(2, 0, true, false, true));
        assertFalse(FieldReload.acceptable(2, 0, true, true, false));
    }

    @Test void arrivalExpiryAndLossOfReservationAllEndTheWalk() {
        assertTrue(FieldReload.keepWalking(23, 24, true, false));
        assertFalse(FieldReload.keepWalking(24, 24, true, false));
        assertFalse(FieldReload.keepWalking(1, 24, false, false));
        assertFalse(FieldReload.keepWalking(2, 24, true, true));
    }

    @Test void eachActorKeepsItsOwnDuty() {
        for (Duty duty : Duty.values()) {
            boolean blocks = switch (duty) {
                case MOVE, RELOAD, FLANK, EVACUATE, DECOY -> true;
                case AIMED_FIRE, CLOSE_FIRE, OVERWATCH, SUPPRESS -> false;
            };
            assertEquals(blocks, TeamPhaseDirector.conflicts(duty, false), duty.name());
            assertEquals(blocks && duty != Duty.MOVE, TeamPhaseDirector.conflicts(duty, true), duty.name());
            assertFalse(TeamPhaseDirector.conflicts(null, false));
        }
    }

    @Test void r85CaptainMayStopInsideActualEnvelopeOnly() {
        var env = BattleEnvironment.of(com.example.tacztactical.core.strategy.EnvironmentKind.BROKEN);
        assertEquals(42, FireControl.range(Role.CAPTAIN, env));
        assertTrue(GunnerBrain.shouldStopForShot(Role.CAPTAIN, env, true, 41.97, .91));
        assertFalse(GunnerBrain.shouldStopForShot(Role.CAPTAIN, env, true, 42.01, .91));
        assertFalse(GunnerBrain.shouldStopForShot(Role.CAPTAIN, env, false, 41.97, .91));
        assertFalse(GunnerBrain.shouldStopForShot(Role.CAPTAIN, env, true, 41.97, .01));
    }

    @Test void shortGunStopsBeforePreferredBandAndAdvancesWhenLaneIsLost() {
        assertEquals(ENGAGE, ShortRangePolicy.decide(Role.ASSAULTER, true, false, true, true, 20.9, 21, true));
        assertEquals(ADVANCE, ShortRangePolicy.decide(Role.ASSAULTER, true, false, true, true, 20.9, 21, false));
        assertEquals(ADVANCE, ShortRangePolicy.decide(Role.ASSAULTER, true, false, true, true, 21.1, 21, true));
        assertEquals(TEAM, ShortRangePolicy.decide(Role.ASSAULTER, true, false, true, false, 20.9, 21, true));
        assertEquals(TEAM, ShortRangePolicy.decide(Role.ASSAULTER, true, false, false, true, 20.9, 21, true));
    }

    @Test void safeCoverMayBeInsideIdealButThreatBoundaryStaysHard() {
        var band = new EngagementBand(20, 30);
        assertTrue(TeamPhaseDirector.safeForward(28, 18, false));
        assertFalse(TeamPhaseDirector.safeForward(28, 29, false));
        assertFalse(TeamPhaseDirector.safeForward(28, 11, true));
        assertTrue(TeamPhaseDirector.positionBonus(band, 28, 20) > TeamPhaseDirector.positionBonus(band, 28, 14));
        assertNotNull(RecoveryManeuverPolicy.routePurpose(RecoveryManeuverPolicy.Origin.SAFE, band, 22, 16, 1));
        assertNull(RecoveryManeuverPolicy.routePurpose(RecoveryManeuverPolicy.Origin.SAFE, band, 22, 11, 1));
    }

    @Test void healthyRosterIsNotASubstituteForTheLivingRoster() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 2);
        var c = e.add(UUID.randomUUID(), Role.CAPTAIN);
        e.captain = c.id;
        assertFalse(e.loneCaptain(false));
        assertTrue(e.loneCaptain(true));
        var ally = e.add(UUID.randomUUID(), Role.RIFLEMAN);
        ally.missingSince = 1;
        assertFalse(e.loneCaptain(true));
        e.members.remove(c.id);
        e.captain = ally.id;
        assertFalse(e.loneCaptain(true));
    }

    @Test void disbandOncePreservesTargetAndPhysicalReload() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        var c = e.add(UUID.randomUUID(), Role.CAPTAIN);
        e.captain = c.id;
        var target = UUID.randomUUID();
        e.target = target;
        c.reloadStarted = 9;
        c.advancePermit = true;
        var phase = e.phase;
        var conflict = e.conflict;
        var line = e.openLine;
        e.disbandForSolo(null, 10);
        assertTrue(e.soloCaptain);
        assertNotSame(phase, e.phase);
        assertNotSame(conflict, e.conflict);
        assertNotSame(line, e.openLine);
        assertNull(e.command);
        assertNull(e.squadCommand);
        assertFalse(c.advancePermit);
        assertEquals(9, c.reloadStarted);
        assertEquals(target, e.target);
        phase = e.phase;
        c.aimSince = 11;
        e.disbandForSolo(null, 12);
        assertSame(phase, e.phase);
        assertEquals(11, c.aimSince);
    }
}
