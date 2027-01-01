package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class StalledFocusRecoveryTest {
    private static final UUID FOCUS = new UUID(1, 1), MG = new UUID(1, 2), OTHER = new UUID(1, 3);
    private final StalledFocusRecovery policy = new StalledFocusRecovery();

    private void warm() {
        for (long t = 462799; t < 462879; t += 5) assertFalse(policy.probe(FOCUS, MG, 206, true, t));
    }

    @Test void sightReportsDoNotKeepAnUnusableFocusLockedForever() {
        warm();
        assertTrue(policy.probe(FOCUS, MG, 206, true, 462879));
        assertFalse(policy.probe(FOCUS, MG, 206, true, 462879));
        assertTrue(policy.probe(FOCUS, OTHER, 206, true, 462879));
        assertFalse(policy.probe(FOCUS, MG, 206, true, 462898));
        assertTrue(policy.probe(FOCUS, MG, 206, true, 462899));
    }

    @Test void evenAnAutonomousShotResetsTheWholeSquadWindow() {
        warm();
        assertFalse(policy.probe(FOCUS, MG, 207, true, 462879));
        for (long t = 462880; t < 462959; t++) assertFalse(policy.probe(FOCUS, OTHER, 207, true, t));
        assertTrue(policy.probe(FOCUS, OTHER, 207, true, 462959));
    }

    @Test void focusChangeRecoveryExitAndObservationGapsCannotInheritSilence() {
        warm();
        assertFalse(policy.probe(OTHER, MG, 206, true, 462879));
        assertFalse(policy.probe(FOCUS, MG, 206, true, 462880));
        assertFalse(policy.probe(FOCUS, MG, 206, true, 463000));
        assertFalse(policy.probe(FOCUS, MG, 206, true, 10));
        for (int tick = 20; tick < 90; tick += 10) assertFalse(policy.probe(FOCUS, MG, 206, true, tick));
        assertFalse(policy.probe(FOCUS, MG, 206, false, 90));
        assertFalse(policy.probe(FOCUS, MG, 206, true, 91));
    }

    @Test void blockedPrimaryNeedsAFreshVisibleAndFriendlySafeReplacement() {
        var roster = List.of("primary", "outOfRange", "allyBlocked", "open");
        var checked = new ArrayList<String>();
        int chosen = StalledFocusRecovery.alternate(roster, 0, roster.getFirst(),
                id -> !id.equals("outOfRange"), id -> { checked.add(id); return id.equals("open"); });
        assertEquals(3, chosen);
        assertEquals(List.of("allyBlocked", "open"), checked);
        assertEquals(-1, StalledFocusRecovery.alternate(roster, 0, roster.getFirst(), id -> true, id -> false));
        assertEquals(-1, StalledFocusRecovery.alternate(roster, 0, roster.getFirst(), id -> false, id -> fail()));
    }

    @Test void fourEntryBudgetCanRotateToTheTailAndWrap() {
        var roster = List.of(1, 2, 3, 4, 5, 6, 7);
        assertEquals(-1, StalledFocusRecovery.alternate(roster, 0, 1, id -> true, id -> id == 7));
        assertEquals(6, StalledFocusRecovery.alternate(roster, 4, 1, id -> true, id -> id == 7));
        assertEquals(1, StalledFocusRecovery.alternate(roster, 6, 1, id -> true, id -> id == 2));
        assertEquals(-1, StalledFocusRecovery.alternate(List.of(), 6, 1, id -> fail(), id -> fail()));
    }
}
