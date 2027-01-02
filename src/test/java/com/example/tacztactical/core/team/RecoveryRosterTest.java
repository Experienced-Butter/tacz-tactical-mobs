package com.example.tacztactical.core.team;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RecoveryRosterTest {
    private final UUID captain = UUID.randomUUID(), focus = UUID.randomUUID();
    private final UUID rifle = UUID.randomUUID(), second = UUID.randomUUID();
    private final UUID rear = UUID.randomUUID(), stranded = UUID.randomUUID();
    private final Set<UUID> line = Set.of(captain, rifle, second, rear, stranded);
    private final Set<UUID> team = Set.of(captain, rifle, second);

    private RecoveryManeuverPolicy.Gate gate(Set<UUID> linked, boolean danger) {
        return new RecoveryManeuverPolicy.Gate(TeamPhasePlanner.Status.NO_ACTIVE_FIRE,
                captain, focus, linked, false, false, false, false, danger, false);
    }

    @Test void settledRearAndStrandedDoNotCountAsShootersOrBlockAFreshBound() {
        var roster = new RecoveryManeuverPolicy.Roster(line, team);
        assertFalse(roster.complete(line, id -> false)); // both still retreating
        assertFalse(roster.complete(line, rear::equals)); // one still unaccounted for
        var gate = gate(roster.linked(), !roster.complete(line, Set.of(rear, stranded)::contains));
        assertTrue(gate.open());
        assertEquals(team, gate.linked());
        assertFalse(gate(Set.of(captain), false).open());
        assertFalse(gate(Set.of(rifle, second, rear), false).open());
    }

    @Test void casualtyCannotMaskDisconnectedHealthyAllyOrAnExtraId() {
        var lost = new RecoveryManeuverPolicy.Roster(line, Set.of(captain, rifle));
        assertFalse(lost.complete(line, Set.of(rear, stranded)::contains));
        var extra = new RecoveryManeuverPolicy.Roster(line, Set.of(captain, rifle, second, focus));
        assertFalse(extra.complete(line, id -> true));
    }

    @Test void recheckRejectsLostProofAndAnyChangeEvenOutsideTheLinkedSet() {
        var mutable = new HashSet<>(line);
        var roster = new RecoveryManeuverPolicy.Roster(mutable, team);
        var stable = new HashSet<>(Set.of(rear, stranded));
        assertTrue(roster.complete(mutable, stable::contains));
        stable.remove(rear);
        assertFalse(roster.complete(mutable, stable::contains));
        mutable.remove(rear);
        assertFalse(roster.complete(mutable, stable::contains));
        mutable.add(focus);
        assertFalse(roster.complete(mutable, id -> true));
    }

    @Test void leaseStillRequiresExactlyTheOriginalHealthyTeamAndLifetime() {
        var roster = new RecoveryManeuverPolicy.Roster(line, team);
        var lease = new RecoveryManeuverPolicy.Lease(captain, focus, team, rifle, null,
                RecoveryManeuverPolicy.Origin.SAFE, 20, 40);
        assertTrue(lease.current(captain, focus, roster.linked(), 39));
        assertFalse(lease.current(captain, focus, line, 39));
        assertFalse(lease.current(captain, focus, Set.of(captain, rifle, rear), 39));
        assertFalse(lease.current(captain, focus, team, 40));
        assertFalse(lease.current(captain, second, team, 21));
    }

    @Test void completeHealthyLineNeedsNoExceptionAndCannotOverrideDanger() {
        var roster = new RecoveryManeuverPolicy.Roster(line, line);
        assertTrue(roster.complete(line, id -> fail("healthy member checked as a casualty")));
        assertFalse(gate(roster.linked(), true).open());
    }
}
