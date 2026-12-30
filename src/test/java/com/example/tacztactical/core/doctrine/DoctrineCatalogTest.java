package com.example.tacztactical.core.doctrine;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.example.tacztactical.core.Role.*;
import static com.example.tacztactical.core.doctrine.DoctrineCatalog.*;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static org.junit.jupiter.api.Assertions.*;

class DoctrineCatalogTest {
    @Test void stableIdsRoundTripAndIgnoreCaseAndSurroundingSpace() {
        var ids = Map.of(LINE_INFANTRY, "line_infantry", ASSAULT, "assault",
                FIRE_SUPPORT, "fire_support", OVERWATCH, "overwatch");
        ids.forEach((doctrine, id) -> {
            assertEquals(id, doctrine.id());
            assertEquals(doctrine, byId(id).orElseThrow());
        });
        assertEquals(FIRE_SUPPORT, byId("\t FiRe_SuPpORt \n").orElseThrow());
        assertTrue(byId(null).isEmpty());
        assertTrue(byId("  ").isEmpty());
        assertTrue(byId("line infantry").isEmpty());
        assertEquals(LINE_INFANTRY, defaultDoctrine());
        assertEquals(profile(LINE_INFANTRY), profile(null));
    }

    @Test void completeImmutableCatalogUsesProfileWeights() {
        assertEquals(Map.of(LINE_INFANTRY, 4.0, ASSAULT, 2.0, FIRE_SUPPORT, 2.0, OVERWATCH, 1.5), defaultWeights());
        for (var doctrine : TacticalDoctrine.values()) {
            var entry = profiles().get(doctrine);
            assertEquals(doctrine, entry.doctrine());
            assertEquals(entry, profile(doctrine));
            assertEquals(entry.defaultWeight(), defaultWeights().get(doctrine).doubleValue());
        }
        assertThrows(UnsupportedOperationException.class, () -> profiles().remove(ASSAULT));
        assertThrows(UnsupportedOperationException.class, () -> defaultWeights().put(ASSAULT, 8.0));
    }

    @Test void profilesDistinguishCloseCombatSuppressionAndScouting() {
        assertEquals(new DoctrineProfile(LINE_INFANTRY, 4, .45, .55, .60, .35, 22, CAPTAIN), profile(LINE_INFANTRY));
        assertEquals(new DoctrineProfile(ASSAULT, 2, .90, .25, .35, .40, 10, CAPTAIN), profile(ASSAULT));
        assertEquals(new DoctrineProfile(FIRE_SUPPORT, 2, .35, .70, .95, .25, 26, MACHINE_GUNNER), profile(FIRE_SUPPORT));
        assertEquals(new DoctrineProfile(OVERWATCH, 1.5, .25, .85, .55, .85, 36, SNIPER), profile(OVERWATCH));
    }

    @Test void biasesAcceptBothEndpointsAndRejectNonFiniteOrOutOfRangeValues() {
        assertNull(new DoctrineProfile(ASSAULT, 0, 0, 1, 0, 1, 128, null).specialPreference());
        for (double v : new double[]{-.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(ASSAULT, 1, v, 0, 0, 0, 1, null));
            assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(ASSAULT, 1, 0, v, 0, 0, 1, null));
            assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(ASSAULT, 1, 0, 0, v, 0, 1, null));
            assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(ASSAULT, 1, 0, 0, 0, v, 1, null));
        }
    }

    @Test void rejectsMissingDoctrineInvalidWeightOrRangeAndIndependentHunter() {
        assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(null, 1, 0, 0, 0, 0, 1, null));
        assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(ASSAULT, 1, 0, 0, 0, 0, 1, BOUNTY_HUNTER));
        for (double v : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(ASSAULT, v, 0, 0, 0, 0, 1, null));
        }
        for (double v : new double[]{-1, 0, 129, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new DoctrineProfile(ASSAULT, 1, 0, 0, 0, 0, v, null));
        }
    }
}
