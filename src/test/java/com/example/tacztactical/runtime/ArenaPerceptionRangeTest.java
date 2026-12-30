package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArenaPerceptionRangeTest {
    @Test void arenaSquadsAcquireAtCombatRatherThanPassiveSightDistance() {
        assertEquals(56, Perception.scanRange(true, Role.RIFLEMAN, true));
        assertEquals(56, Perception.scanRange(true, Role.ASSAULTER, true));
        assertEquals(56, Perception.scanRange(true, Role.SHOTGUNNER, true));
        assertEquals(56, Perception.scanRange(true, Role.MACHINE_GUNNER, true));
        assertEquals(80, Perception.scanRange(true, Role.SNIPER, true));
        assertTrue(Perception.scanRange(true, Role.RIFLEMAN, true) > Perception.scanRange(false, Role.RIFLEMAN, true));
    }

    @Test void ordinaryEncountersKeepPassiveAndActiveEnvelopes() {
        assertEquals(16, Perception.scanRange(false, Role.RIFLEMAN, true));
        assertEquals(48, Perception.scanRange(false, Role.SNIPER, true));
        assertEquals(56, Perception.scanRange(false, Role.RIFLEMAN, false));
        assertEquals(80, Perception.scanRange(false, Role.SNIPER, false));
    }
}
