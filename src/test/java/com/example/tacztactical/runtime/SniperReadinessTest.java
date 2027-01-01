package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SniperReadinessTest {
    @Test void nonArenaIndependentShooterNeedsRealClearanceAndAnIdleGun() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        var m = e.add(UUID.randomUUID(), Role.SNIPER);
        m.needsDraw = false;
        m.nextShot = 100;
        assertTrue(e.maneuverRoster().isEmpty());
        assertFalse(e.phase.occupied(m.id));
        assertFalse(SniperPositioner.canAim(e, m, true, true, 97));
        assertTrue(SniperPositioner.canAim(e, m, true, true, 98));
        assertFalse(SniperPositioner.canAim(e, m, false, true, 100));
        assertFalse(SniperPositioner.canAim(e, m, true, false, 100));
        m.needsDraw = true;
        assertFalse(SniperPositioner.canAim(e, m, true, true, 100));
        m.needsDraw = false;
        m.reloadStarted = 99;
        assertFalse(SniperPositioner.canAim(e, m, true, true, 100));
        assertEquals(0, m.shots);
    }

    @Test void independentObserversDoNotShareStateOrFollowCaptainOrders() {
        var e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 3);
        var captain = e.add(UUID.randomUUID(), Role.CAPTAIN);
        var left = e.add(UUID.randomUUID(), Role.SNIPER);
        var right = e.add(UUID.randomUUID(), Role.SNIPER);
        assertNotSame(left.sniper, right.sniper);
        assertEquals(java.util.Set.of(captain.id), e.maneuverRoster());
        assertFalse(e.loneCaptain(true));
        e.members.remove(captain.id);
        assertTrue(e.maneuverRoster().isEmpty());
        assertNull(SniperPositioner.report(e, 200));
    }

    @Test void rangeAndLateralAngleBreakEqualSafetyTiesWithoutBecomingHardBands() {
        double ideal = SniperPositioner.score(true, 4, 45, 45, 45, 2, 3, 4, false);
        double closer = SniperPositioner.score(true, 4, 25, 45, 25, 2, 3, 4, false);
        assertTrue(Double.isFinite(closer));
        assertTrue(ideal > closer);
        assertTrue(ideal > SniperPositioner.score(true, 4, 45, 45, 45, 2, 0, 4, false));
    }
}
