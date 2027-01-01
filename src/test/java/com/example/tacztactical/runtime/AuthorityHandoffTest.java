package com.example.tacztactical.runtime;

import com.example.tacztactical.core.team.EngagementBand;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.Authority.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.Mode.*;
import static com.example.tacztactical.runtime.ShortRangeCombat.reloadStep;
import static org.junit.jupiter.api.Assertions.*;

class AuthorityHandoffTest {
    private final Encounter.Member m = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1).add(UUID.randomUUID(), ASSAULTER);
    private int stops, starts;

    private boolean step(Authority owner, boolean freshEmpty) {
        return reloadStep(m, owner, true, freshEmpty, () -> stops++, () -> {
            assertTrue(stops > starts, "must stop before request");
            starts++;
            m.reloadStarted = 100;
            return true;
        });
    }

    @Test void teamCanBootstrapAnEmptyGunAtFirstLeaderlessWindow() {
        m.shortMode = decide(m.role, false, true, true, true, 10, new EngagementBand(8, 12), true);
        assertEquals(TEAM, m.shortMode);
        assertFalse(step(authority(m.role, true, true, true, true), true));
        assertTrue(step(authority(m.role, true, false, false, true), true));
        assertEquals(1, starts);
        assertEquals(TEAM, m.shortMode, "no fake armed mode to grant the first round");
    }

    @Test void briefContactLossCannotRestartAnAcceptedReload() {
        m.shortMode = ADVANCE;
        var owner = authority(m.role, true, true, false, false);
        assertTrue(step(owner, true));
        assertTrue(step(owner, false));
        assertTrue(step(owner, true));
        assertEquals(3, stops);
        assertEquals(1, starts);
    }

    @Test void contactCanRecoverBeforeTheFirstRequest() {
        assertFalse(step(LOCAL, false));
        assertTrue(step(LOCAL, true));
        assertEquals(1, starts);
    }

    @Test void oldMovementNeverOutranksLivePlanOrSupport() {
        for (var prior : new Mode[]{ADVANCE, ENGAGE}) {
            m.shortMode = prior;
            for (long pending : new long[]{-1, 100}) {
                m.reloadStarted = pending;
                assertFalse(step(authority(m.role, true, true, true, false), true));
                assertFalse(step(authority(m.role, true, true, false, true), true));
            }
        }
        assertEquals(0, stops);
        assertEquals(0, starts);
    }

    @Test void noGrantForUnfitLongGunNonArenaOrRefusedPhysicalRequest() {
        assertFalse(step(authority(SHOTGUNNER, false, false, false, false), true));
        assertFalse(step(authority(RIFLEMAN, true, false, false, false), true));
        assertFalse(reloadStep(m, LOCAL, false, true, () -> fail(), () -> fail()));
        assertFalse(reloadStep(m, LOCAL, true, true, () -> stops++, () -> false));
        assertEquals(-1, m.reloadStarted);
        assertEquals(0, m.reloads);
        assertEquals(1, stops);
    }
}
