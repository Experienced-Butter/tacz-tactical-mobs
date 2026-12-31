package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import static com.example.tacztactical.runtime.CommandGapTrace.Resource.*;
import static com.example.tacztactical.runtime.CommandGapTrace.resource;
import static org.junit.jupiter.api.Assertions.*;

class CommandGapTraceTest {
    @Test void onlyObservedArenaCommanderGateCanSample() {
        var trace = new CommandGapTrace();
        assertFalse(trace.sample(false, true, "NO_COMMANDER", 10));
        assertFalse(trace.sample(true, false, "NO_COMMANDER", 11));
        assertFalse(trace.sample(true, true, "NO_ACTIVE_FIRE", 12));
        assertFalse(trace.sample(true, true, null, 13));
        assertTrue(trace.sample(true, true, "NO_COMMANDER", 14));
    }

    @Test void longGapIsBoundedPerDirectorAndNewGapSamplesImmediately() {
        var trace = new CommandGapTrace();
        assertTrue(trace.sample(true, true, "NO_COMMANDER", 500));
        assertFalse(trace.sample(true, true, "NO_COMMANDER", 500));
        assertFalse(trace.sample(true, true, "NO_COMMANDER", 599));
        assertTrue(trace.sample(true, true, "NO_COMMANDER", 600));
        assertTrue(new CommandGapTrace().sample(true, true, "NO_COMMANDER", 601));
        assertFalse(trace.sample(true, false, "NO_ACTIVE_FIRE", 602));
        assertTrue(trace.sample(true, true, "NO_COMMANDER", 603));
        assertTrue(trace.sample(true, true, "NO_COMMANDER", 1));
    }

    @Test void missingObservationsAndReloadsAreNotEmptyMagazines() {
        assertEquals(UNAVAILABLE, resource(null, null, false));
        assertEquals(GUN_UNKNOWN, resource(true, null, false));
        assertEquals(GUN_UNKNOWN, resource(true, -1, false));
        assertEquals(RELOADING, resource(true, 0, true));
        assertEquals(RELOADING, resource(true, 6, true));
        assertEquals(EMPTY_MAGAZINE, resource(true, 0, false));
    }

    @Test void ammunitionDoesNotOverrideTheHealthGate() {
        assertEquals(UNFIT, resource(false, 45, false));
        assertEquals(UNFIT, resource(false, 0, true));
        assertEquals(LOADED_MAGAZINE, resource(true, 1, false));
    }
}
