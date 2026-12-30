package com.example.tacztactical.core.strategy;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.TacticAdvisor;
import com.example.tacztactical.core.WeaponCategory;
import com.example.tacztactical.core.doctrine.DoctrineCatalog;
import com.example.tacztactical.core.doctrine.DoctrinePlanner;
import com.example.tacztactical.core.doctrine.TacticalDoctrine;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static com.example.tacztactical.core.strategy.EnvironmentTactics.*;
import static com.example.tacztactical.core.strategy.TacticalRoster.adapt;
import static org.junit.jupiter.api.Assertions.*;

class TacticalRosterTest {
    private static final BattleEnvironment FOREST = BattleEnvironment.of(CLOSE);
    private static final BattleEnvironment FIELD = BattleEnvironment.of(OPEN);
    private static final BattleEnvironment RIDGE = BattleEnvironment.of(BROKEN);

    private static long mobile(List<Role> roles) {
        return roles.stream().filter(r -> r.defaultWeapon() == WeaponCategory.CLOSE).count();
    }

    @Test void allTemplatesKeepBothAnchorsAndExactlyOneEligibleCaptain() {
        for (var d : TacticalDoctrine.values()) for (var env : List.of(FOREST, FIELD, RIDGE)) {
            for (int size = 3; size <= 7; size++) for (int seed = 0; seed < 24; seed++) {
                int tier = size < 5 ? 2 : 4;
                var roles = adapt(d, tier, size, env, new Random(seed * 12347L));
                assertEquals(size, roles.size());
                assertEquals(List.of(RIFLEMAN, ASSAULTER), roles.subList(0, 2));
                assertEquals(size < 5 ? 0 : 1, Collections.frequency(roles, CAPTAIN));
                if (size >= 5) assertEquals(CAPTAIN, roles.get(2));
                if (env.kind() == CLOSE) {
                    assertTrue(mobile(roles) >= .6 * size);
                    assertTrue(roles.contains(SHOTGUNNER));
                    assertFalse(roles.contains(SNIPER));
                    assertFalse(roles.contains(MACHINE_GUNNER));
                    if (size >= 4) assertTrue(Collections.frequency(roles, ASSAULTER) >= 2);
                }
                if (env.kind() == BROKEN) assertTrue(mobile(roles) >= .4 * size);
            }
        }
    }

    @Test void tierBoundsOverrideImpossibleSizeRequests() {
        assertTrue(adapt(ASSAULT, 0, 5, FOREST, null).isEmpty());
        assertEquals(List.of(RIFLEMAN), adapt(ASSAULT, 1, 1, FOREST, null));
        assertEquals(List.of(RIFLEMAN, ASSAULTER), adapt(ASSAULT, 1, 10, FOREST, null));
        assertEquals(4, adapt(FIRE_SUPPORT, 2, 7, FOREST, null).size());
        assertEquals(5, adapt(FIRE_SUPPORT, 3, 7, FOREST, null).size());
        assertEquals(5, adapt(OVERWATCH, 4, 3, FOREST, null).size());
        assertEquals(7, adapt(OVERWATCH, 99, Integer.MAX_VALUE, FOREST, null).size());
    }

    @Test void archivedTemplatesGetCommandWithoutLosingAUsefulSpecialist() {
        var red = List.of(RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, MACHINE_GUNNER);
        var blue = List.of(RIFLEMAN, ASSAULTER, RIFLEMAN, ASSAULTER, SNIPER);
        assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER), adapt(red, FOREST));
        assertEquals(List.of(RIFLEMAN, ASSAULTER, CAPTAIN, ASSAULTER, SHOTGUNNER), adapt(blue, FOREST));
        for (var env : List.of(RIDGE, FIELD)) {
            assertEquals(MACHINE_GUNNER, adapt(red, env).getLast());
            assertEquals(SNIPER, adapt(blue, env).getLast());
        }
        assertFalse(adapt(blue, new BattleEnvironment(BROKEN, RIDGE.metrics(), false)).contains(SNIPER));
    }

    @Test void denseLaneAllowsAnMgOnlyWithEnoughManeuverSlots() {
        var lane = new BattleEnvironment(CLOSE, FOREST.metrics(), true);
        for (int size : List.of(5, 6)) assertFalse(adapt(FIRE_SUPPORT, 4, size, lane, null).contains(MACHINE_GUNNER));
        var seven = adapt(FIRE_SUPPORT, 4, 7, lane, null);
        assertTrue(seven.contains(MACHINE_GUNNER));
        assertTrue(mobile(seven) >= 4);
        assertTrue(seven.contains(SHOTGUNNER));
        assertFalse(adapt(OVERWATCH, 4, 7, lane, null).contains(SNIPER));
    }

    @Test void sameSeedNoExtraRandomDrawsAndImmutableOutput() {
        var rng = new Random(123);
        var control = new Random(123);
        var input = new ArrayList<>(DoctrinePlanner.plan(OVERWATCH, 4, 7, control));
        var original = List.copyOf(input);
        var adapted = adapt(input, FOREST);
        assertEquals(original, input);
        assertEquals(adapted, adapt(OVERWATCH, 4, 7, FOREST, rng));
        assertEquals(control.nextLong(), rng.nextLong());
        assertEquals(adapted, adapt(adapted, FOREST));
        input.clear();
        assertEquals(7, adapted.size());
        assertThrows(UnsupportedOperationException.class, () -> adapted.add(SNIPER));
    }

    @Test void forestCqbClosesAgainstCloseThreatRegardlessOfDoctrine() {
        for (var profile : DoctrineCatalog.profiles().values()) {
            for (var role : List.of(ASSAULTER, SHOTGUNNER)) {
                assertTrue(shouldPush(role, FOREST, profile));
                assertTrue(acceptsCloseEnemy(role, FOREST));
                assertTrue(preferredRange(profile, role, FOREST, TacticAdvisor.AGAINST_CLOSE) <= 8);
                assertTrue(roleValue(role, FOREST) > roleValue(RIFLEMAN, FOREST));
            }
            for (var role : List.of(RIFLEMAN, CAPTAIN)) {
                assertFalse(acceptsCloseEnemy(role, FOREST));
                int range = preferredRange(profile, role, FOREST);
                assertTrue(range >= 10 && range <= 16);
                assertTrue(preferredRange(profile, role, FOREST, TacticAdvisor.AGAINST_CLOSE) <= 16);
            }
        }
        assertEquals(0, roleValue(SNIPER, FOREST));
        assertTrue(roleValue(MACHINE_GUNNER, FOREST) < roleValue(MACHINE_GUNNER, RIDGE));
        assertTrue(cqbWeight(FOREST) > cqbWeight(RIDGE) && cqbWeight(RIDGE) > cqbWeight(FIELD));
    }

    @Test void openRangeAndExistingAdviceBlendRemainIntact() {
        for (var p : DoctrineCatalog.profiles().values()) assertEquals(p.preferredRangeBlocks(), preferredRange(p, CAPTAIN, FIELD));
        assertEquals(28, preferredRange(DoctrineCatalog.profile(ASSAULT), RIFLEMAN, FIELD, TacticAdvisor.AGAINST_CLOSE));
        assertEquals(31, preferredRange(DoctrineCatalog.profile(OVERWATCH), CAPTAIN, FIELD, TacticAdvisor.MID));
        assertFalse(shouldPush(ASSAULTER, FIELD, DoctrineCatalog.profile(OVERWATCH)));
        assertTrue(shouldPush(ASSAULTER, FIELD, DoctrineCatalog.profile(ASSAULT)));
    }
}
