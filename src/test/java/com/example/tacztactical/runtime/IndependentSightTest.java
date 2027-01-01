package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static com.example.tacztactical.runtime.P0Diagnostics.Lane.*;
import static org.junit.jupiter.api.Assertions.*;

class IndependentSightTest {
    @Test void reportOnlyPressureIsNotAnAutonomousShot() {
        assertTrue(IndependentSight.canRetarget(true, false, true));
        assertFalse(IndependentSight.canRetarget(false, false, true));
        for (boolean leaderless : new boolean[]{true, false}) {
            assertFalse(IndependentSight.canRetarget(leaderless, true, false));
            assertFalse(IndependentSight.canRetarget(leaderless, true, true));
            assertTrue(IndependentSight.canRetarget(leaderless, false, false));
        }
    }

    @Test void teamReportsCannotStarvePersonalSearchAfterCaptainLoss() {
        var policy = new StalledFocusRecovery();
        UUID focus = new UUID(0, 1), rifle = new UUID(0, 2);
        for (int tick = 465679; tick <= 465759; tick += 5) {
            assertTrue(IndependentSight.mayInspect(false, true, true, false));
            assertEquals(tick == 465759, policy.probe(focus, rifle, 103, true, tick));
        }
        var roster = List.of("reported", "unseen", "friendly", "seen");
        assertEquals(3, StalledFocusRecovery.alternate(roster, 0, roster.getFirst(),
                c -> !c.equals("unseen"), c -> !c.equals("friendly")));
    }

    @Test void stillRespectsImmediateThreatAndCommandBoundary() {
        assertFalse(IndependentSight.mayInspect(false, false, true, false));
        assertFalse(IndependentSight.mayInspect(false, true, false, false));
        assertFalse(IndependentSight.mayInspect(false, true, true, true));
        assertFalse(IndependentSight.mayInspect(true, true, true, true));
        assertTrue(IndependentSight.mayInspect(true, false, false, false));
    }

    @Test void personalAimDoesNotConvertSweepOrWarningOrPeek() {
        for (int mask = 0; mask < 32; mask++) assertEquals(mask == 13,
                IndependentSight.useBodyPoint((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0,
                        (mask & 8) != 0, (mask & 16) != 0, Role.RIFLEMAN, false));
        assertFalse(IndependentSight.useBodyPoint(true, false, true, true, false, Role.MACHINE_GUNNER, true));
        assertFalse(IndependentSight.useBodyPoint(true, false, true, true, false, Role.SNIPER, false));
    }

    @Test void independentPointStillRequiresBlockThenPassNeverAllyOrRange() {
        var body = new AABB(40, 0, 0, 41, 2, 1);
        var eye = new Vec3(0, 1.5, .5);
        boolean personal = IndependentSight.useBodyPoint(true, false, true, true, false, Role.RIFLEMAN, true);
        assertNotNull(FireControl.selectVisiblePoint(eye, body, 42, personal,
                p -> p.y == 1 ? BLOCK : PASS, null));
        assertNull(FireControl.selectVisiblePoint(eye, body, 42, personal,
                p -> p.y == 1 ? ALLY : PASS, null));
        assertNull(FireControl.selectVisiblePoint(eye, body, 40, personal, p -> fail(), null));
    }
}
