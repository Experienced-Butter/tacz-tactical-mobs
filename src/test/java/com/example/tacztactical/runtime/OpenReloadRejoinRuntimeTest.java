package com.example.tacztactical.runtime;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.runtime.TeamPhaseDirector.mayStartRejoin;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises the runtime start gate without constructing a server or entities. */
class OpenReloadRejoinRuntimeTest {
    private static final UUID OWN = new UUID(0, 1), OTHER = new UUID(0, 2);

    @Test void onlyArenaWalkWithRealSameGunGainStartsReturn() {
        assertTrue(mayStartRejoin(true, true, true, true, true, OWN, OWN, false));
        assertFalse(mayStartRejoin(false, true, true, true, true, OWN, OWN, false));
        assertFalse(mayStartRejoin(true, false, true, true, true, OWN, OWN, false));
    }

    @Test void disabledCommandOrWrongLeaseCannotCreateReturn() {
        assertFalse(mayStartRejoin(true, true, false, true, true, OWN, OWN, false));
        assertFalse(mayStartRejoin(true, true, true, true, true, OTHER, OWN, false));
        assertFalse(mayStartRejoin(true, true, true, true, true, null, OWN, false));
        assertFalse(mayStartRejoin(true, true, true, true, true, OWN, null, false));
    }

    @Test void observationMustBeSameStackAndActuallyGained() {
        assertFalse(mayStartRejoin(true, true, true, false, true, OWN, OWN, false));
        assertFalse(mayStartRejoin(true, true, true, true, false, OWN, OWN, false));
        assertFalse(mayStartRejoin(true, true, true, false, false, OWN, OWN, false));
    }

    @Test void onlyOneReturnMayBeOpen() {
        assertFalse(mayStartRejoin(true, true, true, true, true, OWN, OWN, true));
        assertTrue(mayStartRejoin(true, true, true, true, true, OWN, OWN, false));
    }
}
