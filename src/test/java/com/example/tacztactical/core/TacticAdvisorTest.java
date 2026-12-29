package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static com.example.tacztactical.core.WeaponCategory.*;
import static org.junit.jupiter.api.Assertions.*;

class TacticAdvisorTest {
    @Test void oldReportsCannotUndoSwitchAndEachCategoryExpiresSeparately() {
        UUID player = new UUID(1, 1);
        var memory = new WeaponKnowledge(player, 10);
        memory.observe(new WeaponObservation(player, SNIPER, 10, 1));
        memory.observe(new WeaponObservation(player, CLOSE, 12, 0.9));
        memory.observe(new WeaponObservation(player, SNIPER, 9, 1));
        assertEquals(UNKNOWN, memory.primary(8));
        assertEquals(CLOSE, memory.primary(19));
        assertEquals(Set.of(SNIPER, CLOSE), memory.known(19));
        assertEquals(Set.of(CLOSE), memory.known(20));
        assertTrue(memory.known(22).isEmpty());
        assertEquals(UNKNOWN, memory.primary(22));
        memory.observe(new WeaponObservation(player, CLOSE, 25, 0.2));
        assertEquals(UNKNOWN, memory.primary(25));
        assertEquals(Set.of(UNKNOWN), memory.known(25));
        assertThrows(IllegalArgumentException.class, () -> memory.observe(new WeaponObservation(new UUID(1, 2), MID, 25, 1)));
        assertThrows(IllegalArgumentException.class, () -> new WeaponObservation(player, MID, 1, Double.NaN));
    }

    @Test void onlyCloseKeepsRangeWhileSniperForcesRelocation() {
        var close = TacticAdvisor.advise(CLOSE);
        var sniper = TacticAdvisor.advise(Set.of(CLOSE, SNIPER));
        assertTrue(close.keepDistance());
        assertTrue(close.preferredRangeBlocks() > TacticAdvisor.advise(MID).preferredRangeBlocks());
        assertFalse(TacticAdvisor.advise(Set.of(CLOSE, UNKNOWN)).keepDistance());
        assertFalse(TacticAdvisor.advise(Set.of(CLOSE, MID)).keepDistance());
        assertTrue(sniper.denseSuppression() && sniper.cautiousPeek());
        assertTrue(sniper.reposition() && sniper.alternateRifles());
        assertTrue(sniper.suppressionIntensity() > close.suppressionIntensity());
        assertTrue(TacticAdvisor.advise(MACHINE_GUN).reposition());
        assertEquals(TacticAdvisor.CAUTIOUS_MID, TacticAdvisor.advise(Set.of()));
        assertEquals(TacticAdvisor.CAUTIOUS_MID, TacticAdvisor.advise(UNKNOWN));
    }
}
