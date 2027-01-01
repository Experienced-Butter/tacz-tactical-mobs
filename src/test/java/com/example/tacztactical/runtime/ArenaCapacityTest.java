package com.example.tacztactical.runtime;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static com.example.tacztactical.core.Role.*;
import static org.junit.jupiter.api.Assertions.*;

class ArenaCapacityTest {
    private static final List<Role> ROLES = List.of(CAPTAIN, SNIPER, MACHINE_GUNNER, SNIPER,
            MACHINE_GUNNER, ASSAULTER, ASSAULTER, RIFLEMAN, RIFLEMAN, RIFLEMAN, SHOTGUNNER, SHOTGUNNER);

    private static Encounter assemble(boolean arena, List<Role> roles) {
        var ids = IntStream.range(0, roles.size()).mapToObj(i -> new UUID(1, i)).toList();
        Encounter squad = SquadDeployment.assemble(new UUID(2, 3), Vec3.ZERO,
                TacticalDoctrine.defaultDoctrine(), arena, roles, ids);
        if (arena) squad.rival = new UUID(4, 5);
        return squad;
    }

    @Test void matchesSlotsAndPreservesEveryPreparedMember() {
        for (int n = 1; n <= 12; n++) {
            assertTrue(SquadDeployment.fits(true, n, n));
            assertFalse(SquadDeployment.fits(true, n, n - 1));
            assertFalse(SquadDeployment.fits(true, n, n + 1));
            assertEquals(n <= 7, SquadDeployment.fits(false, n, n));
            Encounter squad = assemble(true, ROLES.subList(0, n));
            assertEquals(n, squad.initialSize);
            assertEquals(n, squad.members.size());
            for (int i = 0; i < n; i++) assertEquals(ROLES.get(i), squad.members.get(new UUID(1, i)).role);
        }
        assertFalse(SquadDeployment.fits(true, 0, 0));
        assertFalse(SquadDeployment.fits(true, 13, 13));
        assertThrows(IllegalArgumentException.class, () -> assemble(false, ROLES));
    }

    @Test void restoresTwelveDistinctIdsWithRepeatedExpertsAndOriginalStrengthAfterLosses() {
        Encounter squad = assemble(true, ROLES);
        Encounter copy = EncounterCodec.read(EncounterCodec.write(squad));
        assertNotNull(copy);
        assertTrue(copy.arena);
        assertEquals(squad.id, copy.id);
        assertEquals(squad.rival, copy.rival);
        assertEquals(12, copy.initialSize);
        assertEquals(squad.members.keySet(), copy.members.keySet());
        squad.members.forEach((id, m) -> assertEquals(m.role, copy.members.get(id).role));
        copy.members.remove(new UUID(1, 0));
        Encounter survivors = EncounterCodec.read(EncounterCodec.write(copy));
        assertEquals(12, survivors.initialSize);
        assertEquals(11, survivors.members.size());
    }

    @Test void absentArenaFlagIsLegacyAndOverflowIsNotSilentlyTruncated() {
        var old = EncounterCodec.write(assemble(false, List.of(RIFLEMAN, ASSAULTER, CAPTAIN,
                RIFLEMAN, ASSAULTER, SHOTGUNNER, RIFLEMAN)));
        old.remove("arena");
        old.putInt("size", 12);
        var legacy = EncounterCodec.read(old);
        assertFalse(legacy.arena);
        assertEquals(7, legacy.initialSize);
        assertEquals(7, legacy.members.size());
        var squad = assemble(true, ROLES);
        var oversized = EncounterCodec.write(squad);
        oversized.remove("arena");
        assertNull(EncounterCodec.read(oversized));
        squad.add(new UUID(1, 12), RIFLEMAN);
        assertNull(EncounterCodec.read(EncounterCodec.write(squad)));
    }
}
