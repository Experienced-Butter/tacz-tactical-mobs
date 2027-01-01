package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.WoundedPolicy;
import com.example.tacztactical.core.WoundedPolicy.Mode;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WoundedPolicyTest {
    private static TaczGunAdapter.State gun(boolean aiming, boolean canFire, int rounds, boolean reloading) {
        return new TaczGunAdapter.State(ResourceLocation.parse("tacz:m4a1"), rounds, 30, false,
                reloading, false, 0, 0, 0, false, false, aiming, false, canFire,
                3, .2, .2, .2, false);
    }

    @Test void criticalBoundaryMatchesExistingThirtyPercentUnfitThreshold() {
        assertTrue(WoundedPolicy.critical(true, .30));
        assertTrue(WoundedPolicy.critical(true, .01));
        assertFalse(WoundedPolicy.critical(true, .300001));
        assertFalse(WoundedPolicy.critical(true, 0));
        assertFalse(WoundedPolicy.critical(false, .10));
        assertFalse(WoundedPolicy.critical(true, Double.NaN));
    }

    @Test void validCommandDrivesRetreatAndRearSuppressionWhileLossOfCommandIsLastStand() {
        assertEquals(Mode.NORMAL, WoundedPolicy.decide(true, .31, true, false, true));
        assertEquals(Mode.RETREAT, WoundedPolicy.decide(true, .30, true, false, true));
        assertEquals(Mode.STRANDED, WoundedPolicy.decide(true, .30, true, false, false));
        assertEquals(Mode.REAR_SUPPRESS, WoundedPolicy.decide(true, .30, true, true, false));
        assertEquals(Mode.LAST_STAND, WoundedPolicy.decide(true, .30, false, false, true));
        assertEquals(Mode.LAST_STAND, WoundedPolicy.decide(true, .30, false, true, true));
        assertEquals(Mode.NORMAL, WoundedPolicy.decide(false, .30, true, true, true));
    }

    @Test void reportFreshnessAndCloseWeaponEnvelopeKeepExistingBounds() {
        assertTrue(WoundedPolicy.report(100, 100));
        assertTrue(WoundedPolicy.report(100, 80));
        assertFalse(WoundedPolicy.report(100, 79));
        assertFalse(WoundedPolicy.report(100, 101));
        assertFalse(WoundedPolicy.report(-1, 0));
        assertEquals(21, WoundedPolicy.envelope(WeaponCategory.CLOSE, 42));
        assertEquals(15, WoundedPolicy.envelope(WeaponCategory.CLOSE, 15));
        assertEquals(46, WoundedPolicy.envelope(WeaponCategory.MACHINE_GUN, 46));
    }

    @Test void woundedSuppressionNeedsPostureReadyAndRealKnownDirectionButLastStandUsesVisibleRoleFire() {
        assertTrue(WoundedPolicy.fire(Mode.REAR_SUPPRESS, true, false, true, 30, 42, true, true));
        assertTrue(WoundedPolicy.fire(Mode.STRANDED, true, true, false, 12, 21, true, true));
        assertFalse(WoundedPolicy.fire(Mode.REAR_SUPPRESS, false, true, true, 12, 42, true, true));
        assertFalse(WoundedPolicy.fire(Mode.REAR_SUPPRESS, true, false, false, 12, 42, true, true));
        assertFalse(WoundedPolicy.fire(Mode.REAR_SUPPRESS, true, true, true, 12, 42, false, true));
        assertTrue(WoundedPolicy.fire(Mode.LAST_STAND, false, true, false, 20, 42, true, true));
        assertFalse(WoundedPolicy.fire(Mode.LAST_STAND, false, false, true, 20, 42, true, true));
        assertFalse(WoundedPolicy.fire(Mode.LAST_STAND, false, true, false, 43, 42, true, true));
        assertFalse(WoundedPolicy.fire(Mode.RETREAT, true, true, true, 12, 42, true, true));
        assertFalse(WoundedPolicy.fire(Mode.NORMAL, true, true, true, 12, 42, true, true));
        assertFalse(WoundedPolicy.fire(Mode.LAST_STAND, true, true, true, 0, 42, true, true));
    }

    @Test void woundedTriggerStillRequiresRealGunReadinessAndLoadedRounds() {
        var m = new Encounter.Member(UUID.randomUUID(), Role.RIFLEMAN, 0);
        m.weapon = "tacz:m4a1";
        m.movement = MovementState.WALK;
        m.needsDraw = false;
        m.reloadStarted = -1;
        m.aimSince = 90;
        m.nextShot = 0;
        var ready = gun(true, true, 30, false);
        assertTrue(FireControl.readyWounded(m, ready, false, 100));
        assertFalse(FireControl.readyWounded(m, ready, true, 100));
        assertFalse(FireControl.readyWounded(m, gun(true, true, 30, true), false, 100));
        assertFalse(FireControl.readyWounded(m, gun(true, true, 0, false), false, 100));
        assertFalse(FireControl.readyWounded(m, gun(false, true, 30, false), false, 100));
        assertFalse(FireControl.readyWounded(m, gun(true, false, 30, false), false, 100));
        m.nextShot = 101;
        assertFalse(FireControl.readyWounded(m, ready, false, 100));
        m.nextShot = 0;
        m.reloadStarted = 90;
        assertFalse(FireControl.readyWounded(m, ready, false, 100));
        m.reloadStarted = -1;
        m.movement = MovementState.RUN;
        assertFalse(FireControl.readyWounded(m, ready, false, 100));
        m.movement = MovementState.WALK;
        m.weapon = "tacz:glock_17";
        assertFalse(FireControl.readyWounded(m, ready, false, 100));
    }
}
