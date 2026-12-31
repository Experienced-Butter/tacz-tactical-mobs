package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import static com.example.tacztactical.core.team.OpenReloadMode.*;
import static com.example.tacztactical.core.team.OpenReloadMode.Startup.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OpenReloadModeTest {
    @Test void absentAndExplicitBooleansHaveDistinctDiagnosticsAndRequireArena() {
        check(null, null, DEFAULT_OFF, OFF);
        check(null, "false", DEFAULT_OFF, OFF);
        check(null, "TRUE", WALK_WITHOUT_OPT_IN, OFF);
        check("FALSE", null, EXPLICIT_OFF, OFF);
        check("false", "False", EXPLICIT_OFF, OFF);
        check("FaLsE", "true", WALK_WITHOUT_OPT_IN, OFF);
        check("TrUe", null, STATIC_OPT_IN, STATIC_CONTROL);
        check("true", "fAlSe", STATIC_OPT_IN, STATIC_CONTROL);
        check("TRUE", "tRuE", WALK_OPT_IN, WALK_INTENT);
    }

    @Test void unicodeLongSIsNotAnExplicitFalseOrAStaticOptIn() {
        check("true", "fal\u017Fe", INVALID_WALK, OFF);
        check("fal\u017Fe", "true", INVALID_ENABLED, OFF);
    }

    @Test void malformedFlagsNeverFallBackToStaticOrEchoRawInput() {
        for (String invalid : new String[]{"", "0", "1", "sprint", " false", "true\t", "true,false",
                "true\nmode=WALK_INTENT", "\uFF54rue", "true\u200B", "x".repeat(4096)}) {
            for (String other : new String[]{null, "true", "false"}) {
                check(invalid, other, INVALID_ENABLED, OFF);
                check(other, invalid, INVALID_WALK, OFF);
            }
            check(invalid, invalid, INVALID_ENABLED, OFF);
        }
    }

    private static void check(String enabled, String walk, Startup reason, OpenReloadMode arenaMode) {
        var startup = resolve(enabled, walk);
        assertEquals(reason, startup);
        assertEquals(reason.name(), startup.toString());
        assertEquals(OFF, startup.forEncounter(false));
        assertEquals(arenaMode, startup.forEncounter(true));
        var parsed = parse(enabled, walk);
        assertEquals(arenaMode, parsed.forEncounter(true));
        assertEquals(OFF, parsed.forEncounter(false));
    }
}
