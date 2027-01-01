package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class SniperPositionerTest {
    private static UUID join(Encounter team, Role role) {
        UUID id = UUID.randomUUID();
        team.members.put(id, new Encounter.Member(id, role, team.members.size()));
        return id;
    }

    @Test void sixLinkedTroopsAreCompleteEvenIfTheSeventhIsDetachedAndReloading() {
        var team = new Encounter(UUID.randomUUID(), Vec3.ZERO, 7);
        team.captain = join(team, Role.CAPTAIN);
        for (int i = 0; i < 5; i++) join(team, Role.RIFLEMAN);
        var line = team.maneuverRoster();
        assertEquals(team.members.keySet(), line);
        var sniper = join(team, Role.SNIPER);
        team.members.get(sniper).reloadStarted = 12;
        team.members.get(sniper).missingSince = 10;
        assertEquals(7, team.members.size());
        assertEquals(line, team.maneuverRoster());
        line.remove(team.captain);
        assertNotEquals(line, team.maneuverRoster());
        assertFalse(team.phase.occupied(sniper));
        assertFalse(team.phase.needsFire(sniper));
    }

    @Test void detachedIsNotDeadAndDoesNotTurnCaptainIntoSolo() {
        var team = new Encounter(UUID.randomUUID(), Vec3.ZERO, 2);
        team.captain = join(team, Role.CAPTAIN);
        join(team, Role.SNIPER);
        assertFalse(team.loneCaptain(true));
        team.members.remove(team.captain);
        team.captain = null;
        assertTrue(team.maneuverRoster().isEmpty());
        assertNull(SniperPositioner.report(team, 300));
    }

    @Test void noHiddenOrStalePointEvenWithRetainedId() {
        var team = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
        team.target = UUID.randomUUID();
        team.seenAt = 20;
        assertNull(SniperPositioner.report(team, 20));
        team.lastSeen = new Vec3(25, 8, 4);
        assertEquals(25, SniperPositioner.report(team, 100).x);
        assertNull(SniperPositioner.report(team, 101));
        assertNull(SniperPositioner.report(team, 19));
    }

    @Test void shelterDominatesOpenAndBroaderHigherAnglesWinAtEqualCost() {
        double open = SniperPositioner.score(false, 4, 36, 36, 36, 4, 4, 4, false);
        double shield = SniperPositioner.score(true, 1, 36, 36, 36, 0, 0, 4, false);
        double wide = SniperPositioner.score(true, 4, 36, 36, 36, 0, 0, 4, false);
        double high = SniperPositioner.score(true, 4, 36, 36, 36, 3, 0, 4, false);
        assertTrue(Double.isFinite(open) && open < shield && shield < wide && wide < high);
        assertEquals(103, high);
    }

    @Test void noLaneCloseContactAndSuppressedOpenGroundAreNotPerches() {
        assertEquals(Double.NEGATIVE_INFINITY, SniperPositioner.score(true, 0, 30, 30, 30, 4, 5, 1, false));
        assertEquals(Double.NEGATIVE_INFINITY, SniperPositioner.score(true, 4, 30, 30, 9, 4, 5, 1, false));
        assertEquals(Double.NEGATIVE_INFINITY, SniperPositioner.score(false, 4, 30, 30, 30, 4, 5, 1, true));
        assertEquals(Double.NEGATIVE_INFINITY, SniperPositioner.score(false, 2, 30, 30, 30, 4, 5, 1, false));
    }
}
