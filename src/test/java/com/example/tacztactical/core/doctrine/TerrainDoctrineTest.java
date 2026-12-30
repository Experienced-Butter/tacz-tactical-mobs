package com.example.tacztactical.core.doctrine;

import com.example.tacztactical.core.Role;
import com.example.tacztactical.core.SquadPlanner;
import com.example.tacztactical.core.strategy.EnvironmentKind;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

import static com.example.tacztactical.core.doctrine.DoctrineSelection.choose;
import static com.example.tacztactical.core.doctrine.TacticalDoctrine.*;
import static com.example.tacztactical.core.doctrine.TerrainDoctrine.*;
import static com.example.tacztactical.core.strategy.EnvironmentKind.*;
import static org.junit.jupiter.api.Assertions.*;

class TerrainDoctrineTest {
    private static final int DRAWS = 50_000;
    private static final Map<TacticalDoctrine, Double> UNIT = Map.of(
            LINE_INFANTRY, 1.0, ASSAULT, 1.0, FIRE_SUPPORT, 1.0, OVERWATCH, 1.0);

    @Test void closeNeedsLocalObstructionAndAtMostHalfTheLanes() {
        assertEquals(CLOSE, assess(0, 0, 2, false).orElseThrow());
        assertEquals(CLOSE, assess(2, 2, 4, true).orElseThrow());
        assertEquals(BROKEN, assess(2, 3, 5, true).orElseThrow());
        assertEquals(BROKEN, assess(3, 0, 5, false).orElseThrow());
        assertEquals(BROKEN, assess(8, 0, 2, false).orElseThrow());
    }

    @Test void openNeedsLongSightAndReliableLanesEvenForSmallPatrols() {
        assertEquals(OPEN, assess(6, 2, 4, true).orElseThrow());
        assertEquals(OPEN, assess(8, 2, 2, true).orElseThrow());
        assertEquals(BROKEN, assess(5, 4, 4, true).orElseThrow());
        assertEquals(BROKEN, assess(6, 4, 4, false).orElseThrow());
        assertEquals(BROKEN, assess(8, 1, 2, true).orElseThrow());
        assertEquals(BROKEN, assess(8, 2, 5, true).orElseThrow());
    }

    @Test void missingOrInconsistentEvidenceDoesNotPretendToBeDenseForest() {
        assertTrue(assess(-1, 0, 2, false).isEmpty());
        assertTrue(assess(9, 2, 2, true).isEmpty());
        assertTrue(assess(0, 0, 0, false).isEmpty());
        assertTrue(assess(2, -1, 4, false).isEmpty());
        assertTrue(assess(8, 3, 2, true).isEmpty());
        assertTrue(assess(2, 0, 2, true).isEmpty());
    }

    @Test void eachGeometryFavorsItsOwnDoctrineWithoutHardExclusions() {
        assertOrder(CLOSE, ASSAULT, LINE_INFANTRY, FIRE_SUPPORT, OVERWATCH);
        assertOrder(BROKEN, LINE_INFANTRY, ASSAULT, FIRE_SUPPORT, OVERWATCH);
        assertOrder(OPEN, OVERWATCH, FIRE_SUPPORT, LINE_INFANTRY, ASSAULT);
    }

    private static void assertOrder(EnvironmentKind kind, TacticalDoctrine... order) {
        var weights = adjustedWeights(UNIT, kind);
        double previous = Double.POSITIVE_INFINITY;
        for (var doctrine : order) {
            double weight = weights.get(doctrine);
            assertTrue(weight > 0 && weight < previous, kind + " " + doctrine);
            previous = weight;
        }
    }

    @Test void seededDefaultPatrolSharesShiftSubstantiallyWithoutEliminatingAnyone() {
        var close = sample(CLOSE);
        var broken = sample(BROKEN);
        var open = sample(OPEN);
        assertTrue(close.get(ASSAULT) > open.get(ASSAULT) + DRAWS * .35);
        assertTrue(close.get(ASSAULT) > close.get(LINE_INFANTRY));
        assertTrue(open.get(OVERWATCH) > close.get(OVERWATCH) + DRAWS * .25);
        assertTrue(open.get(FIRE_SUPPORT) > close.get(FIRE_SUPPORT) + DRAWS * .18);
        assertTrue(broken.get(LINE_INFANTRY) > DRAWS * .44);
        assertTrue(broken.get(LINE_INFANTRY) > close.get(LINE_INFANTRY));
        assertTrue(broken.get(LINE_INFANTRY) > open.get(LINE_INFANTRY));
    }

    private static Map<TacticalDoctrine, Integer> sample(EnvironmentKind kind) {
        var rng = new Random(0x51A7);
        var counts = new EnumMap<TacticalDoctrine, Integer>(TacticalDoctrine.class);
        var weights = adjustedWeights(DoctrineCatalog.defaultWeights(), kind);
        for (int i = 0; i < DRAWS; i++) counts.merge(choose(null, weights, rng).orElseThrow(), 1, Integer::sum);
        double sum = weights.values().stream().mapToDouble(Double::doubleValue).sum();
        for (var doctrine : TacticalDoctrine.values()) {
            int count = counts.getOrDefault(doctrine, 0);
            assertTrue(count > 0 && count < DRAWS);
            assertEquals(weights.get(doctrine) / sum, count / (double) DRAWS, .01);
        }
        System.out.println(kind + " " + counts);
        return counts;
    }

    @Test void singleEnabledDoctrineSurvivesEvenItsWorstTerrain() {
        var base = new EnumMap<>(UNIT);
        base.replaceAll((d, v) -> d == OVERWATCH ? 7.0 : 0.0);
        var rng = new Random(41);
        for (var kind : EnvironmentKind.values()) {
            var adjusted = adjustedWeights(base, kind);
            assertEquals(0.0, adjusted.get(ASSAULT));
            assertEquals(0.0, adjusted.get(LINE_INFANTRY));
            assertEquals(0.0, adjusted.get(FIRE_SUPPORT));
            for (int i = 0; i < 100; i++) assertEquals(OVERWATCH, choose(null, adjusted, rng).orElseThrow());
        }
        assertEquals(1.75, adjustedWeights(base, CLOSE).get(OVERWATCH));
    }

    @Test void explicitInvalidWeightsCannotReopenAnEmptyPool() {
        var base = new EnumMap<>(UNIT);
        base.put(ASSAULT, null);
        base.put(LINE_INFANTRY, -1.0);
        base.put(OVERWATCH, Double.NaN);
        base.put(FIRE_SUPPORT, Double.POSITIVE_INFINITY);
        var invalid = adjustedWeights(base, OPEN);
        assertTrue(invalid.values().stream().allMatch(w -> w == 0));
        assertTrue(choose(null, invalid, new Random(7)).isEmpty());
        base.replaceAll((d, v) -> 0.0);
        assertTrue(choose(null, adjustedWeights(base, CLOSE), new Random(7)).isEmpty());
    }

    @Test void missingKeysInheritDefaultsAndUnknownTerrainPreservesTheDrawSequence() {
        assertEquals(DoctrineCatalog.defaultWeights(), adjustedWeights(null, null));
        assertEquals(adjustedWeights(null, CLOSE), adjustedWeights(Map.of(), CLOSE));
        var partial = Map.of(ASSAULT, 0.0, LINE_INFANTRY, 9.0);
        assertEquals(1.2, adjustedWeights(partial, CLOSE).get(FIRE_SUPPORT));
        var neutral = adjustedWeights(partial, null);
        var first = new Random(17);
        var second = new Random(17);
        for (int i = 0; i < 512; i++) assertEquals(choose(null, partial, first), choose(null, neutral, second));
    }

    @Test void invalidMultipliersAreNeutralAndFiniteOnesAreBounded() {
        assertEquals(UNIT, scale(UNIT, null));
        assertEquals(UNIT, scale(UNIT, Map.of()));
        var factors = new EnumMap<>(UNIT);
        factors.put(ASSAULT, null);
        factors.put(LINE_INFANTRY, -1.0);
        factors.put(FIRE_SUPPORT, Double.NaN);
        factors.put(OVERWATCH, Double.NEGATIVE_INFINITY);
        assertEquals(UNIT, scale(UNIT, factors));
        assertEquals(UNIT, scale(UNIT, Map.of(ASSAULT, 0.0)));
        var clamped = scale(UNIT, Map.of(ASSAULT, 100.0, OVERWATCH, .01));
        assertEquals(4.0, clamped.get(ASSAULT));
        assertEquals(.25, clamped.get(OVERWATCH));
    }

    @Test void equalExtremePriorsKeepTheirAffinityRatios() {
        for (double value : new double[]{Double.MAX_VALUE, Double.MIN_VALUE}) {
            var extreme = new EnumMap<>(UNIT);
            extreme.replaceAll((d, v) -> value);
            var adjusted = adjustedWeights(extreme, CLOSE);
            assertTrue(adjusted.values().stream().allMatch(w -> Double.isFinite(w) && w > 0));
            assertEquals(14.0, adjusted.get(ASSAULT) / adjusted.get(OVERWATCH));
        }
    }

    @Test void repeatedAdjustmentsAreDeterministicIndependentSnapshots() {
        var input = new EnumMap<>(UNIT);
        var weights = adjustedWeights(input, OPEN);
        assertEquals(UNIT, input);
        assertEquals(weights, adjustedWeights(input, OPEN));
        input.clear();
        assertEquals(3.0, weights.get(OVERWATCH));
        assertThrows(UnsupportedOperationException.class, () -> weights.put(ASSAULT, 7.0));
    }

    @Test void preferredDoctrineDoesNotOverrideSizeOrWeaponGates() {
        var clear = new SquadPlanner.Terrain(false, true, true);
        for (var doctrine : new TacticalDoctrine[]{FIRE_SUPPORT, OVERWATCH}) {
            for (int tier = 1; tier <= 3; tier++) {
                assertFalse(DoctrinePlanner.plan(doctrine, tier, 0, clear, null).stream().anyMatch(Role::isSpecial));
            }
            assertFalse(DoctrinePlanner.plan(doctrine, 4, 0, SquadPlanner.Terrain.UNKNOWN, null)
                    .stream().anyMatch(Role::isSpecial));
        }
        assertTrue(DoctrinePlanner.plan(OVERWATCH, 4, 0, clear, null).contains(Role.SNIPER));
        assertTrue(DoctrinePlanner.plan(FIRE_SUPPORT, 4, 0, clear, null).contains(Role.MACHINE_GUNNER));
    }
}
