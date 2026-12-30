package com.example.tacztactical.core.doctrine;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.SquadPlanner.Terrain;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.doctrine.DoctrinePlanner.plan;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static java.util.Collections.frequency;
import static org.junit.jupiter.api.Assertions.*;

class DoctrinePlannerTest {
    @Test void absentPlayersProduceNoRosterAndNonPositiveRequestsUseDefaults() {
        for (var doctrine : TacticalDoctrine.values()) {
            for (int players : new int[]{Integer.MIN_VALUE, -1, 0}) {
                assertTrue(plan(doctrine, players, Integer.MAX_VALUE, null).isEmpty());
            }
            for (int players : new int[]{1, 2, 3, 4, 5, Integer.MAX_VALUE}) {
                int expected = SquadPlanner.plan(players).size();
                assertEquals(expected, plan(doctrine, players, 0, null).size());
                assertEquals(expected, plan(doctrine, players, Integer.MIN_VALUE, null).size());
            }
        }
    }

    @Test void allVariantsRespectTierCapsRifleAnchorAndSingleSpecialistBudget() {
        var rng = new Random(42717);
        for (var doctrine : TacticalDoctrine.values()) {
            for (int players : new int[]{1, 2, 3, 4, Integer.MAX_VALUE}) {
                int tier = Math.min(players, SquadPlanner.MAX_PLAYER_TIER);
                for (int requested : new int[]{1, 2, 3, 4, 5, 6, 7, 8, Integer.MAX_VALUE}) {
                    int expected = Math.clamp(requested, SquadPlanner.MIN_SIZES.get(tier), SquadPlanner.MAX_SIZES.get(tier));
                    for (int i = 0; i < 32; i++) {
                        var roster = plan(doctrine, players, requested, rng);
                        assertEquals(expected, roster.size());
                        assertTrue(roster.size() <= SquadPlanner.MAX_SQUAD_SIZE);
                        assertEquals(RIFLEMAN, roster.getFirst());
                        assertFalse(roster.contains(BOUNTY_HUNTER));
                        var specialists = roster.stream().filter(Role::isSpecial).toList();
                        assertTrue(specialists.size() <= 1);
                        if (players < SquadPlanner.SPECIAL_MIN_PLAYERS || expected < 5) assertTrue(specialists.isEmpty());
                        if (!specialists.isEmpty()) assertEquals(DoctrineCatalog.profile(doctrine).specialPreference(), specialists.getFirst());
                    }
                }
            }
        }
    }

    @Test void nullDoctrineAndRngGiveStableImmutableLineTemplate() {
        var fallback = plan(null, 4, 7, null);
        assertEquals(plan(LINE_INFANTRY, 4, 7, null), fallback);
        assertEquals(plan(null, Integer.MAX_VALUE, Integer.MAX_VALUE, null), fallback);
        assertTrue(frequency(fallback, RIFLEMAN) > frequency(fallback, ASSAULTER));
        assertEquals(CAPTAIN, fallback.get(2));
        assertThrows(UnsupportedOperationException.class, () -> fallback.set(0, SNIPER));
    }

    @Test void sameSeedReplaysVariantsIncludingSquadsWithoutSpecialists() {
        for (var doctrine : TacticalDoctrine.values()) {
            var first = new Random(716);
            var replay = new Random(716);
            var variants = new HashSet<List<Role>>();
            for (int i = 0; i < 128; i++) {
                var roster = plan(doctrine, 3, 5, first);
                assertEquals(roster, plan(doctrine, 3, 5, replay));
                variants.add(roster);
            }
            assertTrue(variants.stream().anyMatch(list -> list.stream().noneMatch(Role::isSpecial)));
            assertTrue(variants.stream().anyMatch(list -> list.contains(DoctrineCatalog.profile(doctrine).specialPreference())));
        }
    }

    @Test void assaultHasMoreCloseFightersThanLineInfantry() {
        var rng = new Random(79);
        int assaultClose = 0, infantryClose = 0;
        for (int i = 0; i < 500; i++) {
            var assault = plan(ASSAULT, 4, 7, rng);
            var line = plan(LINE_INFANTRY, 4, 7, rng);
            assertTrue(assault.contains(SHOTGUNNER));
            assaultClose += frequency(assault, ASSAULTER) + frequency(assault, SHOTGUNNER);
            infantryClose += frequency(line, ASSAULTER) + frequency(line, SHOTGUNNER);
        }
        assertTrue(assaultClose > infantryClose * 1.5);
    }

    @Test void supportProtectsMachineGunWhileOverwatchFieldsAScoutScreen() {
        var support = plan(FIRE_SUPPORT, 4, 7, null);
        assertTrue(support.containsAll(List.of(MACHINE_GUNNER, SHOTGUNNER)));
        assertTrue(frequency(support, RIFLEMAN) >= 3);
        var scouts = plan(OVERWATCH, 4, 7, null);
        assertTrue(scouts.contains(SNIPER));
        assertFalse(scouts.contains(SHOTGUNNER));
        assertTrue(frequency(scouts, ASSAULTER) > frequency(support, ASSAULTER));
    }

    @Test void surveyedSitesEnforceIndependentGatesAndUnknownDoesNotAssumeGoodTerrain() {
        var sight = new Terrain(false, true, false);
        var lane = new Terrain(false, false, true);
        assertTrue(plan(OVERWATCH, 3, 5, sight, null).contains(SNIPER));
        assertFalse(plan(OVERWATCH, 3, 5, lane, null).contains(SNIPER));
        assertTrue(plan(FIRE_SUPPORT, 3, 5, lane, null).contains(MACHINE_GUNNER));
        assertFalse(plan(FIRE_SUPPORT, 3, 5, sight, null).contains(MACHINE_GUNNER));
        for (var doctrine : TacticalDoctrine.values()) {
            var unknown = plan(doctrine, 4, 7, Terrain.UNKNOWN, null);
            assertEquals(unknown, plan(doctrine, 4, 7, null, null));
            assertEquals(7, unknown.size());
            assertFalse(unknown.contains(SNIPER));
            assertFalse(unknown.contains(MACHINE_GUNNER));
            assertFalse(unknown.contains(SHOTGUNNER));
        }
    }
}
