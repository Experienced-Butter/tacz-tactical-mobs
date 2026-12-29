package com.example.tacztactical.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.example.tacztactical.core.Role.*;
import static org.junit.jupiter.api.Assertions.*;

class SquadPlannerTest {
    private static final SquadPlanner.Terrain GOOD = new SquadPlanner.Terrain(true, true, true);

    @Test void templatesAndCaps() {
        assertTrue(SquadPlanner.plan(-1).isEmpty());
        assertTrue(SquadPlanner.plan(0).isEmpty());
        assertEquals(List.of(RIFLEMAN, ASSAULTER), SquadPlanner.plan(1));
        assertEquals(List.of(RIFLEMAN), SquadPlanner.plan(1, 1, GOOD, CAPTAIN));
        assertEquals(List.of(RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER), SquadPlanner.plan(2, 4, GOOD, SNIPER));
        assertEquals(4, SquadPlanner.plan(3).size());
        assertEquals(5, SquadPlanner.plan(4).size());
        assertEquals(SquadPlanner.plan(4), SquadPlanner.plan(Integer.MAX_VALUE));
        assertThrows(UnsupportedOperationException.class, () -> SquadPlanner.plan(1).add(CAPTAIN));
        int[] min = {0, 1, 3, 4, 5}, max = {0, 2, 4, 5, 7};
        for (int p = 1; p <= 4; p++) for (int size = 0; size < 10; size++) for (Role role : values()) {
            var roles = SquadPlanner.plan(p, size, GOOD, role);
            assertEquals(Math.clamp(size, min[p], max[p]), roles.size());
            assertTrue(roles.contains(RIFLEMAN));
            assertFalse(roles.contains(BOUNTY_HUNTER));
            assertEquals(role.isSpecial() && roles.size() >= 5 ? 1 : 0, roles.stream().filter(Role::isSpecial).count());
        }
    }

    @Test void terrainGatesAndMovement() {
        assertTrue(SquadPlanner.plan(3, 5, GOOD, SNIPER).contains(SNIPER));
        assertTrue(SquadPlanner.plan(4, 6, GOOD, MACHINE_GUNNER).contains(MACHINE_GUNNER));
        assertFalse(SquadPlanner.plan(4, 6, null, SNIPER).contains(SNIPER));
        assertFalse(SquadPlanner.plan(4, 6, null, MACHINE_GUNNER).contains(MACHINE_GUNNER));
        assertFalse(SquadPlanner.plan(4, 6, null, null).contains(SHOTGUNNER));
        assertTrue(MovementState.WALK.canShoot());
        assertFalse(MovementState.RUN.canShoot());
        assertTrue(MovementState.RUN.speedMultiplier() > MovementState.WALK.speedMultiplier());
    }
}
