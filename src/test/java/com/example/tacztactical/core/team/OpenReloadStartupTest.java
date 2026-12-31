package com.example.tacztactical.core.team;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.team.OpenReloadMode.*;
import static com.example.tacztactical.core.team.OpenReloadMode.Startup.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OpenReloadStartupTest {
    private static final String ENABLED = "tacztactical.openReload";
    private static final String WALK = "tacztactical.openReload.walk";

    @Test void snapshotsOnlyBothIntendedPropertiesAndNeverRereadsDuringAnEncounter() {
        var reads = new ArrayList<String>();
        var startup = readStartup(key -> { reads.add(key); return "true"; });
        assertEquals(WALK_OPT_IN, startup);
        assertEquals(WALK_INTENT, startup.forEncounter(true));
        assertEquals(OFF, startup.forEncounter(false));
        assertEquals(WALK_INTENT, startup.forEncounter(true));
        assertEquals(List.of(ENABLED, WALK), reads);
    }

    @Test void deniedWalkIsNotEquivalentToAbsentWalkEvenWithValidOptIn() {
        var denied = readStartup(key -> {
            if (WALK.equals(key)) throw new SecurityException("denied\nstartup=WALK_OPT_IN");
            return "true";
        });
        assertEquals("INVALID_WALK", denied.name());
        assertEquals(OFF, denied.forEncounter(true));
        assertEquals(OFF, denied.forEncounter(false));
        assertEquals(STATIC_OPT_IN, readStartup(key -> ENABLED.equals(key) ? "true" : null));
    }

    @Test void failedMainOrBothReadsTakePrecedenceOverWalkWithoutLeakingDiagnostics() {
        var failed = readStartup(key -> {
            if (ENABLED.equals(key)) throw new IllegalStateException("unavailable\nmode=WALK_INTENT");
            return "true";
        });
        assertEquals("INVALID_ENABLED", failed.name());
        assertEquals(OFF, failed.forEncounter(true));
        assertEquals(INVALID_ENABLED, readStartup(key -> { throw new SecurityException("denied"); }));
    }

    @Test void safeReaderPreservesDisabledReasonsAndNeverAcceptsInjectedFields() {
        assertEquals(DEFAULT_OFF, readStartup(key -> null));
        assertEquals(EXPLICIT_OFF, readStartup(key -> "false"));
        assertEquals(WALK_WITHOUT_OPT_IN, readStartup(key -> WALK.equals(key) ? "true" : null));
        var invalid = readStartup(key -> ENABLED.equals(key) ? "true" : "false\nstartup=STATIC_OPT_IN");
        assertEquals("INVALID_WALK", invalid.name());
        assertEquals(OFF, invalid.forEncounter(true));
    }
}
