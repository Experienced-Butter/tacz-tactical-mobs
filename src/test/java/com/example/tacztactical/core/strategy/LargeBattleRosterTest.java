package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static com.example.tacztactical.core.strategy.TacticalRoster.*;
import static java.util.Collections.frequency;
import static org.junit.jupiter.api.Assertions.*;

class LargeBattleRosterTest {
    private static final BattleEnvironment FOREST = BattleEnvironment.of(CLOSE);
    private static final BattleEnvironment FIELD = BattleEnvironment.of(OPEN);
    private static final BattleEnvironment RIDGE = BattleEnvironment.of(BROKEN);

    @ParameterizedTest
    @EnumSource(TacticalDoctrine.class)
    void actualLargeRostersKeepOneGunnerRegardlessOfLane(TacticalDoctrine doctrine) {
        for (var kind : EnvironmentKind.values()) for (boolean lane : List.of(false, true)) {
            var env = new BattleEnvironment(kind, BattleEnvironment.of(kind).metrics(), lane);
            for (int size : List.of(6, 7)) for (int seed = 0; seed < 24; seed++) {
                var control = new Random(seed * 12347L);
                var rng = new Random(seed * 12347L);
                var template = DoctrinePlanner.plan(doctrine, 4, size, control);
                var roles = adaptForLargeBattle(doctrine, 4, size, env, rng);
                String caseId = kind + " lane=" + lane + " seed=" + seed + " " + template;
                assertEquals(adaptForLargeBattle(template, env), roles, caseId);
                assertEquals(control.nextLong(), rng.nextLong(), caseId);
                assertEquals(size, roles.size(), caseId);
                assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN), roles.subList(0, 3), caseId);
                assertEquals(1, frequency(roles, CAPTAIN), caseId);
                assertEquals(1, frequency(roles, MACHINE_GUNNER), caseId);
                assertEquals(lane && kind != CLOSE && template.contains(SNIPER), roles.contains(SNIPER), caseId);
                assertEquals(roles, adaptForLargeBattle(roles, env), caseId);
                int cqb = frequency(roles, ASSAULTER) + frequency(roles, SHOTGUNNER);
                if (kind == CLOSE) {
                    assertEquals(size - 3, cqb, caseId);
                    assertTrue(frequency(roles, ASSAULTER) >= 2, caseId);
                    assertTrue(roles.contains(SHOTGUNNER), caseId);
                } else if (kind == BROKEN) {
                    assertTrue(cqb >= Math.min(3, size - 3 - frequency(roles, SNIPER)), caseId);
                }
            }
        }
    }

    @Test void allSmallerSquadsUseTheLegacyPolicyEvenOnReliableForestLanes() {
        for (var doctrine : TacticalDoctrine.values()) for (var env : List.of(FIELD, RIDGE, FOREST,
                new BattleEnvironment(CLOSE, FOREST.metrics(), true))) {
            for (int size = 0; size <= 5; size++) {
                int players = (size + 1) / 2;
                var template = DoctrinePlanner.plan(doctrine, players, size, null);
                assertEquals(size, template.size());
                assertEquals(adapt(template, env), adaptForLargeBattle(template, env));
                assertEquals(adapt(doctrine, players, size, env, new Random(37)),
                        adaptForLargeBattle(doctrine, players, size, env, new Random(37)));
            }
        }
    }

    @Test void playerTierClampsBeforeLargeBattlePolicy() {
        for (int players = 0; players <= 3; players++) {
            assertEquals(adapt(FIRE_SUPPORT, players, 7, FOREST, null),
                    adaptForLargeBattle(FIRE_SUPPORT, players, 7, FOREST, null));
        }
        assertEquals(adapt(FIRE_SUPPORT, 4, 0, FOREST, null), adaptForLargeBattle(FIRE_SUPPORT, 4, 0, FOREST, null));
        var capped = adaptForLargeBattle(OVERWATCH, 99, Integer.MAX_VALUE, FOREST, null);
        assertEquals(7, capped.size());
        assertEquals(1, frequency(capped, MACHINE_GUNNER));
    }

    @Test void legacySixStillLosesItsGunnerWhileNewPolicyPreservesTheSlot() {
        var original = List.of(RIFLEMAN, ASSAULTER, CAPTAIN, MACHINE_GUNNER, RIFLEMAN, SHOTGUNNER);
        assertFalse(adapt(original, FOREST).contains(MACHINE_GUNNER));
        assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN, MACHINE_GUNNER, ASSAULTER, SHOTGUNNER),
                adaptForLargeBattle(original, FOREST));
        assertEquals(original, adaptForLargeBattle(original, FIELD));
    }

    @Test void openConvertsExtraRifleBeforeAssaulterAndProtectsTheSoleBreacher() {
        var rifle = List.of(RIFLEMAN, ASSAULTER, CAPTAIN, RIFLEMAN, ASSAULTER, SHOTGUNNER);
        var assault = List.of(RIFLEMAN, ASSAULTER, CAPTAIN, ASSAULTER, SNIPER, SHOTGUNNER);
        assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN, MACHINE_GUNNER, ASSAULTER, SHOTGUNNER),
                adaptForLargeBattle(rifle, FIELD));
        assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN, MACHINE_GUNNER, SNIPER, SHOTGUNNER),
                adaptForLargeBattle(assault, FIELD));
    }

    @Test void brokenLaneChangesSniperOnlyNotExistingGunner() {
        var original = List.of(RIFLEMAN, ASSAULTER, CAPTAIN, SNIPER, MACHINE_GUNNER, SHOTGUNNER);
        assertEquals(original, adaptForLargeBattle(original, RIDGE));
        assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN, ASSAULTER, MACHINE_GUNNER, SHOTGUNNER),
                adaptForLargeBattle(original, new BattleEnvironment(BROKEN, RIDGE.metrics(), false)));
    }

    @Test void repeatedSpecialistsAndBreacherOnlyTailStillBalanceInCloseCover() {
        var repeated = List.of(RIFLEMAN, ASSAULTER, MACHINE_GUNNER, CAPTAIN, CAPTAIN, MACHINE_GUNNER, SHOTGUNNER);
        var roles = adaptForLargeBattle(repeated, FOREST);
        assertEquals(CAPTAIN, roles.get(2));
        assertEquals(1, frequency(roles, CAPTAIN));
        assertEquals(1, frequency(roles, MACHINE_GUNNER));
        var shotguns = List.of(RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, SHOTGUNNER, SHOTGUNNER);
        var balanced = adaptForLargeBattle(shotguns, FOREST);
        assertEquals(2, frequency(balanced, ASSAULTER));
        assertEquals(1, frequency(balanced, SHOTGUNNER));
        assertEquals(1, frequency(balanced, MACHINE_GUNNER));
    }

    @Test void resultsAreIndependentImmutableDeploymentSnapshots() {
        var original = List.of(RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, SNIPER, RIFLEMAN);
        var input = new ArrayList<>(original);
        var snapshot = adaptForLargeBattle(input, FOREST);
        assertEquals(original, input);
        input.clear();
        assertEquals(snapshot, adaptForLargeBattle(original, FOREST));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.set(3, SNIPER));
    }

    @Test void rejectsTheSameIllegalTemplatesAsLegacyAdapt() {
        for (var template : List.of(
                List.of(ASSAULTER, ASSAULTER, CAPTAIN, RIFLEMAN, RIFLEMAN, RIFLEMAN),
                List.of(RIFLEMAN, RIFLEMAN, CAPTAIN, RIFLEMAN, RIFLEMAN, RIFLEMAN),
                List.of(RIFLEMAN, ASSAULTER, CAPTAIN, RIFLEMAN, RIFLEMAN, BOUNTY_HUNTER),
                List.of(RIFLEMAN, ASSAULTER, SNIPER, MACHINE_GUNNER, SNIPER, MACHINE_GUNNER),
                List.of(RIFLEMAN, ASSAULTER, CAPTAIN, RIFLEMAN, RIFLEMAN, RIFLEMAN, RIFLEMAN, RIFLEMAN))) {
            assertThrows(IllegalArgumentException.class, () -> adapt(template, FOREST));
            assertThrows(IllegalArgumentException.class, () -> adaptForLargeBattle(template, FOREST));
        }
    }
}
