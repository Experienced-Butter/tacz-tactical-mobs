package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.WeaponCategory;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CoveringFireTest {
    private static final UUID FOCUS = new UUID(1, 2), SHOOTER = new UUID(1, 3), MOVER = new UUID(1, 4),
            ADVANCER = new UUID(1, 5);
    private static final Vec3 EYE = new Vec3(8, 57.5, 50), REPORT = new Vec3(12, 57, 100);

    private static CoveringFire.Gun gun(Role role, boolean free, boolean stationary, boolean fit,
                                        boolean ready, boolean reloading, int loaded) {
        return new CoveringFire.Gun(SHOOTER, role, role.defaultWeapon(), loaded, role == Role.MACHINE_GUNNER ? 100 : 30,
                free, stationary, fit, ready, reloading);
    }

    @Test void onlyStationaryReadyHealthySupportGunWithinBoundedEnvelopeCanCover() {
        assertTrue(CoveringFire.envelope(Role.MACHINE_GUNNER, 46, 60));
        assertTrue(CoveringFire.envelope(Role.RIFLEMAN, 42, 55));
        assertFalse(CoveringFire.envelope(Role.MACHINE_GUNNER, 46, 46));
        assertFalse(CoveringFire.envelope(Role.MACHINE_GUNNER, 46, 67));
        assertFalse(CoveringFire.envelope(Role.RIFLEMAN, 42, 61));
        assertFalse(CoveringFire.envelope(Role.ASSAULTER, 27, 30));
        assertTrue(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 75).eligible());
        assertFalse(gun(Role.MACHINE_GUNNER, false, true, true, true, false, 75).eligible());
        assertFalse(gun(Role.MACHINE_GUNNER, true, false, true, true, false, 75).eligible());
        assertFalse(gun(Role.MACHINE_GUNNER, true, true, false, true, false, 75).eligible());
        assertFalse(gun(Role.MACHINE_GUNNER, true, true, true, false, false, 75).eligible());
        assertFalse(gun(Role.MACHINE_GUNNER, true, true, true, true, true, 75).eligible());
        assertFalse(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 0).eligible());
    }

    @Test void demandNeedsRealProgressTowardTheSameFreshReportAndClearLane() {
        Vec3 report = new Vec3(10, 56, 80), from = new Vec3(10, 56, 60);
        assertTrue(CoveringFire.advancing(new Vec3(10, 56, 59.6), from, report));
        assertFalse(CoveringFire.advancing(new Vec3(10, 56, 60), from, report));
        assertFalse(CoveringFire.advancing(new Vec3(10, 56, 59.6), new Vec3(11.5, 56, 59.6), report));
        assertFalse(CoveringFire.advancing(new Vec3(10, 56, 60.1), from, report));
        var policy = new CoveringFire();
        var offer = policy.offer(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 75), EYE, 46, FOCUS,
                new CoveringFire.Report(FOCUS, REPORT, 100), 100, () -> MOVER, p -> true);
        assertNotNull(offer);
        assertEquals(MOVER, offer.mover());
        assertEquals(46, offer.directRange());
        assertEquals("SUPPRESSIVE", offer.intent());
        assertNull(policy.offer(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 75), EYE, 46, FOCUS,
                new CoveringFire.Report(FOCUS, REPORT, 79), 100, () -> MOVER, p -> true));
        assertNull(policy.offer(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 75), EYE, 46, FOCUS,
                new CoveringFire.Report(FOCUS, REPORT, 100), 100, () -> null, p -> true));
        assertNull(policy.offer(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 75), EYE, 46, FOCUS,
                new CoveringFire.Report(FOCUS, REPORT, 100), 100, () -> MOVER, p -> false));
        assertNull(policy.offer(gun(Role.RIFLEMAN, true, true, true, true, false, 24), EYE, 42, FOCUS,
                new CoveringFire.Report(FOCUS, new Vec3(12, 57, 112), 100), 100, () -> MOVER, p -> true));
    }

    @Test void onlyPhysicalShotConsumesBudgetAndRotationDoesNotGrantNamedCredit() {
        var policy = new CoveringFire();
        var offer = policy.offer(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 75), EYE, 46, FOCUS,
                new CoveringFire.Report(FOCUS, REPORT, 100), 100, () -> MOVER, p -> true);
        assertNotNull(offer);
        assertFalse(policy.record(offer, FireControl.Outcome.WAIT));
        assertTrue(policy.record(offer, FireControl.Outcome.SHOT));
        assertFalse(policy.due(SHOOTER, 101));
        assertTrue(policy.due(MOVER, 105));
        assertFalse(policy.due(SHOOTER, 107));
        assertTrue(policy.due(SHOOTER, 108));
        var other = new CoveringFire.Gun(MOVER, Role.MACHINE_GUNNER, Role.MACHINE_GUNNER.defaultWeapon(), 75, 100,
                true, true, true, true, false);
        var next = policy.offer(other, EYE, 46, FOCUS,
                new CoveringFire.Report(FOCUS, REPORT, 105), 105, () -> ADVANCER, p -> true);
        assertNotNull(next);
        assertTrue(policy.record(next, FireControl.Outcome.SHOT));
        var third = policy.offer(gun(Role.MACHINE_GUNNER, true, true, true, true, false, 73), EYE, 46, FOCUS,
                new CoveringFire.Report(FOCUS, REPORT, 110), 110, () -> MOVER, p -> true);
        assertTrue(policy.record(third, FireControl.Outcome.LAST_SHOT));
        assertFalse(policy.due(SHOOTER, 128));
        assertTrue(policy.due(SHOOTER, 129));
        assertTrue(policy.due(ADVANCER, 126));
        assertTrue(policy.record(null, FireControl.Outcome.SHOT) == false);
    }
}
