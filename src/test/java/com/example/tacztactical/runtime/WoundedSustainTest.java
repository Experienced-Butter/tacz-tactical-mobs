package com.example.tacztactical.runtime;

import com.example.tacztactical.core.MovementState;
import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WoundedPolicy;
import com.example.tacztactical.core.WoundedPolicy.Mode;
import com.example.tacztactical.integration.tacz.TaczGunAdapter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WoundedSustainTest {
    private static final Vec3 REPORT = new Vec3(10, 57, 84);
    private static final Vec3 EYE = new Vec3(9.38, 56.45, 39.25);

    @Test void rearMp5AndShotgunDoNotInheritAdvancingRangeOrGrantItToOrdinaryShooters() {
        double distance = EYE.distanceTo(REPORT);
        for (Role role : Role.values()) {
            assertTrue(FireControl.areaAllowed(role, true, false, distance, true));
            assertFalse(FireControl.areaAllowed(role, true, true, distance, true));
            assertFalse(FireControl.areaAllowed(role, true, false, 96.01, true));
            assertFalse(FireControl.areaAllowed(role, true, false, Double.NaN, true));
            if (role.needsWarningShot()) assertFalse(FireControl.areaAllowed(role, false, false, distance, true));
        }
        assertFalse(FireControl.areaAllowed(Role.ASSAULTER, true, false, distance));
        assertFalse(FireControl.areaAllowed(Role.SHOTGUNNER, true, false, distance));
    }

    @Test void losingCommandRetainsOnlyAnUnexpiredBearingWithoutRestampingOrTracking() {
        var bearing = new WoundedCombat.Bearing();
        UUID target = UUID.randomUUID();
        assertSame(REPORT, bearing.update(target, 101, null, REPORT, 100));
        assertSame(REPORT, bearing.update(target, 118, null, REPORT, 100));
        assertSame(REPORT, bearing.update(target, 120, null, null, -1));
        assertNull(bearing.update(target, 121, null, REPORT, 100));
        assertNull(bearing.update(target, 122, null, REPORT, 123));
        Vec3 body = REPORT.add(0, -.4, 0);
        assertSame(body, bearing.update(target, 124, body, REPORT, 124));
        assertSame(body, bearing.update(target, 125, null, REPORT, 124));
        assertNull(bearing.update(UUID.randomUUID(), 126, null, null, -1));
        assertNull(bearing.update(null, 127, body, REPORT, 127));
    }

    @Test void areaRequiresPhysicalLowStillAndKnownDirectionEvenWithoutCommander() {
        for (var mode : new Mode[]{Mode.LAST_STAND, Mode.REAR_SUPPRESS, Mode.STRANDED}) {
            assertTrue(WoundedPolicy.fire(mode, true, false, true, 45, 21, true, true));
            assertTrue(WoundedPolicy.fire(mode, true, true, false, 45, 21, true, true));
            assertFalse(WoundedPolicy.fire(mode, false, false, true, 45, 21, true, true));
            assertFalse(WoundedPolicy.fire(mode, true, false, false, 45, 21, true, true));
            assertFalse(WoundedPolicy.fire(mode, true, true, true, 45, 21, false, true));
            assertFalse(WoundedPolicy.fire(mode, true, true, true, 45, 21, true, false));
        }
        assertFalse(WoundedPolicy.fire(Mode.RETREAT, true, true, true, 45, 21, true, true));
    }

    private static TaczGunAdapter.State gun(int rounds, boolean reload) {
        return new TaczGunAdapter.State(ResourceLocation.parse("tacz:hk_mp5a5"), rounds, 30, false,
                reload, false, 0, 0, 0, false, false, true, false, rounds > 0, 3, .2, .2, .2, false);
    }

    @Test void successfulBurstPausesAndNeedsObservedAmmoBeforeResuming() {
        var m = new Encounter.Member(UUID.randomUUID(), Role.ASSAULTER, 1);
        m.weapon = "tacz:hk_mp5a5";
        m.movement = MovementState.WALK;
        m.needsDraw = false;
        m.reloadStarted = -1;
        m.aimSince = 90;
        int limit = FireControl.burstLimit(m.role, true, Integer.MAX_VALUE);
        assertEquals(FireControl.Outcome.WAIT, FireControl.accountArea(m, 98, TaczGunAdapter.Shot.COOL_DOWN, limit));
        assertEquals(0, m.shots);
        assertEquals(0, m.burst);
        for (int i = 0; i < limit; i++) {
            long tick = 100 + i * 2;
            assertTrue(FireControl.readyWounded(m, gun(limit - i, false), false, tick));
            var outcome = FireControl.accountArea(m, tick, TaczGunAdapter.Shot.SUCCESS, limit);
            assertEquals(i + 1 == limit ? FireControl.Outcome.LAST_SHOT : FireControl.Outcome.SHOT, outcome);
        }
        assertEquals(limit, m.shots);
        assertEquals(0, m.burst);
        assertEquals(-1, m.aimSince);
        assertEquals(116, m.nextShot);
        m.aimSince = 109;
        assertFalse(FireControl.readyWounded(m, gun(1, false), false, 115));
        assertFalse(FireControl.readyWounded(m, gun(0, false), false, 116));
        m.reloadStarted = 116;
        assertFalse(FireControl.readyWounded(m, gun(30, true), false, 130));
        assertFalse(FireControl.readyWounded(m, gun(30, false), false, 140));
        m.reloadStarted = -1;
        assertTrue(FireControl.readyWounded(m, gun(30, false), false, 141));
        assertEquals(FireControl.Outcome.SHOT, FireControl.accountArea(m, 141, TaczGunAdapter.Shot.SUCCESS, limit));
        assertEquals(limit + 1, m.shots);
    }

    @Test void bothCenterAndDispersedRayMustClear() {
        Vec3 end = REPORT.add(3, 0, 0);
        var ally = new AABB(11.5, 56, 78, 13, 58, 82);
        assertFalse(FireControl.crossesAlly(EYE, REPORT, ally));
        assertFalse(FireControl.clearDirection(REPORT, end, ray -> !FireControl.crossesAlly(EYE, ray, ally)));
        assertFalse(FireControl.clearDirection(REPORT, end, ray -> ray != REPORT));
        assertTrue(FireControl.clearDirection(REPORT, end, ray -> true));
    }
}
