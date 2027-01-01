package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.example.tacztactical.core.team.ShortRangePolicy.*;
import static com.example.tacztactical.core.team.ShortRangePolicy.Authority.*;
import static com.example.tacztactical.runtime.ShortRangeCombat.*;
import static org.junit.jupiter.api.Assertions.*;

class AuthorityBoundaryTest {
    private final Encounter e = new Encounter(UUID.randomUUID(), Vec3.ZERO, 1);
    private final Encounter.Member m = e.add(UUID.randomUUID(), Role.ASSAULTER);

    @Test void aLoadedReplacementCannotBorrowCloseGunPrivileges() {
        assertTrue(validCloseGun("tacz:hk_mp5a5", 30, 30));
        assertFalse(validCloseGun("tacz:m4a1", 30, 30));
        assertFalse(validCloseGun("tacz:m4a1", 30, 0));
        assertTrue(validCloseGun("tacz:hk_mp5a5", 30, 0));
    }

    @Test void unknownOrMalformedReplacementMustNotCountAsAValidCloseGun() {
        assertFalse(validCloseGun("other:hk_mp5a5", 30, 1), "matching path, different namespace");
        assertFalse(validCloseGun("tacz:hk_mp5a5", 30, 31), "chamber is not part of magazine");
        assertFalse(validCloseGun("tacz:hk_mp5a5", 30, -1));
        assertFalse(validCloseGun("tacz:hk_mp5a5", 0, 0));
        assertTrue(validCloseGun("tacz:hk_mp5a5", 30, 1));
    }

    @Test void staleOrOrphanedSightCannotBootstrapButFreshSightCan() {
        e.target = UUID.randomUUID();
        e.seenAt = -1;
        m.sight = new Vec3(8, 1, 0);
        m.sightAt = 30;
        assertNull(contact(e, m, 41));
        m.sightAt = 31;
        var owner = authority(m.role, true, false, true, true);
        assertEquals(LOCAL, owner, "stale plan and support do not survive loss of command");
        assertTrue(reloadStep(m, owner, true, contact(e, m, 41) != null, () -> {}, () -> true));
        e.target = null;
        assertNull(contact(e, m, 41));
    }

    @Test void pendingAtTickZeroSurvivesReassignmentWithoutRestartOrLocalStop() {
        m.reloadStarted = 0;
        for (var owner : new Authority[]{SUPPORTED, DEFER}) {
            assertFalse(reloadStep(m, owner, true, false, () -> fail(), () -> fail()));
            assertEquals(0, m.reloadStarted);
        }
        assertTrue(reloadStep(m, LOCAL, true, false, () -> {}, () -> fail()));
        assertEquals(0, m.reloadStarted);
    }

    @Test void rejectionIsNotALeaseAndDoesNotAuthorizeARetryUnderSupport() {
        assertFalse(reloadStep(m, LOCAL, true, true, () -> {}, () -> false));
        assertFalse(reloadStep(m, SUPPORTED, true, true, () -> fail(), () -> fail()));
        assertTrue(reloadStep(m, LOCAL, true, true, () -> {}, () -> true));
        assertEquals(-1, m.reloadStarted, "only the physical request can record START");
    }
}
