package com.example.tacztactical.core;

import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import com.example.tacztactical.core.strategy.BattleEnvironment;
import com.example.tacztactical.core.strategy.TacticalRoster;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.OPEN;
import static org.junit.jupiter.api.Assertions.*;

class SquadCapacityPhase1Test {
    private static final SquadPlanner.Terrain GOOD = new SquadPlanner.Terrain(true, true, true);

    @Test
    void largeModeIsExactAndLegacyDefaultStillStopsAtSeven() {
        assertEquals(List.of(RIFLEMAN, ASSAULTER), SquadPlanner.plan(1));
        assertEquals(7, SquadPlanner.plan(4, Integer.MAX_VALUE, GOOD, null).size());
        for (int requested = 1; requested <= SquadCapacity.LARGE_BATTLE.maximum(); requested++) {
            var roster = SquadPlanner.plan(SquadCapacity.LARGE_BATTLE, requested, GOOD, null);
            assertEquals(requested, roster.size());
            assertEquals(1, roster.stream().filter(role -> role == CAPTAIN).count());
            assertTrue(roster.stream().noneMatch(role -> role == BOUNTY_HUNTER));
        }
        assertThrows(IllegalArgumentException.class,
                () -> SquadPlanner.plan(SquadCapacity.LARGE_BATTLE, 13, GOOD, null));
        assertThrows(IllegalArgumentException.class,
                () -> SquadPlanner.plan(SquadCapacity.LARGE_BATTLE, 0, GOOD, null));
    }

    @Test
    void explicitMultisetAllowsRepeatedExpertsButRejectsInvalidCaptainAndSoloRoles() {
        var counts = Map.of(CAPTAIN, 1, RIFLEMAN, 4, ASSAULTER, 2,
                MACHINE_GUNNER, 2, SNIPER, 3);
        var roster = SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, counts);
        assertEquals(12, roster.size());
        assertEquals(CAPTAIN, roster.getFirst());
        assertEquals(2, roster.stream().filter(role -> role == MACHINE_GUNNER).count());
        assertEquals(3, roster.stream().filter(role -> role == SNIPER).count());
        assertFalse(roster.contains(SHOTGUNNER));
        assertThrows(UnsupportedOperationException.class, () -> roster.add(RIFLEMAN));

        assertThrows(IllegalArgumentException.class,
                () -> SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, Map.of(CAPTAIN, 2, RIFLEMAN, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, Map.of(CAPTAIN, 1, RIFLEMAN, -1)));
        assertThrows(IllegalArgumentException.class,
                () -> SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, Map.of(CAPTAIN, 1, BOUNTY_HUNTER, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, Map.of(CAPTAIN, 1, RIFLEMAN, 12)));
    }

    @Test
    void seededCompositionAndDoctrinePlanningReplayExactly() {
        var counts = Map.of(CAPTAIN, 1, RIFLEMAN, 5, MACHINE_GUNNER, 2,
                SNIPER, 2, ASSAULTER, 2);
        assertEquals(SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, counts, 71),
                SquadPlanner.compose(SquadCapacity.LARGE_BATTLE, counts, 71));
        for (var doctrine : TacticalDoctrine.values()) {
            var first = DoctrinePlanner.plan(SquadCapacity.LARGE_BATTLE, doctrine, 12, 12, GOOD, new Random(17));
            var replay = DoctrinePlanner.plan(SquadCapacity.LARGE_BATTLE, doctrine, 12, 12, GOOD, new Random(17));
            assertEquals(first, replay);
            assertEquals(12, first.size());
            assertEquals(1, first.stream().filter(role -> role == CAPTAIN).count());
        }
    }

    @Test
    void largeTacticalEntryPreservesExplicitExpertsWithoutLegacySevenSlotRewrite() {
        var explicit = List.of(CAPTAIN, RIFLEMAN, MACHINE_GUNNER, MACHINE_GUNNER,
                SNIPER, SNIPER, ASSAULTER, ASSAULTER, RIFLEMAN, RIFLEMAN, RIFLEMAN, RIFLEMAN);
        var env = BattleEnvironment.of(OPEN);
        assertEquals(explicit, TacticalRoster.adaptForLargeBattle(SquadCapacity.LARGE_BATTLE, explicit, env));
        assertEquals(2, explicit.stream().filter(role -> role == MACHINE_GUNNER).count());
        assertThrows(IllegalArgumentException.class,
                () -> TacticalRoster.adaptForLargeBattle(SquadCapacity.LARGE_BATTLE,
                        List.of(CAPTAIN, CAPTAIN, RIFLEMAN), env));
        assertThrows(IllegalArgumentException.class,
                () -> TacticalRoster.adaptForLargeBattle(SquadCapacity.LARGE_BATTLE,
                        List.of(CAPTAIN, BOUNTY_HUNTER), env));
    }
}
