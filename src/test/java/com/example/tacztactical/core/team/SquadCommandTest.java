package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SquadCommandTest {
    private static final UUID COMMAND = new UUID(0, 1), SQUAD_A = new UUID(0, 2), SQUAD_B = new UUID(0, 3);
    private static final UUID CAPTAIN = new UUID(0, 4), OTHER = new UUID(0, 5);

    @Test void authorityExistsOnlyForTheLivingNamedCaptain() {
        var command = SquadCommand.open(COMMAND, SQUAD_A, CAPTAIN, 100);
        assertTrue(command.active());
        assertTrue(command.activeFor(CAPTAIN, 100));
        assertFalse(command.activeFor(CAPTAIN, 99), "not before opening");
        assertFalse(command.activeFor(OTHER, 101), "another member cannot inherit command");
        assertFalse(command.activeFor(null, 101));
        assertEquals(COMMAND, command.id());
        assertEquals(SQUAD_A, command.squadId());
        assertEquals(CAPTAIN, command.captainId());
        assertEquals(100, command.openedAt());
        assertEquals(-1, command.disbandedAt());
        assertNull(command.disbandReason());
    }

    @Test void captainDeathDisbandsImmediatelyAndCannotBeReactivated() {
        var command = SquadCommand.open(COMMAND, SQUAD_A, CAPTAIN, 100);
        assertTrue(command.disband(142, "captain_down"));
        assertFalse(command.active());
        assertEquals(142, command.disbandedAt());
        assertEquals("captain_down", command.disbandReason());
        assertFalse(command.activeFor(CAPTAIN, 142));
        assertFalse(command.activeFor(CAPTAIN, 143));
    }

    @Test void disbandIsIdempotentAndKeepsFirstCauseAndTick() {
        var command = SquadCommand.open(COMMAND, SQUAD_A, CAPTAIN, 100);
        assertTrue(command.disband(142, "captain_down"));
        assertFalse(command.disband(150, "encounter_ended"));
        assertFalse(command.disband(150, null));
        assertEquals(142, command.disbandedAt());
        assertEquals("captain_down", command.disbandReason());
    }

    @Test void blankOrNullReasonIsNormalizedWithoutAllowingNullState() {
        var nullReason = SquadCommand.open(COMMAND, SQUAD_A, CAPTAIN, 0);
        assertTrue(nullReason.disband(0, null));
        assertEquals("unspecified", nullReason.disbandReason());
        var blankReason = SquadCommand.open(new UUID(0, 6), SQUAD_A, CAPTAIN, 0);
        assertTrue(blankReason.disband(1, "   "));
        assertEquals("unspecified", blankReason.disbandReason());
        var trimmed = SquadCommand.open(new UUID(0, 7), SQUAD_A, CAPTAIN, 0);
        assertTrue(trimmed.disband(1, " captain_missing "));
        assertEquals("captain_missing", trimmed.disbandReason());
    }

    @Test void twoSquadsHaveIndependentAuthorityAndDissolution() {
        var a = SquadCommand.open(new UUID(1, 1), SQUAD_A, CAPTAIN, 10);
        var b = SquadCommand.open(new UUID(1, 2), SQUAD_B, OTHER, 10);
        assertTrue(a.disband(20, "captain_down"));
        assertFalse(a.active());
        assertTrue(b.activeFor(OTHER, 20));
        assertNotEquals(a.id(), b.id());
        assertNotEquals(a.squadId(), b.squadId());
    }

    @Test void invalidClockAndIdentityFailFast() {
        assertThrows(IllegalArgumentException.class, () -> SquadCommand.open(SQUAD_A, CAPTAIN, -1));
        assertThrows(NullPointerException.class, () -> SquadCommand.open(null, CAPTAIN, 0));
        assertThrows(NullPointerException.class, () -> SquadCommand.open(SQUAD_A, null, 0));
        var command = SquadCommand.open(COMMAND, SQUAD_A, CAPTAIN, 100);
        assertThrows(IllegalArgumentException.class, () -> command.disband(99, "captain_down"));
        assertTrue(command.active(), "failed early disband attempt must not alter lifecycle");
    }

    @Test void disbandAtOpeningTickIsValidForPreDeployFailure() {
        var command = SquadCommand.open(COMMAND, SQUAD_A, CAPTAIN, 7);
        assertTrue(command.disband(7, "encounter_ended"));
        assertFalse(command.active());
        assertEquals(7, command.disbandedAt());
        assertFalse(command.disband(8, "late"));
    }
}
