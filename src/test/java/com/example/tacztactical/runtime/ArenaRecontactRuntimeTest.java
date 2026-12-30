package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ArenaRecontactRuntimeTest {
    private static Encounter arena() {
        return new Encounter(new UUID(7, 1), new Vec3(0, 64, 0), 7, new UUID(7, 2),
                TacticalDoctrine.ASSAULT, true);
    }

    @Test void staleTeamContactBecomesAnActiveSearchButFreshObservationOrHitDoesNot() {
        var e = arena();
        var m = e.add(new UUID(7, 3), Role.SNIPER);
        e.engage(new UUID(8, 1), 100);
        e.lastSeen = new Vec3(12, 64, 4);
        m.sight = e.lastSeen;
        e.seenAt = m.sightAt = 100;
        e.trackProgress(100);
        assertFalse(GunnerBrain.needsSearch(e, m, false, 180), "80 ticks exactly is still inside the team memory");
        assertTrue(GunnerBrain.needsSearch(e, m, false, 181), "a stale locus must not pin the squad forever");
        assertFalse(GunnerBrain.needsSearch(e, m, true, 181));

        e.confirmedHits++;
        e.trackProgress(170);
        assertFalse(GunnerBrain.needsSearch(e, m, false, 250));
        assertTrue(GunnerBrain.needsSearch(e, m, false, 251));

        e.lastSeen = new Vec3(14, 64, 5);
        e.seenAt = 240;
        e.trackProgress(240);
        assertEquals(240, e.lastVisualAt);
        assertFalse(GunnerBrain.needsSearch(e, m, false, 320));
    }

    @Test void hiddenHitLocusAndMissingTargetNeverMasqueradeAsFreshSight() {
        var e = arena();
        var m = e.add(new UUID(7, 4), Role.RIFLEMAN);
        e.engage(new UUID(8, 2), 100);
        e.seenAt = 100;
        e.lastSeen = null;
        e.clue = new Vec3(20, 64, 0);
        e.trackProgress(100);
        assertEquals(-1, e.lastVisualAt);
        // The legacy strict path still waits for a clue to clear; the runtime gate can launch re-contact.
        assertFalse(GunnerBrain.needsSearch(e, m, false));
        assertTrue(GunnerBrain.needsSearch(e, m, false, 181));

        e.confirmedHits++;
        e.trackProgress(170);
        assertFalse(GunnerBrain.needsSearch(e, m, false, 250));
        assertTrue(GunnerBrain.needsSearch(e, m, false, 251));
    }
}
