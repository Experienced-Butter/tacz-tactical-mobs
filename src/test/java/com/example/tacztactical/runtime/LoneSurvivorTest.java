package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static com.example.tacztactical.core.MovementState.RUN;
import static com.example.tacztactical.core.WeaponCategory.*;
import static com.example.tacztactical.runtime.LeaderlessAdvance.Scope.*;
import static com.example.tacztactical.runtime.LeaderlessAdvance.scope;
import static com.example.tacztactical.runtime.TeamPhaseDirector.transferPoint;
import static org.junit.jupiter.api.Assertions.*;

class LoneSurvivorTest {
    private static final UUID ID = new UUID(1, 2), TARGET = new UUID(3, 4), OTHER = new UUID(5, 6);
    private final Encounter e = new Encounter(ID, Vec3.ZERO, 7, ID, TacticalDoctrine.defaultDoctrine(), true);
    private final Encounter.Member captain = e.add(ID, Role.CAPTAIN);

    private static TaczGunAdapter.State gun(int rounds, boolean reload, boolean sprintLock) {
        return new TaczGunAdapter.State(ResourceLocation.parse("tacz:m4a1"), rounds, 30, false,
                reload, false, 0, 0, 0, false, false, false, false, false, 3, .2, .2, .2, sprintLock);
    }

    private void observe(double distance) {
        e.target = TARGET;
        e.lastSeen = new Vec3(distance, 0, 0);
        e.seenAt = 96296;
        e.cover.refreshReports(e.target, e.lastSeen, e.seenAt, 96296);
    }

    @Test void r48LastCaptainKeepsCommandAndClosesToHisOwnLimitOnly() {
        var teammate = e.add(OTHER, Role.MACHINE_GUNNER);
        int range = FireControl.range(captain.role, e.environment);
        observe(range + 3);
        var rifle = gun(15, false, false);
        assertEquals(MID, Perception.classify(rifle.gunId().toString()));
        assertNull(transferPoint(e, scope(e, captain, ID), rifle, true, true, false, 96296));
        e.members.remove(teammate.id);
        var solo = scope(e, captain, ID);
        assertEquals(LONE_CAPTAIN, solo);
        assertTrue(solo.independent());
        assertTrue(solo.wave(96296, captain.slot));
        assertFalse(solo.wave(96297, captain.slot));
        var point = transferPoint(e, solo, rifle, true, true, false, 96296);
        assertNotNull(point);
        var eye = new Vec3(0, point.y, 0);
        assertTrue(solo.approach(eye.distanceTo(point), range, () -> true));
        var goal = LeaderlessAdvance.waypoint(Vec3.ZERO, eye, point, range);
        assertTrue(LeaderlessAdvance.validGoal(Vec3.ZERO, goal, point));
        assertEquals(RUN, LeaderlessAdvance.transferMode());
        assertFalse(LeaderlessAdvance.transferMode().canShoot());
        assertFalse(solo.approach(eye.add(goal).distanceTo(point), range, () -> true));
        assertNull(LeaderlessAdvance.waypoint(goal, eye.add(goal), point, range));
        assertEquals(ID, e.captain);
        assertEquals(Role.CAPTAIN, captain.role);
        assertFalse(LeaderlessAdvance.wave(captain.role, 96296, 0));
        assertFalse(LeaderlessAdvance.eligible(captain.role, MID, null, true, true, 15, false, 96296, 96296, 12));
    }

    @Test void unloadedTeammateDoesNotCountAsDeadAndCaptainMustBeTheLiveRosterEntry() {
        var teammate = e.add(OTHER, Role.RIFLEMAN);
        teammate.missingSince = 123;
        assertEquals(NONE, scope(e, captain, ID));
        assertEquals(NO_PLAN, scope(e, teammate, OTHER));
        e.members.remove(OTHER);
        assertEquals(NONE, scope(e, captain, null));
        assertEquals(NONE, scope(e, captain, OTHER));
        assertEquals(NONE, scope(e, new Encounter.Member(ID, Role.CAPTAIN, 0), ID));
        captain.missingSince = 999;
        assertEquals(NONE, scope(e, captain, ID));
        captain.missingSince = -1;
        e.captain = OTHER;
        assertEquals(NONE, scope(e, captain, ID));
        e.captain = null;
        assertEquals(NONE, scope(e, captain, ID));
        var outside = new Encounter(ID, Vec3.ZERO, 1);
        assertEquals(NONE, scope(outside, outside.add(ID, Role.CAPTAIN), ID));
    }

    @Test void lostReportChangedFocusInvalidGunsAndBlockedLanesCannotAuthorizeMovement() {
        var solo = scope(e, captain, ID);
        var rifle = gun(15, false, false);
        assertNull(transferPoint(e, solo, rifle, true, true, false, 96296));
        observe(55);
        assertNull(transferPoint(e, solo, rifle, true, true, false, 96309));
        assertNull(transferPoint(e, solo, rifle, true, true, false, 96295));
        assertNull(transferPoint(e, solo, rifle, false, true, false, 96296));
        assertNull(transferPoint(e, solo, rifle, true, false, false, 96296));
        assertNull(transferPoint(e, solo, rifle, true, true, true, 96296));
        assertNull(transferPoint(e, solo, gun(0, false, false), true, true, false, 96296));
        assertFalse(solo.approach(55, 42, () -> false));
        assertFalse(solo.approach(42, 42, () -> fail("at limit: no run")));
        assertFalse(solo.equipped(CLOSE, true, true, 15, false, 96296, 96296, 12));
        e.target = OTHER;
        assertNull(transferPoint(e, solo, rifle, true, true, false, 96296));
    }

    @Test void dryCaptainCanOnlyRequestServiceWhenAloneAndNoLeaderlessRoleChanges() {
        assertTrue(scope(e, captain, ID).emptyReload(MID, 0));
        assertFalse(scope(e, captain, ID).emptyReload(MID, 1));
        assertFalse(scope(e, captain, ID).emptyReload(CLOSE, 0));
        var gunner = e.add(OTHER, Role.RIFLEMAN);
        assertFalse(scope(e, captain, ID).emptyReload(MID, 0));
        assertFalse(scope(e, gunner, OTHER).emptyReload(MID, 0));
        e.members.remove(ID);
        e.captain = null;
        assertEquals(LEADERLESS, scope(e, gunner, OTHER));
        assertTrue(scope(e, gunner, OTHER).emptyReload(MID, 0));
        assertTrue(scope(e, gunner, OTHER).approach(55, 42, () -> fail("leaderless search is unchanged")));
    }

    @Test void runningCaptainDoesNotBypassReloadDrawOrCooldown() {
        captain.movement = RUN;
        captain.runGaitActive = true;
        captain.needsDraw = false;
        var locked = gun(15, false, true);
        assertTrue(LeaderlessAdvance.sprintLockOnly(captain, locked, 96301));
        assertFalse(locked.canFire());
        assertFalse(new LeaderlessAdvance().continuingRun(captain, TARGET, locked, 96301));
        assertFalse(LeaderlessAdvance.sprintLockOnly(captain, gun(15, true, true), 96301));
        captain.needsDraw = true;
        assertFalse(LeaderlessAdvance.sprintLockOnly(captain, locked, 96301));
        captain.needsDraw = false;
        captain.nextShot = 96302;
        assertFalse(LeaderlessAdvance.sprintLockOnly(captain, locked, 96301));
    }

    @Test void personalOutcomeNeverCreatesATeamReceiptWithoutAnAssignment() throws ReflectiveOperationException {
        var receipts = TeamPhaseDirector.class.getDeclaredField("shots");
        receipts.setAccessible(true);
        e.phase.recordShot(null, e, captain, 96304, FireControl.Outcome.SHOT, "AIMED_FIRE", true);
        assertTrue(((Map<?, ?>) receipts.get(e.phase)).isEmpty());
    }
}
