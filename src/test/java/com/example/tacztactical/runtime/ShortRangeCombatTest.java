package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.team.EngagementBand;
import com.example.tacztactical.core.team.ShortRangePolicy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

class ShortRangeCombatTest {
    private static final EngagementBand BAND = new EngagementBand(8, 12);

    @Test void onlyShortRolesParticipate() {
        for (var role : Role.values()) assertEquals(role == ASSAULTER || role == SHOTGUNNER, shortGun(role));
        assertFalse(shortGun(null));
        assertEquals(TEAM, decide(RIFLEMAN, true, false, true, true, 24, BAND, true));
        assertEquals(21, FireControl.range(ASSAULTER));
        assertEquals(12, FireControl.range(SHOTGUNNER));
    }

    @Test void oneLoadedSurvivorStillCountsThroughoutAimOrCooldown() {
        for (var role : new Role[]{CAPTAIN, RIFLEMAN, MACHINE_GUNNER, SNIPER}) {
            // Neither a ready snapshot nor a last shot time is an input to support availability.
            assertTrue(supports(role, role.defaultWeapon(), true, 30, 1));
            assertFalse(supports(role, role.defaultWeapon(), true, 30, 0));
            assertFalse(supports(role, role.defaultWeapon(), false, 30, 15));
        }
        assertFalse(supports(RIFLEMAN, WeaponCategory.CLOSE, true, 17, 17));
        assertFalse(supports(CAPTAIN, WeaponCategory.MID, true, 30, 32));
        assertFalse(supports(ASSAULTER, WeaponCategory.CLOSE, true, 17, 17));
        assertEquals(TEAM, decide(SHOTGUNNER, false, true, true, true, 45, BAND, true));
    }

    @Test void lossOfEitherCommandOrLastLongGunIsSufficient() {
        assertEquals(ADVANCE, decide(ASSAULTER, true, true, true, true, 42, BAND, true));
        assertEquals(ADVANCE, decide(SHOTGUNNER, false, false, true, true, 42, BAND, true));
        assertEquals(TEAM, decide(SHOTGUNNER, true, false, false, true, 42, BAND, true));
        assertEquals(TEAM, decide(SHOTGUNNER, true, false, true, false, 42, BAND, true));
        assertEquals(TEAM, decide(SHOTGUNNER, true, false, true, true, Double.NaN, BAND, true));
    }

    @Test void approachUntilClearInsideTheBand() {
        assertEquals(ADVANCE, decide(ASSAULTER, true, false, true, true, 12.01, BAND, true));
        assertEquals(ENGAGE, decide(ASSAULTER, true, false, true, true, 12, BAND, true));
        assertEquals(ADVANCE, decide(ASSAULTER, true, false, true, true, 9, BAND, false));
        assertEquals(ENGAGE, decide(SHOTGUNNER, false, false, true, true, 4, BAND, true));
    }

    @Test void directionOnlyWithConfirmedVisualAndSpareRounds() {
        assertTrue(directional(true, true, 17, 17, 50, 56, false));
        assertFalse(directional(true, true, 6, 17, 50, 56, false));
        assertTrue(directional(true, true, 1, 17, 8, 56, true));
        assertFalse(directional(true, true, 0, 17, 8, 56, true));
        assertFalse(directional(true, false, 17, 17, 8, 56, true));
        assertFalse(directional(false, true, 17, 17, 8, 56, true));
        assertFalse(directional(true, true, 17, 17, 57, 56, false));
    }

    @Test void hitSectorOnlyGuidesMovementAndReportsExpireOrReset() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        var m = e.add(UUID.randomUUID(), ASSAULTER);
        e.engage(UUID.randomUUID(), 0);
        e.clue = new Vec3(20, 0, 1);
        e.seenAt = 30;
        assertNull(ShortRangeCombat.contact(e, m, 29));
        assertFalse(ShortRangeCombat.contact(e, m, 30).visual());
        e.lastSeen = new Vec3(19, 0, 0);
        assertTrue(ShortRangeCombat.contact(e, m, 50).visual());
        assertFalse(ShortRangeCombat.contact(e, m, 51).visual());
        assertNull(ShortRangeCombat.contact(e, m, 111));
        m.sightAt = 112;
        m.sight = new Vec3(4, 1, 1);
        assertEquals(m.sight, ShortRangeCombat.contact(e, m, 122).point());
        e.engage(UUID.randomUUID(), 122);
        assertNull(ShortRangeCombat.contact(e, m, 122));
    }

    @Test void waypointClosesRangeAndDoesNotCopyEnemyHeight() {
        var feet = new Vec3(0, 65, 0);
        var point = new Vec3(40, 80, 0);
        var goal = ShortRangeCombat.waypoint(feet, point, 10, 1);
        assertEquals(12, goal.x, .01);
        assertEquals(feet.y, goal.y);
        assertTrue(goal.distanceTo(point) < feet.distanceTo(point));
        assertEquals(-goal.z, ShortRangeCombat.waypoint(feet, point, 10, 2).z);
    }

    @Test void bothOriginalAndSampledLanesMustPass() {
        var report = new Vec3(20, 0, 0);
        var spread = new Vec3(20, 0, 2);
        var ally = new AABB(9, -1, .8, 11, 1, 1.2);
        assertTrue(FireControl.clearDirection(report, spread, end -> true));
        assertFalse(FireControl.clearDirection(report, spread, end -> end != report));
        assertFalse(FireControl.clearDirection(report, spread, end -> end != spread));
        assertFalse(FireControl.clearDirection(report, spread, end -> !FireControl.crossesAlly(Vec3.ZERO, end, ally)));
    }

    @Test void longGunOnlySupportsWhileCurrentContactIsInsideItsRealRange() {
        assertTrue(effectiveSupport(RIFLEMAN, RIFLEMAN.defaultWeapon(), true, 30, 19, 41.9, 42));
        assertTrue(effectiveSupport(RIFLEMAN, RIFLEMAN.defaultWeapon(), true, 30, 1, 42, 42));
        assertFalse(effectiveSupport(RIFLEMAN, RIFLEMAN.defaultWeapon(), true, 30, 19, 42.01, 42),
                "loaded rifle beyond its effective range cannot suppress short-gun independence");
        assertFalse(effectiveSupport(RIFLEMAN, RIFLEMAN.defaultWeapon(), true, 30, 0, 20, 42));
        assertFalse(effectiveSupport(RIFLEMAN, RIFLEMAN.defaultWeapon(), false, 30, 19, 20, 42));
        assertFalse(effectiveSupport(ASSAULTER, WeaponCategory.CLOSE, true, 17, 17, 5, 21));
        assertFalse(effectiveSupport(RIFLEMAN, RIFLEMAN.defaultWeapon(), true, 30, 19, Double.NaN, 42));
        assertFalse(effectiveSupport(RIFLEMAN, RIFLEMAN.defaultWeapon(), true, 30, 19, 20, 0));
    }

    @Test void independentEmptyGunnerMayReloadInPlaceButCommandedGunnerDoesNotBypassCover() {
        assertFalse(independentFieldReload(TEAM, true, true));
        assertFalse(independentFieldReload(ADVANCE, false, true));
        assertFalse(independentFieldReload(ENGAGE, true, false));
        assertTrue(independentFieldReload(ADVANCE, true, true));
        assertTrue(independentFieldReload(ENGAGE, true, true));
    }

    @Test void independentAdvanceUsesRunForTransitAndWalkOnlyForARealFireWindow() {
        assertEquals(com.example.tacztactical.core.MovementState.WALK, independentAdvanceGait(true));
        assertEquals(com.example.tacztactical.core.MovementState.RUN, independentAdvanceGait(false));
        assertTrue(independentAdvanceGait(false).speedMultiplier() > independentAdvanceGait(true).speedMultiplier());
        assertFalse(independentAdvanceGait(false).canShoot());
        assertTrue(independentAdvanceGait(true).canShoot());
    }
}
